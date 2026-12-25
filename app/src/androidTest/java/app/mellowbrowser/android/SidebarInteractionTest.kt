package app.mellowbrowser.android

import androidx.activity.BackEventCompat
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SidebarInteractionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun ready() = ui.activity.model.also { model -> ui.waitUntil(20_000) { model.ready } }

    private fun withHistory(edge: SidebarEdge = SidebarEdge.EITHER, test: (BrowserModel, LiveTab) -> Unit) {
        val model = ready()
        val before = model.profile
        TestSite { "<title>${it.drop(1)}</title>" }.use { site ->
            try {
                ui.runOnIdle {
                    model.configure(before.preferences.copy(controls = Controls(edgeSide = edge), hideBottomToolbar = true))
                    model.change(before.sidebar.createSpace("Reading", null))
                    model.open(site.origin + "/Start")
                }
                ui.waitUntil(15_000) { model.pool.active?.let { it.page.title == "Start" && it.progress == 100 } == true }
                val tab = model.pool.active!!
                for (title in listOf("Earlier", "Middle", "End")) {
                    ui.runOnIdle { tab.session.loadUri(site.origin + "/" + title) }
                    ui.waitUntil(12_000) { tab.page.title == title && tab.back && tab.progress == 100 }
                }
                ui.waitUntil(5_000) { tab.previous.size == 3 }
                test(model, tab)
            } finally {
                ui.runOnIdle { model.dismiss(); model.configure(before.preferences); model.change(before.sidebar); model.forget() }
            }
        }
    }

    @Test fun repeatedTouchSwipesNavigateWithoutMovingOrDismissingTheDrawer() = withHistory { model, tab ->
        val space = model.sidebar.current
        fun swipeIn(right: Boolean = false) = ui.onRoot().performTouchInput {
            swipe(Offset(width * if (right) .97f else .03f, centerY), center)
        }
        swipeIn()
        ui.onNodeWithText("New Tab").assertIsDisplayed()
        ui.onRoot().performTouchInput {
            down(Offset(width * .03f, centerY))
            moveTo(center)
            cancel()
        }
        ui.runOnIdle { assertEquals("End", tab.page.title); assertEquals(false, model.drawerOnRight) }
        for ((right, page) in listOf(false to "Middle", true to "Earlier", false to "Start")) {
            swipeIn(right)
            ui.runOnIdle {
                assertEquals(false, model.drawerOnRight)
                assertEquals(space, model.sidebar.current)
                assertSame(tab, model.pool.active)
            }
            ui.waitUntil(10_000) { tab.page.title == page && tab.progress == 100 }
        }
        ui.waitUntil(5_000) { !tab.back }
        swipeIn()
        ui.runOnIdle { assertEquals(false, model.drawerOnRight); assertEquals("Start", tab.page.title) }
        ui.onRoot().performTouchInput { click(Offset(width - 10f, centerY)) }
        ui.runOnIdle { assertFalse(model.drawer); assertEquals("Start", tab.page.title) }
    }

    @Test fun androidEdgeSwipesNavigateHistoryWithoutDismissingTheDrawer() = withHistory(SidebarEdge.RIGHT) { model, tab ->
        val activity = ui.activity
        val dispatcher = activity.onBackPressedDispatcher
        fun begin(edge: Int) = ui.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(800f, 450f, 0f, edge))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(420f, 450f, .8f, edge))
        }
        begin(BackEventCompat.EDGE_RIGHT)
        ui.runOnIdle { dispatcher.onBackPressed() }
        val row = ui.onNodeWithText("New Tab")
        val initial = row.fetchSemanticsNode().boundsInRoot
        begin(BackEventCompat.EDGE_LEFT)
        assertEquals(initial, row.fetchSemanticsNode().boundsInRoot)
        ui.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        ui.runOnIdle { assertEquals("End", tab.page.title); assertEquals(true, model.drawerOnRight) }
        begin(BackEventCompat.EDGE_RIGHT)
        ui.runOnIdle { dispatcher.onBackPressed() }
        ui.runOnIdle { assertEquals(true, model.drawerOnRight) }
        ui.waitUntil(10_000) { tab.page.title == "Middle" && tab.progress == 100 }
        ui.runOnIdle {
            // Some quick swipes only provide a cancelled edge touch followed by Back.
            val touches = requireNotNull(activity.edgeTouches)
            touches.down(1080f, 560f, 1080, 60f, 60f)
            touches.cancelled(android.os.SystemClock.uptimeMillis())
            dispatcher.onBackPressed()
        }
        ui.waitUntil(10_000) { tab.page.title == "Earlier" && tab.progress == 100 }
        ui.runOnIdle { assertEquals(true, model.drawerOnRight) }
        begin(BackEventCompat.EDGE_LEFT)
        ui.runOnIdle { dispatcher.onBackPressed() }
        ui.waitUntil(10_000) { tab.page.title == "Start" && tab.progress == 100 }
        ui.runOnIdle { assertEquals(true, model.drawerOnRight) }
        pressBack()
        ui.runOnIdle { assertFalse(model.drawer) }
    }

    @Test fun oppositeEdgeOpensOverAnActualPageWithoutChangingTheDefaultSide() {
        val model = ready()
        val original = model.profile
        TestSite { "<title>Field notes</title>" }.use { site ->
            try {
                ui.runOnIdle { model.configure(model.prefs.copy(rightSide = true)); model.open(site.origin + "/") }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Field notes" }
                val session = model.pool.active
                val width = ui.onRoot().fetchSemanticsNode().boundsInRoot.width
                for (right in listOf(false, true)) {
                    ui.onRoot().performTouchInput {
                        swipe(Offset(width * if (right) .97f else .03f, centerY), center)
                    }
                    ui.runOnIdle { assertTrue(model.drawer); assertTrue(model.prefs.rightSide) }
                    val centre = ui.onNodeWithText("New Tab").fetchSemanticsNode().boundsInRoot.center
                    assertEquals(right, centre.x > width / 2f)
                    ui.onNodeWithText("Field notes").performClick()
                    ui.runOnIdle { assertFalse(model.drawer); assertSame(session, model.pool.active) }
                }
            } finally {
                ui.runOnIdle { model.dismiss(); model.configure(original.preferences); model.change(original.sidebar); model.forget() }
            }
        }
    }

    @Test fun hiddenToolbarKeepsMenuSettingsAndPageFindWithinReach() {
        val model = ready()
        val before = model.profile
        TestSite { "<title>Field notes</title><p>Things to remember</p>" }.use { site ->
            try {
                ui.runOnIdle {
                    model.configure(before.preferences.copy(hideBottomToolbar = true))
                    model.open(site.origin + "/")
                }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Field notes" }
                ui.onNodeWithContentDescription("Menu").assertDoesNotExist()
                ui.onNodeWithContentDescription("Address").assertDoesNotExist()
                ui.onRoot().performTouchInput { swipe(Offset(12f, centerY), center) }
                ui.onNodeWithContentDescription("Menu").assertIsDisplayed().performClick()
                ui.onNodeWithText("Settings").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("Find in page").performScrollTo().performClick()
                ui.onNodeWithContentDescription("Find in page").assertIsDisplayed().performTextInput("Things")
                ui.onNodeWithContentDescription("Close find in page").performClick()
                ui.onNodeWithContentDescription("Menu").assertDoesNotExist()
                ui.runOnIdle { model.configure(model.prefs.copy(controls = Controls(edge = false))) }
                ui.onNodeWithContentDescription("Menu").assertIsDisplayed()
            } finally {
                ui.runOnIdle { model.dismiss(); model.configure(before.preferences); model.change(before.sidebar); model.forget() }
            }
        }
    }

    @Test fun edgeChoiceIgnoresVerticalScrollAndDisabledSides() {
        val model = ready()
        val before = model.prefs
        try {
            ui.runOnIdle { model.configure(before.copy(controls = Controls(edgeSide = SidebarEdge.LEFT))) }
            ui.onRoot().performTouchInput { swipe(Offset(8f, centerY), Offset(10f, centerY / 2)) }
            ui.runOnIdle { assertFalse(model.drawer) }
            ui.onRoot().performTouchInput { swipe(Offset(width - 8f, centerY), center) }
            ui.runOnIdle { assertFalse(model.drawer) }
            ui.onRoot().performTouchInput {
                down(Offset(8f, centerY))
                moveTo(center)
                cancel()
            }
            ui.runOnIdle { assertFalse(model.drawer) }
            ui.onRoot().performTouchInput { swipe(Offset(8f, centerY), center) }
            ui.runOnIdle { assertEquals(false, model.drawerOnRight) }
            ui.onNodeWithContentDescription("Hide sidebar").performClick()
            ui.onNodeWithContentDescription("Show sidebar").performClick()
            ui.runOnIdle { assertEquals(before.rightSide, model.drawerOnRight) }
        } finally { ui.runOnIdle { model.dismiss(); model.configure(before) } }
    }

    @Test fun systemEdgeSwipeCancelsThenOpensOnItsOwnSide() {
        val model = ready()
        val dispatcher = ui.activity.onBackPressedDispatcher
        fun event(progress: Float) = BackEventCompat(300f * progress, 480f, progress, BackEventCompat.EDGE_LEFT)
        fun begin() {
            ui.runOnIdle {
                dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
                dispatcher.dispatchOnBackProgressed(event(.67f))
            }
        }
        try {
            begin()
            ui.onNodeWithContentDescription("New space").assertExists()
            ui.runOnIdle { assertFalse(model.drawer); dispatcher.dispatchOnBackCancelled() }
            ui.onNodeWithContentDescription("New space").assertDoesNotExist()
            begin()
            ui.runOnIdle { dispatcher.onBackPressed() }
            ui.onNodeWithText("New Tab").assertIsDisplayed()
            ui.runOnIdle { assertTrue(model.drawer) }
            pressBack()
            ui.runOnIdle { assertFalse(model.drawer) }
        } finally {
            ui.runOnIdle { dispatcher.dispatchOnBackCancelled(); model.dismiss() }
        }
    }

    @Test fun buttonBackAndAnUnassignedEdgeStillNavigatePageHistory() = withHistory(SidebarEdge.LEFT) { model, tab ->
        val dispatcher = ui.activity.onBackPressedDispatcher
        ui.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(800f, 450f, 0f, BackEventCompat.EDGE_RIGHT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(420f, 450f, .8f, BackEventCompat.EDGE_RIGHT))
            dispatcher.onBackPressed()
        }
        ui.waitUntil(12_000) { tab.page.title == "Middle" && tab.progress == 100 }
        ui.runOnIdle {
            assertFalse(model.drawer)
            // The system can supply this sequence when the user presses the Back button.
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.onBackPressed()
        }
        ui.waitUntil(12_000) { tab.page.title == "Earlier" && tab.progress == 100 }
        ui.runOnIdle { assertFalse(model.drawer) }
        pressBack()
        ui.waitUntil(12_000) { tab.page.title == "Start" }
        ui.runOnIdle { assertFalse(model.drawer) }
    }

    @Test fun aQuickSystemBackCanUseACancelledTouchOnlyOnce() {
        val model = ready()
        val activity = ui.activity
        try {
            ui.runOnIdle {
                val touches = requireNotNull(activity.edgeTouches)
                touches.down(1080f, 560f, 1080, 60f, 60f)
                touches.cancelled(android.os.SystemClock.uptimeMillis())
                activity.onBackPressedDispatcher.onBackPressed()
                assertEquals(true, model.drawerOnRight)
            }
            ui.onNodeWithText("New Tab").assertIsDisplayed()
            pressBack()
            ui.runOnIdle {
                assertFalse(model.drawer)
                assertNull(requireNotNull(activity.edgeTouches).take(android.os.SystemClock.uptimeMillis()))
            }
        } finally { ui.runOnIdle { model.dismiss() } }
    }
}
