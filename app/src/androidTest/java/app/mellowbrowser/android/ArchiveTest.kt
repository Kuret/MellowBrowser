package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArchiveTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun archivedPagesReturnToTheirSpaceWithoutUsingTheRecentlyClosedList() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        TestSite { "<title>Field notes</title><article>Article</article>" }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/post"); model.pool.active!! }
                ui.waitUntil(15_000) { tab.progress == 100 && tab.page.title == "Field notes" }
                ui.runOnIdle { model.panel = Panel.Actions(tab.id) }
                ui.onNodeWithText("Archive tab").performScrollTo().performClick()
                ui.waitUntil(5000) { model.profile.archived.isNotEmpty() }
                assertEquals(original.closed, model.profile.closed)
                assertFalse(tab.id in model.sidebar.items)
                ui.runOnIdle { model.panel = Panel.Archive }
                ui.onNodeWithText("Field notes").performClick()
                // The sidebar immediately has the restored title. An unfinished page cannot be marked idle.
                ui.waitUntil(15_000) {
                    ui.runOnUiThread {
                        model.pool.active?.let { it.id == tab.id && it.progress == 100 && it.firstPaintMs >= 0 } == true
                    }
                }
                assertTrue(model.profile.archived.isEmpty())
                ui.runOnIdle { model.panel = Panel.Archive }
                ui.onNodeWithText("Auto-archive").performClick()
                ui.onNodeWithText("After 7 days").performClick()
                assertEquals(7, model.prefs.archiveDays)
                ui.runOnIdle { model.dismiss(); model.open(site.origin + "/second") }
                ui.waitUntil(5000) { tab.id in model.profile.idleTabs }
                ui.runOnIdle { model.select(tab.id) }
                ui.waitUntil(5000) { tab.id !in model.profile.idleTabs }
            } finally {
                ui.runOnIdle {
                    model.profile.archived.forEach { model.restoreArchived(it) }
                    model.dismiss(); model.configure(original.preferences); model.change(original.sidebar); model.forget()
                }
            }
        }
    }

    @Test fun playbackPreventsManualArchiving() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>Clip</title>" }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/movie"); model.pool.active!! }
                ui.waitUntil(15_000) { tab.progress == 100 && tab.page.title == "Clip" }
                ui.runOnIdle {
                    tab.playing = true
                    model.archiveTab(tab.id)
                    assertTrue(tab.id in model.sidebar.items)
                    assertFalse(model.profile.archived.any { it.entry.tab.id == tab.id })
                    tab.playing = false
                }
            } finally { ui.runOnIdle { model.dismiss(); model.change(original); model.forget() } }
        }
    }
}
