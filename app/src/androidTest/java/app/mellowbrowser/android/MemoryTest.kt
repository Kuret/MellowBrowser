package app.mellowbrowser.android

import android.view.KeyEvent
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.pressKey
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.Matchers.allOf
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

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
