package app.mellowbrowser.android

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FinderActivityTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun copyPasteAndConfirmScannedLinks() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val browser = ui.activity
        val clipboard = ui.runOnUiThread { browser.getSystemService(ClipboardManager::class.java) }
        TestSite { "<title>$it</title>" }.use { site ->
            try {
                ui.runOnIdle {
                    model.open(site.origin + "/copy")
                    clipboard.setPrimaryClip(ClipData.newPlainText("Fixture", site.origin + "/paste"))
                }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "/copy" }
                ui.onNodeWithContentDescription("New Tab").performClick()
                ui.onNode(hasText("Paste and go") or hasContentDescription("Paste and go")).performClick()
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "/paste" }
                ui.onNodeWithContentDescription("Address").performClick()
                ui.onNode(hasText("Copy URL") or hasContentDescription("Copy URL")).performClick()
                ui.runOnIdle { assertEquals(site.origin + "/paste", clipboard.primaryClip!!.getItemAt(0).text.toString()) }
                ui.onNode(hasText("Scan QR") or hasContentDescription("Scan QR")).performClick()
                // The new dialog can be laid out while the Finder keyboard is still closing.
                ui.waitUntil(5_000) { ui.onNodeWithText("Choose an image").isDisplayed() }
                ui.runOnIdle {
                    assertTrue(model.panel is Panel.Scan)
                    model.panel = Panel.Scanned(site.origin + "/scanned")
                }
                ui.waitUntil(5_000) { ui.onNodeWithText(site.origin + "/scanned").isDisplayed() }
                ui.runOnIdle { assertEquals(2, model.sidebar.normal.size) }
                ui.onNodeWithText("Open link").performClick()
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "/scanned" }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun sameUrlInTwoSpacesOpensTheChosenFolder() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>Fixture</title>" }.use { site ->
            val home = original.open(site.origin + "/article")
            val work = home.createSpace("Studio", null, "builtin-2").open(site.origin + "/article").addFolder("Read later")
            val folder = work.pins().first().item.id
            val wanted = work.active!!.id
            try {
                ui.runOnIdle {
                    model.change(work.move(wanted, Shelf.PINNED, folder = folder).collapse(folder).switch(home.current))
                    model.showFinder()
                }
                ui.onNodeWithContentDescription("Search or enter address").performTextInput("article")
                ui.onAllNodesWithContentDescription("Switch to tab").assertCountEquals(2)
                ui.onNodeWithText("Studio › Read later › builtin-2").performClick()
                ui.runOnIdle {
                    assertEquals(wanted, model.sidebar.active!!.id)
                    assertFalse(folder in model.sidebar.collapsed)
                    assertNull(model.finder)
                }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }
}
