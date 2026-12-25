package app.mellowbrowser.android

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsNavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun settings() = ui.activity.model.also { model ->
        ui.waitUntil(20_000) { model.ready }
        ui.runOnIdle { model.panel = Panel.Settings }
    }

    private fun choose(text: String) = ui.onNodeWithText(text).performScrollTo().performClick()

    @Test fun systemBackReturnsToTheActualSettingsPage() {
        val model = settings()
        try {
            choose("Search")
            ui.onNodeWithText("Add search engine").assertExists()
            pressBack()
            ui.runOnIdle { assertEquals(Panel.Settings, model.panel) }
            ui.onNodeWithText("Search").assertIsDisplayed()
            choose("Search")
            ui.onNodeWithContentDescription("Dismiss").performClick()
            ui.runOnIdle { assertNull(model.panel) }
        } finally { ui.runOnIdle { model.dismiss() } }
    }

    @Test fun tappingInsideKeepsTheSheetOpenAndTappingTheSideMarginDismissesIt() {
        val model = settings()
        try {
            ui.onNodeWithText("Settings").performClick()
            ui.runOnIdle { assertEquals(Panel.Settings, model.panel) }
            ui.onNode(isDialog()).performTouchInput { click(Offset(3f, centerY)) }
            ui.runOnIdle { assertNull(model.panel) }
        } finally { ui.runOnIdle { model.dismiss() } }
    }

    @Test fun editorBackAndOutsideTapEachGoUpOneLevel() {
        val model = settings()
        try {
            choose("Search")
            choose("Add search engine")
            ui.onNodeWithContentDescription("Previous page").performClick()
            ui.runOnIdle { assertEquals(Panel.Search, model.panel) }
            ui.onNode(isDialog()).performTouchInput { click(Offset(3f, centerY)) }
            ui.runOnIdle { assertEquals(Panel.Settings, model.panel) }
            ui.onNodeWithContentDescription("Previous page").assertDoesNotExist()
        } finally { ui.runOnIdle { model.dismiss() } }
    }

    @Test fun cancellingAConfirmationKeepsTheSettingsPath() {
        val model = settings()
        try {
            ui.runOnIdle {
                model.child(Panel.Protection)
                model.panel = Panel.Confirm("Clear?", "Clear") { fail("Unexpected confirmation") }
            }
            ui.onNodeWithText("Cancel").performClick()
            ui.runOnIdle { assertEquals(Panel.Protection, model.panel) }
            pressBack()
            ui.runOnIdle { assertEquals(Panel.Settings, model.panel) }
        } finally { ui.runOnIdle { model.dismiss() } }
    }
}
