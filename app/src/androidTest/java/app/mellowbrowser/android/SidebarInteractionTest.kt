package app.mellowbrowser.android

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SidebarInteractionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun ready() = ui.activity.model.also { model -> ui.waitUntil(20_000) { model.ready } }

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
}
