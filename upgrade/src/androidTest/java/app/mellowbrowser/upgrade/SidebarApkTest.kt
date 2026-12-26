package app.mellowbrowser.upgrade

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.mellowbrowser.android.TestSite
import org.junit.Test
import org.junit.runner.RunWith

/** Go through Android's input dispatcher so the system can intercept swipes before Compose sees them. */
@RunWith(AndroidJUnit4::class)
class SidebarApkTest : BrowserApkTest() {
    private val width get() = phone.displayWidth
    private val middle get() = phone.displayHeight / 2

    private fun swipe(right: Boolean, steps: Int) {
        val x = if (right) width - 2 else 1
        check(phone.swipe(x, middle, width / 2, middle, steps))
    }

    private fun previewFromRight(cancel: Boolean = false) {
        val automation = runner.uiAutomation
        val down = SystemClock.uptimeMillis()
        val start = width - 2f
        val finger = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val point = MotionEvent.PointerCoords().apply { y = middle.toFloat(); pressure = 1f; size = 1f }
        fun send(action: Int, x: Float) {
            point.x = x
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, arrayOf(finger),
                arrayOf(point), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try { check(automation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        fun drag(steps: IntProgression) {
            for (step in steps) {
                SystemClock.sleep(12)
                send(MotionEvent.ACTION_MOVE, start - width * .04f * step)
            }
        }
        send(MotionEvent.ACTION_DOWN, start)
        try {
            drag(1..16)
            // A release-only callback would pass a regular swipe test. Check before lifting the finger.
            find(By.desc("Hide sidebar"), 2_500)
            if (cancel) drag(15 downTo 0)
        } finally {
            send(MotionEvent.ACTION_UP, point.x)
        }
    }

    private fun checkSide(right: Boolean) {
        find(By.desc("New space"), 5_000)
        phone.waitForIdle()
        val address = find(By.desc("Address")).visibleCenter
        check((address.x > width / 2) == right) { "Unexpected sidebar position $address on width $width" }
    }

    private fun reveal(right: Boolean, steps: Int) {
        swipe(right, steps)
        checkSide(right)
    }

    private fun close() {
        find(By.desc("Hide sidebar")).click()
        check(phone.wait(Until.gone(By.desc("New space")), 5_000))
    }

    private fun swipeOverLink() {
        for (right in listOf(true, false)) {
            reveal(right, steps = 8)
            if (right) {
                check(phone.pressHome())
                phone.waitForIdle()
                val context = runner.targetContext
                context.startActivity(checkNotNull(context.packageManager.getLaunchIntentForPackage(app))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                checkSide(right)
            }
            check(!phone.hasObject(By.desc("Dismiss")))
            check(phone.click(if (right) 4 else width - 4, middle))
            check(phone.wait(Until.gone(By.desc("New space")), 5_000))
            phone.waitForIdle()
            check(!phone.hasObject(By.desc("Dismiss")))
        }
        find(By.text("Related story")).click(1_200)
        find(By.text("Open in Glance"))
        find(By.desc("Dismiss")).click()
        check(phone.wait(Until.gone(By.desc("Dismiss")), 5_000))
    }

    private fun backWithSidebarOpen() {
        TestSite { path ->
            val chapter = path.removePrefix("/").toIntOrNull() ?: 1
            """<meta name="viewport" content="width=device-width"><title>Chapter $chapter</title>
               <p>Page $chapter</p>
               <button style="width:80vw;height:30vh" onclick="location.href='/${chapter + 1}'">
                 Read chapter ${chapter + 1}
               </button>
               <a style="position:absolute;left:0;top:40vh;width:100vw;height:50vh" href="/story">Related story</a>"""
        }.use { site ->
            runner.targetContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site.origin + "/1"))
                .setPackage(app).addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            for (chapter in 2..3) {
                val next = find(By.text("Read chapter $chapter"), 45_000)
                phone.waitForIdle()
                next.click()
            }
            find(By.text("Page 3"))
            swipeOverLink()
            for (right in listOf(true, false)) {
                val previous = if (right) 2 else 1
                reveal(right, steps = 40)
                find(By.text("Chapter ${previous + 1}"))
                if (right) {
                    previewFromRight(cancel = true)
                    checkSide(right)
                    find(By.text("Chapter 3"))
                }
                swipe(right, steps = if (right) 40 else 8)
                find(By.text("Chapter $previous"), 10_000)
                checkSide(right)
                check(phone.click(if (right) 4 else width - 4, middle))
                check(phone.wait(Until.gone(By.desc("New space")), 5_000))
                find(By.text("Page $previous"))
            }
        }
    }

    @Test fun eitherEdgeStillWorksWithTheToolbarHidden() {
        check(Build.HARDWARE in setOf("ranchu", "goldfish") && version() == null)
        val mode = Settings.Secure.getInt(runner.targetContext.contentResolver, "navigation_mode", -1)
        val unfolded = InstrumentationRegistry.getArguments().getString("unfolded") == "true"
        val dp = runner.targetContext.resources.configuration.screenWidthDp
        check((dp >= 660) == unfolded) { "Unexpected display width ${dp}dp" }
        android.util.Log.i("MellowSidebar", "Navigation mode $mode, display ${dp}dp")
        install("previous.apk")
        runner.targetContext.startActivity(Intent(Intent.ACTION_MAIN)
            .setClassName(app, "app.mellowbrowser.android.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (unfolded) {
            find(By.desc("Collapse sidebar"))
            checkSide(right = true)
            for (right in listOf(false, true)) {
                reveal(right, steps = 40)
                find(By.desc("Collapse sidebar"))
            }
        } else {
            find(By.desc("Show sidebar"))
            phone.waitForIdle()
            reveal(right = false, steps = 60)
            close()
            previewFromRight()
            checkSide(right = true)
        }
        find(By.desc("Menu")).click()
        chooseInSheet("Settings")
        chooseInSheet("Appearance and layout")
        chooseInSheet("Hide bottom toolbar")
        if (unfolded) chooseInSheet("Hide sidebar")
        if (mode == 2) swipe(right = true, steps = 40) else check(phone.pressBack())
        find(By.text("Gestures and keyboard"), 5_000)
        check(phone.click(3, middle))
        check(phone.wait(Until.gone(By.text("Gestures and keyboard")), 5_000))
        if (!unfolded) close()
        check(!phone.hasObject(By.desc("Show sidebar")))
        check(!phone.hasObject(By.desc("Menu")))
        previewFromRight(cancel = true)
        check(phone.wait(Until.gone(By.desc("Hide sidebar")), 5_000))
        for (right in listOf(false, true)) {
            reveal(right, steps = 8)
            close()
            check(!phone.hasObject(By.desc("Show sidebar")))
        }
        backWithSidebarOpen()
    }
}
