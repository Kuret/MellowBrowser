package app.mellowbrowser.android

import android.app.*
import android.content.*
import android.media.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import org.mozilla.geckoview.MediaSession as WebMedia
import java.util.UUID

/** Media keys should follow the playing page, even after the user selects another tab. */
internal class Playback(private val app: MellowBrowser) {
    class Owner(val tab: LiveTab, val media: WebMedia) {
        val token = UUID.randomUUID().toString()
        val title get() = tab.page.label.take(140)
    }

    var owner: Owner? = null
        private set
    var service: PlaybackService? = null
    private val handler = Handler(Looper.getMainLooper())
    private val expire = Runnable { owner?.let { if (!it.tab.playing) detach(it.tab) } }

    fun playing(tab: LiveTab, media: WebMedia) {
        if (!tab.persist || tab.session.settings.usePrivateMode || !tab.session.isOpen) return
        handler.removeCallbacks(expire)
        val current = owner
        if (current?.tab !== tab || current.media !== media) {
            if (current?.tab?.playing == true) current.media.pause()
            owner = Owner(tab, media)
        }
        val controller = service
        if (controller != null) controller.refresh()
        else runCatching { app.startForegroundService(Intent(app, PlaybackService::class.java)) }
            .onFailure { owner = null }
    }

    fun paused(tab: LiveTab) {
        if (owner?.tab !== tab) return
        handler.removeCallbacks(expire)
        handler.postDelayed(expire, 60_000L)
        service?.refresh()
    }

    fun detach(tab: LiveTab) {
        if (owner?.tab !== tab) return
        owner = null
        handler.removeCallbacks(expire)
        service?.releasePlayer()
    }
}

/** Android handles transport controls. Gecko owns decoding and playback. */
class PlaybackService : Service() {
    private val playback get() = (application as MellowBrowser).playback
    private val channel = "browser-media"
    private val notificationId = 2051
    private var bound: Playback.Owner? = null
    private var controls: MediaSession? = null
    internal val token get() = controls?.sessionToken
    private val audio get() = getSystemService(AudioManager::class.java)
    private var focused = false
    private var interrupted = false
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener { change ->
            val owner = bound ?: return@setOnAudioFocusChangeListener
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    interrupted = false
                    owner.media.notifySystemAudioFocusChange(WebMedia.SYSTEM_AUDIO_FOCUS_GAIN)
                }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    interrupted = false
                    focused = false
                    owner.media.notifySystemAudioFocusChange(WebMedia.SYSTEM_AUDIO_FOCUS_PERMANENT_LOSS)
                    owner.media.pause()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    interrupted = true
                    owner.media.notifySystemAudioFocusChange(WebMedia.SYSTEM_AUDIO_FOCUS_TRANSIENT_LOSS)
                }
            }
        }.build()

    override fun onBind(intent: Intent?): Nothing? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "Media playback", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        playback.service = this
        if (playback.owner == null) {
            // A short clip can end before the service starts.
            runCatching { startForeground(notificationId, card(null)) }
            releasePlayer()
        } else refresh()
        return START_NOT_STICKY
    }

    private fun connect(owner: Playback.Owner) {
        disconnect()
        bound = owner
        controls = MediaSession(this, "Mellow playback").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { if (bound === owner) owner.media.play() }
                override fun onPause() { if (bound === owner) owner.media.pause() }
                override fun onStop() {
                    if (bound === owner) {
                        owner.media.stop()
                        playback.detach(owner.tab)
                    }
                }
            })
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, owner.title).build())
            isActive = true
        }
    }

    private fun card(owner: Playback.Owner?): Notification {
        val builder = Notification.Builder(this, channel).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(owner?.title ?: "Mellow Browser")
            .setContentIntent(PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java).setAction(OPEN_PLAYER).putExtra("owner", owner?.token),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true)
        val player = token
        if (owner != null && player != null) {
            val pause = owner.tab.playing
            fun action(name: String, icon: Int, title: String): Notification.Action {
                val intent = Intent(this, PlaybackAction::class.java).setAction(name).putExtra("owner", owner.token)
                return Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon),
                    title, PendingIntent.getBroadcast(this, owner.token.hashCode(), intent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
            }
            builder.setStyle(Notification.MediaStyle().setMediaSession(player).setShowActionsInCompactView(0, 1))
                .setOngoing(pause)
                .addAction(if (pause) action("pause", android.R.drawable.ic_media_pause, "Pause")
                    else action("play", android.R.drawable.ic_media_play, "Play"))
                .addAction(action("stop", android.R.drawable.ic_menu_close_clear_cancel, "Stop"))
        }
        return builder.build()
    }

    internal fun refresh() {
        val owner = playback.owner ?: return releasePlayer()
        if (bound !== owner) connect(owner)
        val playing = owner.tab.playing
        controls?.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_PLAY_PAUSE)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (playing) 1f else 0f)
            .build())
        try {
            startForeground(notificationId, card(owner))
        } catch (_: RuntimeException) {
            playback.detach(owner.tab)
            return
        }
        if (playing && !focused) {
            focused = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (!focused) owner.media.pause()
        } else if (!playing && !interrupted) abandon()
    }

    private fun abandon() {
        if (focused) audio.abandonAudioFocusRequest(request)
        focused = false
        interrupted = false
    }

    private fun disconnect() {
        abandon()
        bound = null
        controls?.release()
        controls = null
    }

    internal fun releasePlayer() {
        disconnect()
        if (playback.service === this) playback.service = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        bound?.let { it.media.pause(); playback.detach(it.tab) }
    }

    override fun onDestroy() {
        if (playback.service === this) playback.service = null
        disconnect()
        super.onDestroy()
    }
}

internal const val OPEN_PLAYER = "app.mellowbrowser.android.PLAYBACK"

class PlaybackAction : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val playback = (context.applicationContext as MellowBrowser).playback
        val owner = playback.owner?.takeIf { it.token == intent.getStringExtra("owner") } ?: return
        when (intent.action) {
            "pause" -> owner.media.pause()
            "play" -> owner.media.play()
            "stop" -> { owner.media.stop(); playback.detach(owner.tab) }
        }
    }
}
