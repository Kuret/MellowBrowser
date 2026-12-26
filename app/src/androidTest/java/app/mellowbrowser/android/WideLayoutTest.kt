package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Offset
import app.mellowbrowser.core.WideSidebar
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.window.layout.FoldingFeature.Orientation
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.TestWindowLayoutInfo
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import java.util.concurrent.atomic.AtomicInteger
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WideLayoutTest {
    @get:Rule(order = 0) val posture = WindowLayoutInfoPublisherRule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    @Test fun pullingAnUnfocusedPaneRefreshesOnlyThatPage() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val loads = mapOf("/notes" to AtomicInteger(), "/story" to AtomicInteger())
        TestSite { path ->
            loads[path]?.let { count ->
                """<meta name="viewport" content="width=device-width">
                    <body style="height:600vh">$path<script>requestAnimationFrame(() => requestAnimationFrame(() =>
                        document.title = "$path ${count.incrementAndGet()}"))</script>"""
            }.orEmpty()
        }.use { site ->
            try {
                val a = ui.runOnIdle { model.open(site.origin + "/notes"); model.pool.active!! }
                val b = ui.runOnIdle { model.open(site.origin + "/story"); model.pool.active!! }
                ui.runOnIdle { model.panes.add(a.id) }
                ui.waitUntil(15_000) {
                    a.progress == 100 && b.progress == 100 && a.page.title == "/notes 1" && b.page.title == "/story 1"
                }
                val target = if (model.pool.active === b) a else b
                val page = ui.runOnIdle { model.panes.bounds.getValue(target.id) }
                ui.onRoot().performTouchInput { down(Offset(page.center.x, page.top + page.height * .25f)) }
                ui.onRoot().performTouchInput { moveBy(Offset(0f, page.height * .5f), 150) }
                ui.waitUntil(3_000) {
                    ui.onAllNodesWithContentDescription("Release to refresh").fetchSemanticsNodes().isNotEmpty()
                }
                ui.onRoot().performTouchInput { up() }
                ui.waitUntil(15_000) { target.progress == 100 && target.page.title.endsWith(" 2") }
                assertSame(target, model.pool.active)
                assertEquals(2, model.pool.visibleTabs.size)
                assertEquals(3, loads.values.sumOf { it.get() })
            } finally {
                ui.runOnIdle { model.panes.reset(); model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun changingHingeDirectionKeepsBothSessionsAndFinderInput() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>${it.drop(1)}</title>" }.use { site ->
            try {
                val a = ui.runOnIdle { model.open(site.origin + "/Left"); model.pool.active!! }
                val b = ui.runOnIdle { model.open(site.origin + "/Right"); model.pool.active!! }
                ui.runOnIdle { model.panes.add(a.id) }
                ui.waitUntil(15_000) { model.pool.visibleTabs.size == 2 && a.page.title == "Left" && b.page.title == "Right" }
                // Two pages leave room for an icon rail on a Fold and a full sidebar on a larger tablet.
                fun sidebarMode() = ui.runOnUiThread {
                    when {
                        model.docked -> WideSidebar.OPEN
                        model.railVisible -> WideSidebar.RAIL
                        else -> WideSidebar.HIDDEN
                    }
                }
                ui.waitForIdle()
                val initial = sidebarMode()
                assertNotEquals(WideSidebar.HIDDEN, initial)
                val vertical = ui.runOnIdle { FoldingFeature(ui.activity, size = 36, orientation = Orientation.VERTICAL) }
                posture.overrideWindowLayoutInfo(TestWindowLayoutInfo(listOf(vertical)))
                ui.waitForIdle()
                ui.waitUntil(5000) { sidebarMode() == WideSidebar.HIDDEN }
                ui.runOnIdle {
                    val bounds = model.panes.bounds
                    assertTrue(bounds.getValue(b.id).right <= vertical.bounds.left + 2)
                    assertTrue(bounds.getValue(a.id).left >= vertical.bounds.right - 2)
                }
                ui.onNodeWithContentDescription("Address").performClick()
                val finder = ui.onNodeWithContentDescription("Search or enter address")
                finder.performTextReplacement("still typing")
                val horizontal = ui.runOnIdle { FoldingFeature(ui.activity, size = 36, orientation = Orientation.HORIZONTAL) }
                posture.overrideWindowLayoutInfo(TestWindowLayoutInfo(listOf(horizontal)))
                ui.waitForIdle()
                finder.assertIsFocused().assertTextContains("still typing")
                ui.runOnIdle { model.dismiss() }
                ui.waitForIdle()
                ui.waitUntil(5000) { model.panes.bounds[a.id]?.top?.let { it >= horizontal.bounds.bottom - 2 } == true }
                ui.runOnIdle { assertTrue(model.panes.bounds.getValue(b.id).bottom <= horizontal.bounds.top + 2) }
                posture.overrideWindowLayoutInfo(TestWindowLayoutInfo())
                ui.waitUntil(5000) { sidebarMode() == initial }
                ui.runOnIdle {
                    assertSame(a, model.pool.active)
                    assertSame(b, model.pool.visibleTabs[b.id])
                    assertTrue(a.session.isOpen && b.session.isOpen)
                }
            } finally {
                ui.runOnIdle { model.panes.reset(); model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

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
            ui.onNodeWithContentDescription("Collapse sidebar").performClick()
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
                    val persisted = app.mellowbrowser.core.Profile.read(model.profile.encode())
                    val restored = persisted.layouts.getValue(model.sidebar.current)
                    assertEquals(panes.view, restored.view(persisted.sidebar))
                    assertTrue(restored.positions.isNotEmpty())
                    assertEquals(restored.positions, panes.positions)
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
                ui.runOnIdle {
                    assertEquals(3, model.sidebar.normal.size)
                    model.glances.show(site.origin + "/Dismiss")
                }
                ui.waitUntil(15_000) { pool.preview?.page?.title == "Dismiss" }
                val dismiss = ui.onNodeWithText("Glance").fetchSemanticsNode().boundsInRoot.center
                drag(dismiss, dismiss + Offset(2f, 160 * scale))
                ui.waitUntil(5_000) { pool.preview == null }
                ui.runOnIdle {
                    assertEquals(1, pool.visibleTabs.size)
                    assertEquals(3, model.sidebar.normal.size)
                }
            } finally {
                ui.runOnIdle {
                    model.dismiss(); model.panes.reset(); model.glances.clear()
                    model.change(original); model.configure(prefs); model.forget()
                }
            }
        }
    }

    @Test fun eitherEdgeOpensHiddenSidebarAndTheOppositeEdgeMovesADockedSidebar() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.prefs
        val width = ui.onRoot().fetchSemanticsNode().boundsInRoot.width
        fun drag(right: Boolean) {
            ui.onRoot().performTouchInput {
                swipe(Offset(if (right) width - 8f else 8f, centerY),
                    Offset(if (right) width * .81f else width * .19f, centerY), durationMillis = 300)
            }
        }
        fun isRight() = ui.onNodeWithText("New Tab").fetchSemanticsNode().boundsInRoot.center.x > width/2
        try {
            ui.runOnIdle { model.configure(original.copy(rightSide = true, wideSidebar = WideSidebar.OPEN)) }
            assertTrue(isRight())
            drag(false)
            assertFalse(isRight())
            ui.runOnIdle { assertFalse(model.prefs.rightSide); assertTrue(model.docked) }
            drag(true)
            assertTrue(isRight())
            ui.runOnIdle { model.configure(original.copy(rightSide = true, wideSidebar = WideSidebar.HIDDEN)) }
            for (right in listOf(false, true)) {
                drag(right)
                ui.runOnIdle { assertTrue(model.drawer); assertTrue(model.prefs.rightSide) }
                assertEquals(right, isRight())
                ui.onNodeWithContentDescription("Hide sidebar").performClick()
            }
        } finally {
            ui.runOnIdle { model.dismiss(); model.configure(original) }
        }
    }

    @Test fun settingsDismissFromEitherSideOfTheCard() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        try {
            for (right in listOf(true, false)) {
                ui.runOnIdle { model.panel = Panel.Settings }
                ui.onNode(isDialog()).performTouchInput { click(Offset(width * if (right) .92f else .08f, centerY)) }
                ui.runOnIdle { assertNull(model.panel) }
            }
        } finally { ui.runOnIdle { model.dismiss() } }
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
            ui.onNodeWithContentDescription("Collapse sidebar").assertIsDisplayed()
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
            ui.onNodeWithText("Appearance and layout").performScrollTo().performClick()
            ui.onNodeWithText("Show on the right").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Dismiss").performClick()
            assertTrue(menu.fetchSemanticsNode().boundsInRoot.center.x < width/2)
            ui.onNodeWithContentDescription("Collapse sidebar").performClick()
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
