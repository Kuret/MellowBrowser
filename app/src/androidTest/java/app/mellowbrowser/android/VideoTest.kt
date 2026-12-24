package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun cloneOnlyThePlayingVideoUntilTheSourceIsClosed() {
        val model = ui.activity.model
        val video = (ui.activity.application as MellowBrowser).video
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite {
            """<title>Loading</title><meta name="viewport" content="width=device-width">
            <body style="height:100vh"><video id="screen" muted playsinline></video><script>
            const canvas = document.createElement('canvas');
            canvas.width = 320; canvas.height = 180;
            const ctx = canvas.getContext('2d');
            const player = document.getElementById("screen");
            player.muted = true;
            window.addEventListener("click", () => player.play());
            player.onplaying = () => document.title = "Silent test clip";
            player.srcObject = canvas.captureStream(12);
            function ready() {
                if (document.hidden || !document.hasFocus()) requestAnimationFrame(ready);
                else requestAnimationFrame(() => { document.title = "Preparing"; });
            }
            requestAnimationFrame(ready);
            setInterval(() => {
               ctx.fillStyle = "#32465e"; ctx.fillRect(0,0,320,180);
               ctx.fillStyle = "#ffffff"; ctx.fillText("Frame " + Date.now(), 50, 80);
            }, 90);
            </script>"""
        }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/movie"); model.pool.active!! }
                ui.waitUntil(15_000) { tab.page.title == "Preparing" && tab.progress == 100 }
                tapWebPage()
                ui.waitUntil(15_000) { tab.page.title == "Silent test clip" }
                ui.onNodeWithContentDescription("Menu").performClick()
                if (!video.supported) {
                    android.util.Log.i("MellowVideo", "No system PiP feature on this image")
                    ui.onNodeWithText("Picture-in-picture").assertDoesNotExist()
                    ui.runOnIdle { video.request(tab); assertFalse(tab.inPicture) }
                    return
                }
                ui.onNodeWithText("Picture-in-picture").performScrollTo().performClick()
                ui.waitUntil(18_000) { ui.runOnUiThread { video.host?.isInPictureInPictureMode == true } }
                ui.runOnUiThread {
                    assertTrue(tab.inPicture)
                    assertTrue(video.player?.isOpen == true)
                    assertNotSame(tab.session, video.player)
                    assertSame(tab, model.pool.active)
                    android.util.Log.i("MellowVideo", "Gecko video clone displayed in Android PiP")
                    model.change(original)
                }
                ui.waitUntil(5000) { ui.runOnUiThread { video.host == null && video.player == null } }
                assertFalse(tab.inPicture)
            } finally {
                ui.runOnUiThread { video.close(); model.dismiss(); model.change(original); model.forget() }
            }
        }
    }
}
