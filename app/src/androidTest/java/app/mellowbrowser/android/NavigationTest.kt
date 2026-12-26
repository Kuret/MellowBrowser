package app.mellowbrowser.android

import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun holdBackNavigatesDirectlyToTheChosenEntry() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>${it.drop(1)}</title>" }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/Oldest"); model.pool.active!! }
                for (title in listOf("Oldest", "Middle", "Latest")) {
                    if (title != "Oldest") ui.runOnIdle { tab.session.loadUri(site.origin + "/" + title) }
                    ui.waitUntil(15_000) { tab.page.title == title && tab.progress == 100 }
                }
                ui.waitUntil(5_000) { tab.previous.size == 2 }
                ui.onNodeWithContentDescription("Back").performTouchInput { longClick() }
                ui.onNodeWithText("Tab history").assertIsDisplayed()
                ui.onNodeWithText("Oldest").performClick()
                ui.waitUntil(10_000) { tab.page.title == "Oldest" && !tab.back && tab.forward }
                ui.runOnIdle {
                    assertSame(tab, model.pool.active)
                    assertNull(model.panel)
                }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun unloadedPageRestoresHistoryFromAnEncryptedSession() {
        val model = ui.activity.model
        val app = ui.activity.application as MellowBrowser
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>$it</title><body style='height:9000px'>alpha beta</body>" }.use { site ->
            try {
                ui.runOnIdle { model.open("${site.origin}/first") }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "/first" }
                val first = model.pool.active!!
                ui.runOnIdle { first.session.loadUri("${site.origin}/second") }
                ui.waitUntil(15_000) {
                    first.page.title == "/second" && first.back && first.progress == 100 &&
                        app.journal.restore(first)?.size == 2
                }
                ui.runOnIdle {
                    model.open("${site.origin}/other")
                    model.pool.trim()
                }
                ui.waitUntil(5000) { ui.runOnUiThread { !first.session.isOpen } }
                val disk = SessionJournal(app)
                runBlocking {
                    delay(800)
                    disk.load()
                    assertEquals(2, disk.restore(first)?.size)
                    disk.finish()
                }
                ui.runOnIdle { model.select(first.id) }
                ui.waitUntil(15_000) { model.pool.active?.back == true && model.pool.active?.progress == 100 }
                ui.waitUntil(10_000) { model.metrics.firstPaint >= 0 && model.metrics.switch >= 0 }
                ui.runOnIdle {
                    assertNotSame(first.session, model.pool.active!!.session)
                    model.pool.active!!.session.goBack()
                }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "/first" && model.pool.active?.forward == true }
                ui.runOnIdle { model.pool.active!!.session.goForward() }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "/second" }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun pressureKeepsVisibleTabsAndPlaybackAlive() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>Fixture</title>" }.use { site ->
            try {
                val playing = ui.runOnIdle { model.open("${site.origin}/1"); model.pool.active!! }
                // Gecko resets the playback flag when the first navigation starts.
                ui.waitUntil(15_000) { playing.page.title == "Fixture" && playing.progress == 100 }
                val other = ui.runOnIdle {
                    playing.playing = true
                    model.open("${site.origin}/2")
                    model.pool.active!!
                }
                ui.waitUntil(15_000) { other.page.title == "Fixture" && other.progress == 100 }
                ui.runOnIdle {
                    model.open("${site.origin}/3")
                    model.pool.memoryPressure(hidden = false)
                }
                ui.waitUntil(8000) { ui.runOnUiThread { !other.session.isOpen } }
                ui.runOnIdle {
                    assertTrue(playing.playing && playing.session.isOpen)
                    assertTrue(model.pool.active!!.session.isOpen)
                    playing.playing = false
                    model.pool.trim()
                }
                ui.waitUntil(8000) { ui.runOnUiThread { !playing.session.isOpen } }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun pageSearchCountsAndCyclesInGecko() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>Fixture</title><p>Alpine</p><p>River</p><p>Alpine</p>" }.use { site ->
            try {
                ui.runOnIdle { model.open("${site.origin}/find") }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Fixture" && model.pool.active?.progress == 100 }
                ui.runOnIdle { model.findInPage() }
                ui.onNodeWithContentDescription("Find in page").performTextInput("alpine")
                ui.waitUntil(10_000) { model.pageSearch?.count == "1 / 2" }
                ui.onNodeWithContentDescription("Next match").performClick()
                ui.waitUntil(5_000) { model.pageSearch?.count == "2 / 2" }
                ui.onNodeWithContentDescription("Previous match").performClick()
                ui.waitUntil(5_000) { model.pageSearch?.count == "1 / 2" }
                ui.onNodeWithContentDescription("Close find in page").performClick()
                ui.runOnIdle {
                    assertNull(model.pageSearch)
                    assertEquals(0, model.pool.active!!.session.finder.displayFlags)
                }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun undoAndShortcutReopenOnlyTheRequestedTab() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>Read later</title>" }.use { site ->
            try {
                ui.runOnIdle { model.open("${site.origin}/reading") }
                val id = model.sidebar.active!!.id
                ui.runOnIdle { model.remove(id) }
                ui.onNodeWithText("Undo").performClick()
                ui.runOnIdle {
                    assertEquals(id, model.sidebar.active?.id)
                    model.remove(id)
                    val key = KeyEvent(1, 1, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_T, 0,
                        KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
                    assertTrue(ui.activity.onKeyShortcut(KeyEvent.KEYCODE_T, key))
                    assertEquals(id, model.sidebar.active?.id)
                    assertFalse(model.profile.closed.any { it.tab.id == id })
                    model.remove(id)
                    model.forget()
                    assertTrue(model.profile.closed.isEmpty())
                    assertNull(model.undo)
                }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }
}
