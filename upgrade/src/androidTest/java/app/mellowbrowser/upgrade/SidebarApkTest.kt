package app.mellowbrowser.upgrade

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.*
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

    private fun reveal(right: Boolean, steps: Int) {
        swipe(right, steps)
        find(By.desc("New space"), 5_000)
        phone.waitForIdle()
        val address = find(By.desc("Address")).visibleCenter
        check((address.x > width / 2) == right) { "Unexpected sidebar position $address on width $width" }
    }

    private fun close() {
        find(By.desc("Hide sidebar")).click()
        check(phone.wait(Until.gone(By.desc("New space")), 5_000))
    }

    @Test fun eitherEdgeStillWorksWithTheToolbarHidden() {
        check(Build.HARDWARE in setOf("ranchu", "goldfish") && version() == null)
        val mode = Settings.Secure.getInt(runner.targetContext.contentResolver, "navigation_mode", -1)
        android.util.Log.i("MellowSidebar", "Navigation mode $mode")
        install("previous.apk")
        runner.targetContext.startActivity(Intent(Intent.ACTION_MAIN)
            .setClassName(app, "app.mellowbrowser.android.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        find(By.desc("Show sidebar"))
        phone.waitForIdle()
        reveal(right = false, steps = 60)
        close()
        previewFromRight()
        find(By.desc("New space"), 5_000)
        phone.waitForIdle()
        find(By.desc("Menu")).click()
        val settings = By.text("Settings")
        for (i in 1..5) {
            if (phone.wait(Until.hasObject(settings), 1_000)) break
            find(By.scrollable(true)).scroll(Direction.DOWN, .7f)
        }
        find(settings).click()
        find(By.text("Appearance and layout")).click()
        find(By.text("Hide bottom toolbar")).click()
        phone.waitForIdle()
        if (mode == 2) swipe(right = true, steps = 40) else check(phone.pressBack())
        find(By.text("Gestures and keyboard"), 5_000)
        check(phone.click(3, middle))
        check(phone.wait(Until.gone(By.text("Gestures and keyboard")), 5_000))
        close()
        check(!phone.hasObject(By.desc("Show sidebar")))
        check(!phone.hasObject(By.desc("Menu")))
        previewFromRight(cancel = true)
        check(phone.wait(Until.gone(By.desc("Hide sidebar")), 5_000))
        for (right in listOf(false, true)) {
            reveal(right, steps = 8)
            close()
            check(!phone.hasObject(By.desc("Show sidebar")))
        }
    }
}
