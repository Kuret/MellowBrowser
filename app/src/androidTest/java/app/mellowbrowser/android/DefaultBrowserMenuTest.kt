package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DefaultBrowserMenuTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun browserChoiceOnlyAppearsInsideTheMenu() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val row = ui.onNodeWithText("Default browser")
        try {
            for (private in listOf(false, true)) {
                if (private) ui.runOnIdle { model.privateTabs(newTab = true); model.dismiss() }
                row.assertDoesNotExist()
                ui.runOnIdle { model.panel = Panel.Menu }
                row.performScrollTo().assertIsDisplayed().assertHasClickAction()
                ui.runOnIdle {
                    assertEquals(Panel.Menu, model.panel)
                    assertEquals(private, model.privateMode)
                }
                ui.onNodeWithContentDescription("Dismiss").performClick()
                row.assertDoesNotExist()
            }
        } finally {
            ui.runOnIdle { model.dismiss(); model.closePrivate() }
        }
    }
}
