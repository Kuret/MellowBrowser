package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ToolbarTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun swipingTheAddressCyclesTabsWithoutOpeningFinder() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>Toolbar</title>" }.use { site ->
            try {
                val a = ui.runOnIdle { model.open(site.origin + "/one"); model.sidebar.active!!.id }
                val b = ui.runOnIdle { model.open(site.origin + "/two"); model.sidebar.active!!.id }
                val address = ui.onNodeWithContentDescription("Address")
                address.performTouchInput { swipeRight() }
                ui.waitUntil(5_000) { model.sidebar.active?.id == a }
                address.performTouchInput { swipeLeft() }
                ui.waitUntil(5_000) { model.sidebar.active?.id == b }
                ui.runOnIdle { assertNull(model.finder) }
                address.performTouchInput { swipeUp() }
                ui.runOnIdle { assertEquals(b, model.sidebar.active?.id) }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun editHideAndRestoreThePhoneToolbar() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val before = model.prefs
        try {
            ui.runOnIdle { model.panel = Panel.Toolbar }
            ui.onNodeWithContentDescription("Remove Show sidebar from toolbar").performClick()
            ui.onNodeWithText("Forward").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Move Forward earlier").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Dismiss").performClick()
            ui.onNodeWithContentDescription("Forward").assertIsDisplayed()
            ui.onNodeWithContentDescription("Show sidebar").assertDoesNotExist()
            ui.onNodeWithContentDescription("Menu").performClick()
            ui.onNodeWithText("Show sidebar").performClick()
            ui.onNodeWithContentDescription("New space").assertIsDisplayed()
            ui.runOnIdle { model.dismiss(); model.panel = Panel.Toolbar }
            ui.onNodeWithText("Restore default toolbar").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Dismiss").performClick()
            ui.runOnIdle { assertTrue(model.prefs.toolbar.isEmpty()) }
            ui.onNodeWithContentDescription("Show sidebar").assertIsDisplayed()
        } finally {
            ui.runOnIdle { model.dismiss(); model.configure(before) }
        }
    }
}
