package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun readerUsesTheExistingDocumentAndKeepsTheOriginalTab() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val prefs = model.prefs
        val article = (1..28).joinToString("") {
            "<p>Alpine trail $it. The path follows the river around the bend and into a pine forest. " +
                "Behind the trees, a narrow footbridge leads back toward the village.</p>"
        }
        TestSite { "<title>Trail journal</title><article><h1>Trail journal</h1>$article</article>" }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/hike"); model.pool.active!! }
                ui.waitUntil(15_000) { tab.progress == 100 && tab.page.title == "Trail journal" }
                val state = model.sidebar
                ui.onNodeWithContentDescription("Menu").performClick()
                ui.onNodeWithText("Reader mode").performScrollTo().performClick()
                ui.waitUntil(15_000) { ui.onAllNodesWithText("Alpine trail 1.", substring = true).fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithContentDescription("Larger text").performClick()
                ui.runOnIdle { assertEquals(prefs.readerSize + 1, model.prefs.readerSize) }
                ui.onNodeWithText("Alpine trail 1.", substring = true).performTouchInput { swipeUp() }
                ui.onNodeWithContentDescription("Close Reader").performClick()
                ui.runOnIdle {
                    assertSame(tab, model.pool.active)
                    assertEquals(state.items.keys, model.sidebar.items.keys)
                    assertFalse(tab.back)
                    model.panel = Panel.Reader(tab)
                }
                ui.onNodeWithContentDescription("Close Reader").assertIsDisplayed()
                ui.runOnIdle { tab.session.loadUri(site.origin + "/next") }
                ui.waitUntil(10_000) { model.panel == null }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.configure(prefs); model.forget() }
            }
        }
    }
}
