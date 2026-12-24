package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabSelectionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun reviewTabsMoveToFolderAndUndoClosingThem() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        TestSite { "<title>${it.drop(1)}</title>" }.use { site ->
            try {
                for (page in listOf("Draft", "Notes")) {
                    ui.runOnIdle { model.open(site.origin + "/$page") }
                    ui.waitUntil(20_000) { model.pool.active?.page?.title == page }
                }
                val ids = ui.runOnIdle {
                    model.panel = Panel.Actions(model.sidebar.active!!.id)
                    model.sidebar.normal.map { it.id }
                }
                ui.onNodeWithText("Select tabs").performScrollTo().performClick()
                ui.onNodeWithText("Draft").performClick()
                ui.onNodeWithText("Move").performClick()
                ui.onNodeWithText(original.sidebar.space.label).performClick()
                ui.onNode(hasSetTextAction()).performTextReplacement("Projects")
                ui.onNodeWithText("Move into new folder").performScrollTo().performClick()
                ui.runOnIdle { assertTrue(model.sidebar.pins().isEmpty()) }
                ui.onNode(hasText("Move 2 tabs") and hasClickAction()).performScrollTo().performClick()
                ui.runOnIdle {
                    assertEquals(ids, model.sidebar.pins().drop(1).map { it.item.id })
                    model.panel = Panel.Bulk()
                }
                ui.onNodeWithText("Select all").performClick()
                ui.onNodeWithText("Close tabs").performClick()
                ui.onNodeWithText("This removes 2 pins.").assertExists()
                ui.runOnIdle { assertEquals(2, model.sidebar.batchCandidates().size) }
                ui.onNode(hasText("Close 2 tabs") and hasClickAction()).performScrollTo().performClick()
                ui.runOnIdle {
                    assertTrue(model.sidebar.batchCandidates().isEmpty())
                    model.undo!!.action()
                    assertEquals(ids, model.sidebar.batchCandidates().map { it.id })
                    assertTrue(model.profile.closed.none { it.tab.id in ids })
                }
            } finally {
                ui.runOnIdle {
                    model.undo = null; model.dismiss(); model.change(original.sidebar); model.forget()
                }
            }
        }
    }
}
