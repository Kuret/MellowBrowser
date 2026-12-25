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
class SpaceSwipeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun ready() = ui.activity.model.also { model -> ui.waitUntil(20_000) { model.ready } }

    @Test fun listFollowsTheFingerWithoutSelectingAPageDuringAPeek() {
        val model = ready()
        val before = model.sidebar
        val work = before.addFolder("Weekend").createSpace("Work", null).addFolder("Meetings")
        val home = work.switch(before.current)
        try {
            ui.runOnIdle { model.change(home); model.drawer = true }
            val row = ui.onNodeWithText("Weekend")
            val start = row.fetchSemanticsNode().boundsInRoot
            val displacement = start.width * .32f
            ui.onRoot().performTouchInput {
                down(start.center)
                moveBy(Offset(-displacement, 0f), 120)
            }
            ui.runOnIdle { assertEquals(home.current, model.sidebar.current) }
            val dragged = row.fetchSemanticsNode().positionInRoot
            assertEquals(start.left - displacement, dragged.x, start.width * .08f)
            ui.onRoot().performTouchInput { cancel() }
            ui.waitForIdle()
            assertEquals(start.left, row.fetchSemanticsNode().boundsInRoot.left, 2f)
            ui.runOnIdle { assertEquals(home.current, model.sidebar.current) }
            // The outside edge of this row is in the Back zone. Swipe from inside the list.
            row.performTouchInput { swipeLeft(startX = centerX) }
            ui.onNodeWithText("Meetings").assertIsDisplayed()
            ui.runOnIdle { assertEquals(work.current, model.sidebar.current) }
        } finally {
            ui.runOnIdle { model.dismiss(); model.change(before) }
        }
    }

    @Test fun peekingAtTheNeighborKeepsTheOriginalGeckoSession() {
        val model = ready()
        val before = model.profile
        TestSite { "<title>${it.drop(1)}</title>" }.use { site ->
            try {
                ui.runOnIdle { model.open(site.origin + "/Today") }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Today" }
                val original = model.pool.active
                ui.runOnIdle {
                    model.change(model.sidebar.createSpace("Plans", null))
                    model.open(site.origin + "/Tomorrow")
                }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Tomorrow" }
                val second = model.pool.active
                ui.runOnIdle {
                    model.select(before.sidebar.current)
                    model.drawer = true
                }
                val row = ui.onNodeWithText("Today")
                val start = row.fetchSemanticsNode().boundsInRoot
                ui.onRoot().performTouchInput {
                    down(start.center)
                    moveBy(Offset(-start.width * .38f, 0f), 150)
                }
                ui.runOnIdle {
                    assertSame(original, model.pool.active)
                    assertEquals(before.sidebar.current, model.sidebar.current)
                }
                ui.onRoot().performTouchInput { up() }
                ui.waitForIdle()
                ui.runOnIdle { assertSame(second, model.pool.active) }
                ui.onNodeWithText("Tomorrow").assertIsSelected()
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(before.sidebar); model.forget() }
            }
        }
    }

    @Test fun reverseDirectionAndDisabledSwipesAreRespected() {
        val model = ready()
        val before = model.profile
        val work = before.sidebar.addFolder("Weekend").createSpace("Work", null).addFolder("Meetings")
        val home = work.switch(before.sidebar.current)
        try {
            ui.runOnIdle {
                model.configure(before.preferences.copy(controls = Controls(reverse = true), reduceMotion = true))
                model.change(home)
                model.drawer = true
            }
            ui.onNodeWithText("Weekend").performTouchInput { swipeLeft(startX = centerX) }
            ui.runOnIdle { assertEquals(home.current, model.sidebar.current) }
            ui.onNodeWithText("Weekend").performTouchInput { swipeRight(startX = centerX) }
            ui.runOnIdle {
                assertEquals(work.current, model.sidebar.current)
                model.configure(before.preferences.copy(controls = Controls(sidebar = SwipeAction.OFF)))
            }
            ui.onNodeWithText("Meetings").performTouchInput { swipeRight(startX = centerX) }
            ui.runOnIdle { assertEquals(work.current, model.sidebar.current) }
        } finally {
            ui.runOnIdle { model.dismiss(); model.change(before.sidebar); model.configure(before.preferences) }
        }
    }
}
