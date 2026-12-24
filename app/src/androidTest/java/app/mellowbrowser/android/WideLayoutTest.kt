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

    @androidx.test.filters.LargeTest
    @Test fun extensionActionsFollowTheAnchor() {
        checkPopup(ui, ui.activity.model, wide = true) { ui.activityRule.scenario.recreate() }
    }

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

    private fun drag(from: Offset, to: Offset, hold: Boolean = false) {
        ui.onRoot().performTouchInput {
            down(from)
            if (hold) advanceEventTime(750)
            moveTo((from + to) / 2f)
            moveTo(to)
            up()
        }
        ui.waitForIdle()
    }

    @Test fun dragLivePagesResizeSwapAndPromoteGlance() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val prefs = model.prefs
        val pool = model.pool
        TestSite { "<title>${it.drop(1)}</title><body>Pane</body>" }.use { site ->
            try {
                ui.runOnIdle {
                    model.configure(prefs.copy(wideSidebar = WideSidebar.OPEN, rightSide = true))
                    model.open(site.origin + "/Notes")
                }
                ui.waitUntil(20_000) { pool.active?.page?.title == "Notes" }
                val notes = pool.active!!.id
                ui.runOnIdle { model.open(site.origin + "/Desk") }
                ui.waitUntil(20_000) { pool.active?.page?.title == "Desk" }
                val desk = pool.active!!
                val panes = model.panes
                val page = ui.runOnIdle {
                    assertTrue("Window has capacity ${panes.capacity}", panes.capacity >= 2)
                    panes.bounds.getValue(desk.id)
                }
                val source = ui.onNodeWithText("Notes").fetchSemanticsNode().boundsInRoot.center
                drag(source, page.centerLeft + Offset(70f, 0f), hold = true)
                ui.waitUntil(12_000) { pool.visibleTabs.size == 2 }
                ui.onNodeWithContentDescription("Pane 1").assertIsSelected()
                val left = ui.runOnIdle { panes.bounds.getValue(notes) }
                val bar = ui.onNodeWithContentDescription("Resize columns")
                val scale = ui.activity.resources.displayMetrics.density
                bar.performTouchInput { swipe(center, center + Offset(50 * scale, 0f), 400) }
                val right = ui.runOnIdle {
                    assertTrue(panes.bounds.getValue(notes).width > left.width + 10 * scale)
                    panes.bounds.getValue(desk.id)
                }
                val focusAt = android.os.SystemClock.elapsedRealtime()
                ui.onRoot().performTouchInput { click(right.center) }
                ui.waitUntil(5_000) { pool.active === desk }
                val ms = android.os.SystemClock.elapsedRealtime() - focusAt
                android.util.Log.i("MellowPanes", "paneFocusMs=$ms appPssKiB=${android.os.Debug.getPss()}")
                ui.onNodeWithContentDescription("Pane 2").assertIsSelected()
                val second = ui.onNodeWithContentDescription("Pane 2").fetchSemanticsNode().boundsInRoot.center
                drag(second, left.center)
                ui.runOnIdle {
                    assertEquals(listOf(desk.id, notes), panes.view!!.tabs)
                    assertSame(desk, pool.active)
                }
                ui.activityRule.scenario.recreate()
                ui.onNodeWithContentDescription("Pane 1").assertIsSelected()
                ui.runOnIdle {
                    assertSame(desk, pool.active)
                    assertEquals(2, pool.visibleTabs.size)
                }
                ui.onNodeWithContentDescription("Remove pane 2").performClick()
                ui.waitUntil(5000) { pool.visibleTabs.size == 1 }
                ui.runOnIdle { model.glances.show(site.origin + "/GlancePage") }
                ui.waitUntil(15_000) { pool.preview?.page?.title == "GlancePage" }
                val preview = pool.preview!!
                val handle = ui.onNodeWithText("Glance").fetchSemanticsNode().boundsInRoot.center
                val end = ui.runOnIdle { panes.bounds.getValue(desk.id).centerRight - Offset(48f, 0f) }
                drag(handle, end)
                ui.waitUntil(12_000) { pool.preview == null && pool.visibleTabs.size == 2 }
                ui.runOnIdle {
                    assertFalse(preview.session.isOpen)
                    assertNotSame(preview.session, pool.active!!.session)
                    assertEquals(site.origin + "/GlancePage", pool.active!!.page.url)
                    assertTrue(pool.visibleTabs.containsKey(desk.id))
                }
                ui.onAllNodesWithContentDescription("Manage split")[0].performClick()
                ui.onNodeWithText("Show one page").performClick()
                ui.waitUntil(5_000) { pool.visibleTabs.size == 1 }
                ui.runOnIdle { assertEquals(3, model.sidebar.normal.size) }
            } finally {
                ui.runOnIdle {
                    model.dismiss(); model.panes.reset(); model.glances.clear()
                    model.change(original); model.configure(prefs); model.forget()
                }
            }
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
