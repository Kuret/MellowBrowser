package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Offset
import app.mellowbrowser.core.WideSidebar
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WideLayoutTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun resizingAndCollapsingTheSidebarSurvivesRecreation() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.prefs
        val scale = ui.activity.resources.displayMetrics.density
        try {
            ui.runOnIdle { model.configure(original.copy(railWidth = 246, rightSide = true, wideSidebar = WideSidebar.OPEN)) }
            ui.onNodeWithContentDescription("Resize sidebar").performTouchInput {
                swipe(center, center - Offset(92 * scale, 0f), durationMillis = 550)
            }
            ui.waitUntil(3000) { model.prefs.railWidth > 290 }
            val moved = model.prefs.railWidth
            ui.onNodeWithContentDescription("Hide sidebar").performClick()
            ui.onNodeWithContentDescription("Switch spaces").assertIsDisplayed()
            ui.activityRule.scenario.recreate()
            ui.onNodeWithContentDescription("Show sidebar").assertIsDisplayed().performClick()
            ui.onNodeWithContentDescription("Resize sidebar").assertIsDisplayed()
            ui.runOnIdle {
                assertEquals(moved, model.prefs.railWidth)
                assertEquals(WideSidebar.OPEN, model.prefs.wideSidebar)
            }
        } finally {
            ui.runOnIdle { model.dismiss(); model.configure(original) }
        }
    }

    @Test fun changingSidesAndHidingTheRailPreservesTheCurrentTab() {
        org.junit.Assume.assumeTrue(ui.activity.resources.configuration.screenWidthDp >= 700)
        val site = TestSite { "<title>Example Domain</title>" }
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val prefs = model.prefs
        val width = ui.onRoot().fetchSemanticsNode().boundsInRoot.width
        val menu = ui.onNodeWithContentDescription("Menu")
        try {
            ui.onNodeWithContentDescription("Hide sidebar").assertIsDisplayed()
            assertTrue(menu.fetchSemanticsNode().boundsInRoot.center.x > width/2)
            ui.onNodeWithText("New Tab").performClick()
            val address = ui.onNodeWithContentDescription("Search or enter address")
            address.assertIsFocused()
            address.performTextInput(site.origin + "/")
            address.performImeAction()
            ui.waitUntil(30_000) { model.pool.active?.let { it.failed || (it.progress == 100 && it.page.title == "Example Domain") } == true }
            val live = model.pool.active!!
            ui.onNodeWithText("Example Domain").assertIsSelected()
            menu.performClick()
            ui.onNodeWithText("Pin to space").performClick()
            ui.onNodeWithText("Example Domain").assertIsSelected()
            menu.performClick()
            ui.onNodeWithText("Settings").performScrollTo().performClick()
            ui.onNodeWithText("Show on the right").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Dismiss").performClick()
            assertTrue(menu.fetchSemanticsNode().boundsInRoot.center.x < width/2)
            ui.onNodeWithContentDescription("Hide sidebar").performClick()
            ui.onNodeWithContentDescription("Show sidebar").assertIsDisplayed().performClick()
            ui.onNodeWithText("Example Domain").assertIsSelected()
            ui.activityRule.scenario.recreate()
            ui.onNodeWithText("Example Domain").assertIsSelected()
            ui.runOnIdle { assertSame(live, model.pool.active); assertTrue(live.session.isOpen) }
            ui.onNodeWithContentDescription("Address").performClick()
            address.assertIsFocused()
            address.performTextReplacement(site.origin + "/?qa=returned")
            address.performImeAction()
            ui.waitUntil(30_000) {
                live.page.url.endsWith("?qa=returned") && live.progress == 100 && live.page.title == "Example Domain"
            }
            ui.runOnIdle {
                assertSame(live, model.pool.active)
                assertFalse(live.failed)
                assertNotEquals(live.page.url, model.sidebar.active!!.url)
            }
        } finally {
            site.close()
            ui.runOnIdle { model.dismiss(); model.change(original); model.configure(prefs); model.forget() }
        }
    }
}
