package app.mellowbrowser.android

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.*
import android.util.Rational
import android.widget.Toast
import org.mozilla.geckoview.*

/** Only the cloned video texture belongs to the Android PiP task. No sidebar or webpage lives there. */
@androidx.annotation.OptIn(ExperimentalGeckoViewApi::class)
internal class VideoWindow(private val app: MellowBrowser) {
    val supported get() = app.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    private val main = Handler(Looper.getMainLooper())
    private var current: LiveTab? = null
    var player: GeckoSession? = null
        private set
    var host: VideoActivity? = null
    private val timeout = Runnable { current?.let { failed(it) } }

    fun request(tab: LiveTab) {
        if (!supported || !tab.persist || !tab.session.isOpen || tab.session.settings.usePrivateMode) return
        close()
        current = tab
        tab.inPicture = true
        val source = tab.session
        source.sessionPictureInPicture.setKeepActive(true)
        val listener = object : PictureInPictureController.SessionPictureInPicture.Delegate {
            override fun onEnterPictureInPicture(session: GeckoSession, placementToken: String) {
                if (current !== tab || session.pictureInPictureDelegate !== this) return
                if (placementToken.isBlank() || player != null) return failed(tab)
                try {
                    val settings = GeckoSessionSettings.Builder().contextId(source.settings.contextId)
                        .pictureInPictureToken(placementToken).build()
                    player = GeckoSession(settings)
                    player!!.open(app.runtime)
                    player!!.setActive(true)
                } catch (_: RuntimeException) { failed(tab) }
            }

            override fun onExitPictureInPicture(session: GeckoSession) {
                if (session.pictureInPictureDelegate === this) release(tab)
            }
        }
        source.pictureInPictureDelegate = listener
        main.postDelayed(timeout, 12_000)
        source.sessionPictureInPicture.request().accept({
            if (source.pictureInPictureDelegate !== listener || current !== tab) return@accept
            if (player == null) return@accept failed(tab)
            try {
                app.startActivity(Intent(app, VideoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: RuntimeException) { failed(tab) }
        }, { if (source.pictureInPictureDelegate === listener) failed(tab) })
    }

    private fun failed(tab: LiveTab) {
        if (current !== tab) return
        Toast.makeText(app, "Couldn’t open picture-in-picture.", Toast.LENGTH_SHORT).show()
        close()
    }

    fun attached(activity: VideoActivity) {
        host = activity
        main.removeCallbacks(timeout)
    }

    fun release(tab: LiveTab) { if (current === tab) close() }

    fun close() {
        val tab = current ?: return
        current = null
        main.removeCallbacks(timeout)
        host?.finishAndRemoveTask()
        host = null
        val session = tab.session
        session.pictureInPictureDelegate = null
        tab.inPicture = false
        if (session.isOpen) {
            session.sessionPictureInPicture.exit().accept({}, {})
            if (session.sessionPictureInPicture.setKeepActive(false) || !tab.onScreen) session.setActive(false)
        }
        player?.takeIf { it.isOpen }?.close()
        player = null
    }
}

class VideoActivity : Activity() {
    private val video get() = (application as MellowBrowser).video
    private var surface: PageView? = null
    private var entered = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val player = video.player?.takeIf { it.isOpen } ?: return finish()
        val view = PageView(this)
        view.bind(player, null, false)
        surface = view
        setContentView(view)
        video.attached(this)
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing || isInPictureInPictureMode) return
        if (entered) {
            finishAndRemoveTask()
            return
        }
        surface?.post {
            if (isFinishing || isDestroyed || video.host !== this || entered) return@post
            val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).apply {
                val bounds = Rect()
                if (surface?.getGlobalVisibleRect(bounds) == true) {
                    if (bounds.width() * 9 > bounds.height() * 16)
                        bounds.inset((bounds.width() - bounds.height() * 16 / 9) / 2, 0)
                    else bounds.inset(0, (bounds.height() - bounds.width() * 9 / 16) / 2)
                    setSourceRectHint(bounds)
                }
                if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(true)
            }.build()
            if (!runCatching { enterPictureInPictureMode(params) }.getOrDefault(false)) {
                Toast.makeText(this, "Allow picture-in-picture for Mellow Browser in Android settings.", Toast.LENGTH_SHORT).show()
                finishAndRemoveTask()
            }
        }
    }

    override fun onPictureInPictureModeChanged(active: Boolean, configuration: Configuration) {
        super.onPictureInPictureModeChanged(active, configuration)
        if (active) entered = true else if (entered && !isFinishing) finishAndRemoveTask()
    }

    override fun onDestroy() {
        surface?.unbind()
        if (video.host === this) {
            video.host = null
            if (!isChangingConfigurations) video.close()
        }
        super.onDestroy()
    }
}
