package app.mellowbrowser.android

import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ControlsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun customGesturesAndHardwareShortcutsShareBrowserNavigation() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val here = original.sidebar.current
        try {
            val other = ui.runOnIdle {
                model.change(original.sidebar.createSpace("Music", null))
                model.panel = Panel.Controls
                model.sidebar.current
            }
            ui.onNodeWithText("Bottom toolbar").performClick()
            ui.onNodeWithText("Switch spaces").performClick()
            ui.onNodeWithText("Reverse swipe direction").performClick()
            ui.onNodeWithText("Next space").performScrollTo().performClick()
            val entry = ui.onNode(hasSetTextAction())
            entry.performTextReplacement("t")
            ui.onNodeWithText("assigned to", substring = true).assertExists()
            entry.performTextReplacement("8")
            ui.onNodeWithText("Use Ctrl+8").performScrollTo().performClick()
            ui.runOnIdle {
                model.dismiss()
                model.swipe(model.prefs.controls.toolbar, left = true)
                assertEquals(here, model.sidebar.current)
                val ctrl = KeyEvent(1, 2, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_8, 0, KeyEvent.META_CTRL_ON)
                assertTrue(ui.activity.onKeyShortcut(ctrl.keyCode, ctrl))
                assertEquals(other, model.sidebar.current)
                model.panel = Panel.Controls
            }
            ui.onNodeWithText("Restore default gestures and shortcuts").performScrollTo().performClick()
            ui.runOnIdle { assertEquals(Controls(), model.prefs.controls) }
        } finally {
            ui.runOnIdle {
                model.dismiss(); model.configure(original.preferences)
                model.change(original.sidebar)
            }
        }
    }
}
