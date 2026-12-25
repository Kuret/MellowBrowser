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
class SidebarDragTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun prepare(model: BrowserModel, initial: Sidebar) {
        ui.waitUntil(20_000) { model.ready }
        ui.runOnIdle {
            model.change(initial)
            model.drawer = true
        }
        ui.onNodeWithContentDescription("New space").assertIsDisplayed()
    }

    private fun drag(from: SemanticsNodeInteraction, to: SemanticsNodeInteraction, cancel: Boolean = false) {
        val start = from.fetchSemanticsNode().boundsInRoot.center
        val end = to.fetchSemanticsNode().boundsInRoot.center
        ui.onRoot().performTouchInput {
            down(start)
            advanceEventTime(750)
            moveTo((start + end) / 2f)
            moveTo(end)
            if (cancel) cancel() else up()
        }
        ui.waitForIdle()
    }

    @Test fun dragAPinOntoAnEmptyRegularListThenUndo() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val page = original.open("https://example.org/", container = "one")
        val id = page.active!!.id
        val pin = page.rename(id, "Story").move(id, Shelf.PINNED)
            .navigate(id, "https://example.org/2", "Chapter").copy(selected = emptyMap())
        try {
            prepare(model, pin)
            drag(ui.onNodeWithText("Story"), ui.onNodeWithText("New Tab"))
            ui.runOnIdle {
                assertEquals(listOf(id), model.sidebar.normal.map { it.id })
                val tab = model.sidebar.normal.single()
                assertEquals("one", tab.container)
                assertEquals("https://example.org/2", tab.url)
                assertFalse(id in model.sidebar.visitedPins)
            }
            ui.onNodeWithText("Undo").performClick()
            ui.runOnIdle { assertEquals(pin, model.sidebar) }
        } finally {
            ui.runOnIdle { model.dismiss(); model.undo = null; model.change(original) }
        }
    }

    @Test fun dragBothWaysUsingTheHeaderAndOpenSpaceBelowTheRows() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val first = original.open("https://one.invalid/")
        val id = first.active!!.id
        val second = first.rename(id, "An article").open("https://two.invalid/")
        val tabs = second.rename(second.active!!.id, "Other").copy(selected = emptyMap())
        try {
            prepare(model, tabs)
            val article = ui.onNodeWithText("An article")
            drag(article, ui.onNodeWithText("Home"))
            ui.runOnIdle { assertTrue(model.sidebar.items.getValue(id).pinned) }
            val start = article.fetchSemanticsNode().boundsInRoot.center
            val other = ui.onNodeWithText("Other").fetchSemanticsNode().boundsInRoot
            ui.onRoot().performTouchInput {
                down(start)
                advanceEventTime(750)
                moveTo(other.center)
                moveTo(other.center + Offset(0f, other.height * 2f))
                up()
            }
            ui.runOnIdle {
                assertEquals(listOf("Other", "An article"), model.sidebar.normal.map { it.label })
                assertTrue(model.sidebar.pins().isEmpty())
            }
            drag(article, ui.onNodeWithText("Home"))
            drag(article, ui.onNodeWithText("Other"))
            ui.runOnIdle { assertTrue(model.sidebar.items.getValue(id).regular) }
        } finally {
            ui.runOnIdle { model.dismiss(); model.undo = null; model.change(original) }
        }
    }

    @Test fun cancelDropUndoAndUseTheActionMenu() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val start = original.open("https://one.invalid/").addFolder("Reading")
        val id = start.active!!.id
        val before = start.rename(id, "An article").copy(selected = emptyMap())
        try {
            prepare(model, before)
            val label = ui.onNodeWithText("An article")
            val folder = ui.onNodeWithText("Reading")
            drag(label, folder, cancel = true)
            ui.runOnIdle { assertEquals(before, model.sidebar); assertNull(model.undo) }
            drag(label, folder)
            ui.runOnIdle {
                assertTrue(model.sidebar.items.getValue(id).pinned)
                assertEquals(before.pins().first().item.id, model.sidebar.items.getValue(id).folder)
            }
            ui.onNodeWithText("Undo").performClick()
            ui.runOnIdle { assertEquals(before, model.sidebar) }
            label.performTouchInput { longClick() }
            ui.onNodeWithText("Pin to space").assertIsDisplayed()
        } finally {
            ui.runOnIdle { model.dismiss(); model.undo = null; model.change(original) }
        }
    }

    @Test fun swipeSpacesThenDragATabOntoASpace() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val home = original.open("https://one.invalid/", container = "one")
        val id = home.active!!.id
        val travel = home.rename(id, "A story").createSpace("Travel", "🚋", "two")
        val before = travel.switch(original.current).copy(selected = emptyMap())
        try {
            prepare(model, before)
            ui.onNodeWithText("A story").performTouchInput {
                swipe(Offset(width * .86f, centerY), Offset(width * .12f, centerY))
            }
            ui.onNodeWithContentDescription("Travel").assertIsSelected()
            ui.onNodeWithContentDescription("Travel").performTouchInput {
                swipe(center, Offset(centerX + width * 2f, centerY))
            }
            ui.onNodeWithContentDescription("Home").assertIsSelected()
            drag(ui.onNodeWithText("A story"), ui.onNodeWithContentDescription("Travel"))
            ui.runOnIdle {
                assertEquals(travel.current, model.sidebar.items.getValue(id).space)
                assertEquals("one", model.sidebar.items.getValue(id).container)
                assertTrue(model.drawer)
            }
        } finally {
            ui.runOnIdle { model.dismiss(); model.undo = null; model.change(original) }
        }
    }

    @Test fun resetAPinFromItsRow() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val opened = original.open("https://home.invalid/")
        val id = opened.active!!.id
        val pinned = opened.move(id, Shelf.PINNED)
        try {
            prepare(model, pinned.navigate(id, "https://away.invalid/", "Away").copy(selected = emptyMap()))
            ui.onNodeWithContentDescription("Return to pinned page").performClick()
            ui.runOnIdle {
                assertEquals(pinned.space.children, model.sidebar.space.children)
                assertEquals(pinned.active!!.url, model.pool.active!!.page.url)
                assertFalse(model.drawer)
            }
        } finally {
            ui.runOnIdle { model.dismiss(); model.change(original) }
        }
    }
}
