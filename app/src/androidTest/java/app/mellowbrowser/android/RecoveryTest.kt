package app.mellowbrowser.android

import android.content.pm.ShortcutManager
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecoveryTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun launcherCanSkipSessionsAndResumeWithoutPersistingPreviews() {
        val model = ui.activity.model
        val app = ui.activity.application as MellowBrowser
        val shortcut = app.getSystemService(ShortcutManager::class.java).manifestShortcuts.single { it.id == "recovery" }
        assertEquals(RecoveryActivity::class.java.name, shortcut.intent?.component?.className)
        assertEquals(app.packageName, shortcut.intent?.component?.packageName)
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { """<title>Page</title>""" }.use { site ->
            try {
                ui.runOnIdle { model.open("${site.origin}/saved") }
                ui.waitUntil(12_000) { model.pool.active?.page?.title == "Page" }
                val saved = model.sidebar
                ui.runOnIdle { model.enterRecovery() }
                ui.waitUntil(20_000) { !model.recoveryBusy }
                ui.runOnIdle {
                    assertTrue(model.recovering)
                    assertTrue(app.recoveryRequested)
                    assertTrue(model.sync.suspended)
                    assertFalse(model.recoveryFailed)
                    assertNull(model.pool.active)
                    assertEquals(saved, model.preserved?.sidebar)
                    model.open("${site.origin}/preview")
                }
                ui.waitUntil(12_000) { model.pool.active?.page?.title == "Page" }
                ui.runOnIdle {
                    assertTrue(model.pool.active!!.session.settings.usePrivateMode)
                    assertTrue(model.profile.history.isEmpty())
                    model.closeRecoveryPreview()
                    model.exitRecovery(emptySet(), false, blank = false)
                }
                ui.waitUntil(15_000) { !model.recovering }
                ui.runOnIdle {
                    assertFalse(app.recoveryRequested)
                    assertFalse(model.sync.suspended)
                    assertEquals(saved.active?.id, model.pool.active?.id)
                    assertFalse(model.pool.active!!.session.settings.usePrivateMode)
                    assertTrue(model.sidebar.items.values.none { it.url.endsWith("/preview") })
                }
            } finally {
                ui.runOnIdle {
                    app.recoveryRequested = false
                    model.dismiss()
                    model.change(original)
                    model.forget()
                }
            }
        }
    }
}
