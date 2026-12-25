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
            ui.onNode(hasContentDescription("Back") and hasAnyAncestor(isDialog())).performClick()
            ui.runOnIdle { assertEquals(Panel.Search, model.panel) }
            ui.onNode(isDialog()).performTouchInput { click(Offset(3f, centerY)) }
            ui.runOnIdle { assertEquals(Panel.Settings, model.panel) }
            ui.onNode(hasContentDescription("Back") and hasAnyAncestor(isDialog())).assertDoesNotExist()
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

    @Test fun theSettingsIndexGroupsControlsOffTheLandingPage() {
        val model = settings()
        try {
            ui.onNodeWithText("Show on the right").assertDoesNotExist()
            ui.onNodeWithText("Remember history").assertDoesNotExist()
            ui.onNodeWithText("Browser updates").assertExists()
            ui.onNodeWithText("Zen Sync").assertExists()
            choose("Appearance and layout")
            ui.onNodeWithText("Hide bottom toolbar").performScrollTo().assertIsDisplayed()
        } finally { ui.runOnIdle { model.dismiss() } }
    }

    @Test fun bothPathsToSidebarEdgesReturnToTheirOwnPage() {
        val model = settings()
        val before = model.prefs
        try {
            choose("Appearance and layout")
            choose("Hide bottom toolbar")
            ui.runOnIdle { assertTrue(model.prefs.hideBottomToolbar) }
            choose("Sidebar edges")
            choose("Left edge")
            ui.onNodeWithText("Hide bottom toolbar").assertIsOn()
            pressBack()
            choose("Gestures and keyboard")
            choose("Sidebar edges")
            choose("Off")
            ui.onNodeWithText("Reverse swipe direction").assertExists()
            ui.runOnIdle { assertFalse(model.prefs.controls.edge); assertFalse(model.prefs.hideBottomToolbar) }
            pressBack()
            choose("Appearance and layout")
            ui.onNodeWithText("Hide bottom toolbar").assertIsNotEnabled().assertIsOff()
        } finally { ui.runOnIdle { model.dismiss(); model.configure(before) } }
    }

    @Test fun settingsGroupsLeadToTheirOriginalControls() {
        val model = settings()
        try {
            for ((group, label) in listOf(
                "Tabs and spaces" to "Auto-archive",
                "Links and sites" to "Glance controls",
                "Privacy and security" to "Password managers",
                "Data and recovery" to "Diagnostics",
            )) {
                choose(group)
                choose(label)
                ui.onNode(hasContentDescription("Back") and hasAnyAncestor(isDialog())).performClick()
                ui.onNodeWithText(group).assertIsDisplayed()
                pressBack()
                ui.onNodeWithText("Settings").assertIsDisplayed()
            }
        } finally { ui.runOnIdle { model.dismiss() } }
    }
}
