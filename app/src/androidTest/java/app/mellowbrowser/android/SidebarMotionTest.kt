package app.mellowbrowser.android

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SidebarMotionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun inwardSwipesCanCancelAndReverseOnEitherSide() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.prefs
        try {
            for (right in listOf(true, false)) {
                ui.runOnIdle { model.configure(original.copy(rightSide = right, reduceMotion = !right)) }
                ui.onRoot().performTouchInput {
                    down(Offset(width * if (right) .97f else .03f, centerY))
                    moveTo(center)
                    cancel()
                }
                ui.runOnIdle { assertFalse(model.drawer) }
                ui.onRoot().performTouchInput {
                    swipe(Offset(width * if (right) .97f else .03f, centerY), center)
                }
                ui.onNodeWithContentDescription("New space").assertIsDisplayed()
                ui.onNodeWithContentDescription("Hide sidebar").performClick()
                ui.runOnIdle { assertFalse(model.drawer) }
            }
        } finally {
            ui.runOnIdle { model.dismiss(); model.configure(original) }
        }
    }
}
