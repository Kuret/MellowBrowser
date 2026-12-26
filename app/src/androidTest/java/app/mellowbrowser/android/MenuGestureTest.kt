package app.mellowbrowser.android

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.Controls
import app.mellowbrowser.core.WideSidebar
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MenuGestureTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val menu get() = ui.onNodeWithContentDescription("Menu")

    private fun withToolbar(test: (BrowserModel) -> Unit) {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.prefs
        try {
            ui.runOnIdle {
                model.configure(original.copy(toolbar = emptyList(), hideBottomToolbar = false,
                    controls = Controls(), wideSidebar = WideSidebar.HIDDEN))
            }
            test(model)
        } finally {
            ui.runOnIdle { model.dismiss(); model.configure(original) }
        }
    }

    // Dispatch to the activity so a fast flick can end at a new position without a preceding MOVE.
    private fun touch(action: Int, point: Offset, down: Long, time: Long = SystemClock.uptimeMillis()) = ui.runOnUiThread {
        val finger = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val at = MotionEvent.PointerCoords().apply { x = point.x; y = point.y; pressure = 1f; size = 1f }
        val event = MotionEvent.obtain(down, time, action, 1, arrayOf(finger),
            arrayOf(at), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { ui.activity.dispatchTouchEvent(event) } finally { event.recycle() }
    }

    @Test fun fastSwipesStartingOnEitherMenuButtonBelongToTheEdge() = withToolbar { model ->
        val middle = ui.onRoot().fetchSemanticsNode().boundsInRoot.center.x
        for (right in listOf(true, false)) {
            if (!right) ui.runOnIdle {
                model.configure(model.prefs.copy(hideBottomToolbar = true))
                model.openDrawer(false)
            }
            val start = menu.fetchSemanticsNode().boundsInRoot.center
            // Gesture duration should not depend on how quickly the emulator processes DOWN.
            val up = SystemClock.uptimeMillis()
            val down = up - 40
            touch(MotionEvent.ACTION_DOWN, start, down, down)
            touch(MotionEvent.ACTION_UP, start.copy(x = middle), down, up)
            ui.runOnIdle {
                assertNull(model.panel)
                assertEquals(right, model.drawerOnRight)
                model.dismiss()
            }
        }
    }

    @Test fun aVerticalDragOnMenuIsNotATap() = withToolbar { model ->
        val button = menu.fetchSemanticsNode().boundsInRoot
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, button.center, down)
        touch(MotionEvent.ACTION_MOVE, button.center - Offset(0f, button.height / 3), down)
        touch(MotionEvent.ACTION_UP, button.center - Offset(0f, button.height), down)
        ui.runOnIdle { assertNull(model.panel); assertFalse(model.drawer) }
        menu.performTouchInput { click() }
        ui.runOnIdle { assertSame(Panel.Menu, model.panel) }
    }

    @Test fun aPressCannotFinishAfterLeavingTheApp() = withToolbar { model ->
        val start = menu.fetchSemanticsNode().boundsInRoot.center
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, start, down)
        val scenario = ui.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        touch(MotionEvent.ACTION_UP, start, down)
        ui.runOnIdle { assertNull(model.panel); assertFalse(model.drawer) }
        menu.performTouchInput { click() }
        ui.runOnIdle { assertSame(Panel.Menu, model.panel) }
    }

    @Test fun delayedLinkActionsCannotCoverTheSidebarOrSurviveAnAppSwitch() = withToolbar { model ->
        val url = "https://example.com/story"
        ui.runOnIdle {
            model.openDrawer(true)
            model.linkMenu(url)
            assertNull(model.panel)
            model.dismiss()
        }
        val scenario = ui.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        try {
            scenario.onActivity { model.linkMenu(url) }
        } finally { scenario.moveToState(Lifecycle.State.RESUMED) }
        ui.runOnIdle { assertNull(model.panel) }
    }

    @Test fun interruptedLinkTouchesCancelInThePageButHoldingStillOpensTheMenu() = withToolbar { model ->
        val original = model.sidebar
        TestSite { """<meta name="viewport" content="width=device-width">
            <body style="margin:0"><a style="display:block;width:100vw;height:100vh" href="/story">Story</a>
            <script>
            let count = 0;
            document.addEventListener("touchstart", () => document.title = "Pressed " + ++count, {passive:false});
            document.addEventListener("touchcancel", () => document.title = "Cancelled " + count);
            requestAnimationFrame(() => setTimeout(() => document.title = "Ready", 350));
            </script>""" }.use { site ->
            try {
                val tab = ui.runOnIdle {
                    model.configure(model.prefs.copy(hideBottomToolbar = true))
                    model.open(site.origin + "/feed")
                    model.pool.active!!
                }
                ui.waitUntil(15_000) { tab.progress == 100 && tab.firstPaintMs >= 0 && tab.page.title == "Ready" }
                val page = ui.runOnIdle { model.panes.bounds.getValue(tab.id) }
                fun press(at: Offset, count: Int): Long {
                    val down = SystemClock.uptimeMillis()
                    touch(MotionEvent.ACTION_DOWN, at, down)
                    ui.waitUntil(4_000) { tab.page.title == "Pressed $count" }
                    return down
                }
                fun assertCancelled(count: Int, drawer: Boolean?) {
                    ui.waitUntil(4_000) { model.panel != null || tab.page.title == "Cancelled $count" }
                    ui.runOnIdle {
                        assertNull(model.panel)
                        assertEquals(drawer, model.drawerOnRight)
                        assertEquals("Cancelled $count", tab.page.title)
                    }
                }
                for ((index, right) in listOf(true, false).withIndex()) {
                    val start = Offset(if (right) page.right - 10 else page.left + 10, page.center.y)
                    val down = press(start, index + 1)
                    // Android takes the gesture before forwarding a MOVE to the app.
                    touch(MotionEvent.ACTION_CANCEL, start, down)
                    ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
                    assertCancelled(index + 1, right)
                    ui.onRoot().performTouchInput { click(Offset(if (right) 8f else width - 8f, centerY)) }
                    ui.runOnIdle { assertFalse(model.drawer) }
                }
                press(page.center, 3)
                ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
                ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
                assertCancelled(3, null)

                val down = SystemClock.uptimeMillis()
                touch(MotionEvent.ACTION_DOWN, page.center, down)
                try {
                    ui.waitUntil(4_000) { model.panel is Panel.Link }
                    assertEquals(Panel.Link(site.origin + "/story"), model.panel)
                } finally { touch(MotionEvent.ACTION_UP, page.center, down) }
            } finally { ui.runOnIdle { model.dismiss(); model.change(original); model.forget() } }
        }
    }
}
