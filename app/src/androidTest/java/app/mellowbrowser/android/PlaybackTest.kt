package app.mellowbrowser.android

import android.content.Intent
import android.media.session.MediaController
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.MediaSession

@RunWith(AndroidJUnit4::class)
class PlaybackTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    /** Exercise Android transport dispatch without playing sound or contacting a media service. */
    private class SilentControls(session: GeckoSession) : MediaSession(session) {
        @Volatile var last = ""
        override fun pause() { last = "pause" }
        override fun play() { last = "play" }
        override fun stop() { last = "stop" }
        override fun notifySystemAudioFocusChange(change: Int) {}
    }

    @Test fun controlsStayWithTheSourceAcrossBackgroundAndTabSwitches() {
        val model = ui.activity.model
        val app = ui.activity.application as MellowBrowser
        val scenario = ui.activityRule.scenario
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>Local clip</title>" }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/one"); model.pool.active!! }
                ui.waitUntil(12_000) { tab.progress == 100 && tab.page.title == "Local clip" }
                val fake = ui.runOnIdle {
                    SilentControls(tab.session).also { tab.session.mediaSessionDelegate!!.onPlay(tab.session, it) }
                }
                ui.waitUntil(6000) { ui.runOnUiThread { app.playback.service?.token != null } }
                val owner = ui.runOnIdle { app.playback.owner!! }
                val remote = ui.runOnIdle { MediaController(app, app.playback.service!!.token!!).transportControls }
                val other = ui.runOnIdle { model.open(site.origin + "/two"); model.pool.active!! }
                scenario.moveToState(Lifecycle.State.CREATED)
                remote.pause()
                ui.waitUntil(5000) { fake.last == "pause" }
                ui.runOnUiThread { tab.session.mediaSessionDelegate!!.onPause(tab.session, fake) }
                remote.play()
                ui.waitUntil(5000) { fake.last == "play" }
                scenario.moveToState(Lifecycle.State.RESUMED)
                ui.runOnIdle {
                    assertSame(tab, app.playback.owner?.tab)
                    assertSame(other, model.pool.active)
                    val replacement = SilentControls(other.session)
                    other.session.mediaSessionDelegate!!.onPlay(other.session, replacement)
                    assertSame(other, app.playback.owner?.tab)
                    PlaybackAction().onReceive(app, Intent("stop").putExtra("owner", owner.token))
                    assertSame(other, app.playback.owner?.tab)
                    model.privateTabs(url = site.origin + "/private")
                    assertNull(app.playback.owner)
                    val hidden = model.pool.active!!
                    hidden.session.mediaSessionDelegate!!.onPlay(hidden.session, SilentControls(hidden.session))
                    assertNull(app.playback.owner)
                }
            } finally {
                scenario.moveToState(Lifecycle.State.RESUMED)
                ui.runOnIdle {
                    model.closePrivate()
                    model.dismiss()
                    model.change(original)
                    model.forget()
                }
            }
        }
    }
}
