package app.mellowbrowser.android

import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import kotlinx.coroutines.runBlocking
import org.mozilla.geckoview.WebResponse
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpaceLocksTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private val secure get() = ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    // Resolve the platform boundary synchronously. A managed image has no enrolled biometric.
    private fun SpaceLocks.complete(ok: Boolean) = finish(checkNotNull(pending), ok)

    private fun configure(model: BrowserModel, id: String, value: Boolean) {
        ui.runOnIdle {
            model.locks.set(id, value)
            model.locks.complete(true)
        }
        ui.waitUntil(10_000) { !model.locks.writing }
        assertEquals(value, id in model.locks.spaces)
    }

    @Test fun backgroundLocksTabsAndPreviewsWithoutFilteringTheStoredTree() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val home = original.sidebar.current
        var secret = ""
        val context = ui.activity.applicationContext
        TestSite { "<title>${it.drop(1)}</title>" }.use { site ->
            try {
                ui.runOnIdle {
                    model.open(site.origin + "/Public")
                    model.change(model.sidebar.createSpace("Finance", null))
                    secret = model.sidebar.current
                    model.open(site.origin + "/Ledger")
                }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Ledger" }
                val id = model.sidebar.active!!.id
                configure(model, secret, true)
                ui.runOnIdle { assertTrue(secure) }
                runBlocking {
                    val restored = SpaceLocks(context, this, {}, { fail(it) })
                    restored.load()
                    assertEquals(setOf(secret), restored.spaces)
                    assertTrue(restored.restricted)
                }
                ui.runOnIdle {
                    model.bookmark(model.pool.active!!.page)
                    model.glances.show(site.origin + "/Preview")
                }
                ui.waitUntil(12_000) { model.pool.preview?.page?.title == "Preview" }
                val download = WebResponse.Builder(site.origin + "/private.pdf")
                    .body(byteArrayOf(1, 2).inputStream()).build()
                ui.runOnIdle {
                    model.download(download)
                    assertTrue(model.documents.begin(DocumentRequest.Download(download)))
                }
                ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
                ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
                ui.onNodeWithText("Unlock").assertExists()
                ui.activityRule.scenario.recreate()
                ui.onNodeWithText("Unlock").assertExists()
                ui.onNodeWithText("Ledger").assertDoesNotExist()
                ui.runOnIdle {
                    assertTrue(secure)
                    assertTrue(model.shielded)
                    assertNull(model.pool.active)
                    assertNull(model.pool.preview)
                    assertSame(download, model.file)
                    model.documents.finish(null)
                    assertNull(model.file)
                    model.pool.display(model.sidebar, listOf(id))
                    assertTrue(model.pool.visibleTabs.isEmpty())
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(site.origin + "/External"))
                    model.receive(intent)
                    val obsolete = model.locks.pending!!
                    model.locks.lock()
                    model.locks.finish(obsolete, true)
                    assertTrue(model.shielded)
                    assertEquals(1, model.sidebar.normal.size)
                }
                ui.onNodeWithText(original.sidebar.space.label).performClick()
                ui.runOnIdle {
                    assertFalse(model.shielded)
                    assertTrue(model.restricted)
                    assertEquals(home, model.sidebar.current)
                    assertFalse(id in model.publicSidebar.items)
                    assertTrue(model.combinedLibrary.suggestions("Ledger").isEmpty())
                    assertTrue(model.combinedLibrary.bookmarks.isEmpty())
                    assertTrue(id in model.profile.sidebar.items)
                    model.panel = Panel.History
                    model.locks.complete(false)
                    assertNull(model.panel)
                    model.select(id)
                    model.locks.complete(false)
                    assertEquals(home, model.sidebar.current)
                    model.select(secret)
                    model.locks.complete(true)
                    assertFalse(model.restricted)
                    assertEquals(id, model.pool.active?.id)
                    model.locks.set(secret, false)
                    model.locks.complete(false)
                    assertTrue(model.locks.enabled)
                }
            } finally {
                if (secret in model.locks.spaces) configure(model, secret, false)
                ui.runOnIdle {
                    model.glances.clear(); model.dismiss(); model.change(original.sidebar); model.forget()
                }
            }
        }
        ui.waitUntil(5_000) { !secure }
    }

    @Test fun aLinkRuleOrPreviewCannotPromoteIntoALockedFolderWithoutApproval() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val home = original.sidebar.current
        val state = original.sidebar.createSpace("Travel", null).addFolder("Tickets")
        val owner = state.current
        val folder = state.pins().first().item.id
        val host = "127.0.0.1"
        TestSite { "<title>Booking</title>" }.use { site ->
            try {
                ui.runOnIdle {
                    model.change(state.switch(home))
                    model.setRule(LinkRule(host, false, Destination.folder(folder)))
                }
                configure(model, owner, true)
                ui.runOnIdle {
                    model.locks.lock()
                    model.incoming(site.origin + "/ticket")
                    assertFalse(model.shielded)
                    model.locks.complete(false)
                    assertEquals(home, model.sidebar.current)
                    assertEquals(0, model.sidebar.items[folder]!!.children.size)
                    model.glances.show(site.origin + "/other")
                    val preview = model.pool.preview!!
                    assertNull(model.glances.promote(preview, owner, folder))
                    model.locks.complete(false)
                    assertSame(preview, model.pool.preview)
                    model.glances.clear()
                    model.incoming(site.origin + "/ticket")
                    model.locks.complete(true)
                    assertEquals(folder, model.sidebar.active?.folder)
                    assertEquals(1, model.sidebar.items[folder]!!.children.size)
                    model.privateTabs()
                    model.locks.lock()
                    model.regularTabs()
                    assertTrue(model.shielded)
                    assertNull(model.pool.active)
                }
            } finally {
                if (model.privateMode) ui.runOnIdle { model.closePrivate() }
                if (owner in model.locks.spaces) configure(model, owner, false)
                ui.runOnIdle {
                    model.glances.clear(); model.dismiss(); model.forgetRule(host)
                    model.change(original.sidebar); model.forget()
                }
            }
        }
    }
}
