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
    private fun touch(action: Int, point: Offset, down: Long) = ui.runOnUiThread {
        val finger = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val at = MotionEvent.PointerCoords().apply { x = point.x; y = point.y; pressure = 1f; size = 1f }
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, arrayOf(finger),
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
            val down = SystemClock.uptimeMillis()
            touch(MotionEvent.ACTION_DOWN, start, down)
            touch(MotionEvent.ACTION_UP, start.copy(x = middle), down)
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
}
