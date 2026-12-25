package app.mellowbrowser.android

import android.view.KeyEvent
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.pressKey
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CopyOnWriteArrayList
import org.hamcrest.Matchers.allOf
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun countedPages(requests: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()) =
        TestSite(inspect = { path, _ -> requests.add(path) }) { path ->
            "<title>$path ${requests.count { it == path }}</title>"
        }

    @Test fun killedSourceTabWaitsForReturnFromPrivateGlance() {
        val model = ui.activity.model
        val journal = (ui.activity.application as MellowBrowser).journal
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val requests = CopyOnWriteArrayList<String>()
        countedPages(requests).use { site ->
            try {
                val source = ui.runOnIdle { model.open(site.origin + "/start"); model.pool.active!! }
                ui.waitUntil(15_000) { source.page.title == "/start 1" && source.progress == 100 }
                ui.runOnIdle { source.session.loadUri(site.origin + "/account") }
                ui.waitUntil(15_000) { source.page.title == "/account 1" && journal.restore(source)?.size == 2 }
                val preview = ui.runOnIdle {
                    model.glances.show(site.origin + "/preview")
                    model.glances.current!!
                }
                ui.waitUntil(15_000) { preview.page.title == "/preview 1" }
                ui.runOnIdle {
                    assertFalse(source.onScreen)
                    // Gecko closes the session before notifying us that Android reclaimed it.
                    source.session.close()
                    source.session.contentDelegate!!.onKill(source.session)
                    model.glances.openPrivate(preview)
                    assertTrue(model.privateMode)
                    assertFalse(source.session.isOpen)
                }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "/preview 2" }
                ui.runOnIdle {
                    assertEquals(1, requests.count { it == "/account" })
                    model.regularTabs()
                    val restored = model.pool.active!!
                    assertEquals(source.id, restored.id)
                    assertTrue(restored.session.isOpen)
                    assertFalse(restored.failed || restored.crashed)
                }
                ui.waitUntil(15_000) {
                    model.pool.active?.let { it.page.title == "/account 2" && it.back && it.progress == 100 } == true
                }
                ui.runOnIdle { model.pool.active!!.session.goBack() }
                ui.waitUntil(15_000) { model.pool.active?.page?.url == site.origin + "/start" }
                assertFalse(model.profile.encode().contains("/preview"))
            } finally {
                ui.runOnIdle { model.closePrivate(); model.glances.clear(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun onlyReclaimedTabsResumeWhenThePreviewQueueEmpties() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        countedPages().use { site ->
            try {
                val source = ui.runOnIdle { model.open(site.origin + "/source"); model.pool.active!! }
                ui.waitUntil(15_000) { source.page.title == "/source 1" && source.progress == 100 }
                ui.runOnIdle {
                    model.glances.show(site.origin + "/one")
                    model.glances.show(site.origin + "/two")
                    source.session.close()
                    source.session.contentDelegate!!.onKill(source.session)
                    model.glances.close(model.glances.current!!)
                    assertFalse(source.session.isOpen)
                }
                ui.waitUntil(15_000) { model.glances.current?.page?.title == "/two 1" }
                ui.runOnIdle { model.glances.close(model.glances.current!!) }
                ui.waitUntil(15_000) { source.page.title == "/source 2" && source.progress == 100 }
                ui.runOnIdle {
                    model.glances.show(site.origin + "/three")
                    source.session.close()
                    source.session.contentDelegate!!.onCrash(source.session)
                    model.glances.close(model.glances.current!!)
                    assertTrue(source.crashed && source.failed)
                    assertFalse(source.session.isOpen)
                    model.pool.retry(source)
                }
                ui.waitUntil(15_000) { source.page.title == "/source 3" && !source.failed }
            } finally {
                ui.runOnIdle { model.glances.clear(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun anEditedFormSurvivesPressureEvenWhenSeveralCleanPagesCanBeFreed() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val pool = model.pool
        TestSite { path -> if (path != "/draft") "<title>$path</title>" else """
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Draft</title>
            <form><textarea id="draft" name="draft" style="position:fixed;inset:0;width:95%;height:95%"
                oninput="document.title = 'Edited ' + this.value"></textarea></form>
        """ }.use { site ->
            try {
                val draft = ui.runOnIdle {
                    model.configure(model.prefs.copy(archiveDays = 0))
                    model.open(site.origin + "/draft")
                    pool.active!!
                }
                ui.waitUntil(15_000) { draft.page.title == "Draft" && draft.progress == 100 }
                tapWebPage()
                onView(allOf(isAssignableFrom(PageView::class.java), isDisplayed())).perform(pressKey(KeyEvent.KEYCODE_Q))
                ui.waitUntil(10_000) { draft.page.title.equals("Edited q", ignoreCase = true) }
                val checks = pool.formChecks
                val tabs = ui.runOnIdle {
                    val clean = (1..5).map { n -> model.open(site.origin + "/other-$n"); pool.active!! }
                    pool.memoryPressure(hidden = false)
                    listOf(draft) + clean
                }
                fun report() = ui.runOnUiThread {
                    "Tabs=${pool.liveCount}, limit=${pool.limit}, probes=${pool.formChecks - checks}. " +
                        tabs.mapIndexed { i, t ->
                            "$i(open=${t.session.isOpen}, active=${t === pool.active}, keep=${t.keepForm}, " +
                                "loading=${t.progress}, checking=${t.eviction?.isActive})"
                        }
                }
                try {
                    ui.waitUntil(15_000) { ui.runOnUiThread { draft.keepForm && pool.liveCount == 2 } }
                } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
                    throw AssertionError(report(), e)
                }
                ui.runOnIdle {
                    assertTrue(draft.session.isOpen)
                    val inspected = pool.formChecks - checks
                    val kept = pool.liveCount
                    repeat(10) { pool.memoryPressure(hidden = false) }
                    assertEquals(inspected, pool.formChecks - checks)
                    android.util.Log.i("MellowMetrics", "pressureTabsBefore=6 pressureTabsAfter=$kept formChecks=$inspected")
                    val current = pool.active!!
                    model.select(draft.id)
                    assertSame(draft, pool.active)
                    assertEquals("Edited q", draft.page.title)
                    model.select(current.id)
                    pool.memoryPressure(hidden = false)
                }
                ui.waitUntil(10_000) { ui.runOnUiThread { draft.keepForm } }
                // A background navigation invalidates the old form check. Once a clean page
                // replaces the draft, it can be unloaded without a second pressure signal.
                ui.runOnIdle { draft.session.loadUri(site.origin + "/finished") }
                ui.waitUntil(10_000) { ui.runOnUiThread { !draft.session.isOpen && pool.liveCount == 1 } }
            } finally {
                ui.runOnIdle {
                    model.dismiss(); model.change(original.sidebar)
                    model.configure(original.preferences); model.forget()
                }
            }
        }
    }

    @Test fun focusAndBackgroundChangesWithinBudgetDoNotProbeEveryPage() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        TestSite { "<title>Idle</title>" }.use { site ->
            try {
                ui.runOnIdle {
                    model.configure(model.prefs.copy(archiveDays = 0))
                    model.open(site.origin + "/quiet")
                }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Idle" }
                ui.runOnIdle {
                    val checks = model.pool.formChecks
                    repeat(8) { model.pool.foreground(false); model.pool.foreground(true) }
                    val extra = model.pool.formChecks - checks
                    assertEquals(0, extra)
                    android.util.Log.i("MellowMetrics", "focusCycles=8 idleFormChecks=$extra")
                }
            } finally {
                ui.runOnIdle { model.change(original.sidebar); model.configure(original.preferences); model.forget() }
            }
        }
    }
}
