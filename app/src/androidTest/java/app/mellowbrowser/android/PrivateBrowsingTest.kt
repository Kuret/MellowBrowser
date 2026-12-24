package app.mellowbrowser.android

import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrivateBrowsingTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private val secure get() = ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test fun switchWindowsRotateAndDiscardEveryPrivateTab() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val vault = Vault(ui.activity, "library")
        val journal = Vault(ui.activity, "navigation")
        val key = "test" + System.nanoTime()
        TestSite { path ->
            """<script>
            const before = document.cookie.split('; ').find(x => x.startsWith('$key='));
            document.title = '$path ' + (before ? before.split('=')[1] : 'empty') + '/' + (localStorage.getItem('$key') || 'empty');
            document.cookie = '$key=$path;path=/;SameSite=Lax';
            localStorage.setItem('$key', '$path');
            </script>"""
        }.use { site ->
            fun awaitTitle(title: String) {
                ui.waitUntil(15_000) { model.pool.active?.let { it.page.title == title && it.progress == 100 } == true }
            }
            try {
                ui.runOnIdle {
                    model.configure(model.prefs.copy(suggestKey = FOLLOW_ENGINE))
                    model.open(site.origin + "/ordinary")
                }
                awaitTitle("/ordinary empty/empty")
                val regular = checkNotNull(model.pool.active)
                ui.waitUntil(15_000) { vault.load()?.contains("ordinary") == true }
                val regularState = model.profile
                ui.onNodeWithContentDescription("Menu").performClick()
                ui.onNodeWithText("New private tab").performScrollTo().performClick()
                ui.onNodeWithContentDescription("Search or enter address").apply {
                    performTextInput(site.origin + "/confidential")
                    performImeAction()
                }
                awaitTitle("/confidential empty/empty")
                val first = checkNotNull(model.pool.active)
                val context = first.session.settings.contextId
                ui.runOnIdle {
                    assertTrue(secure)
                    assertTrue(model.privateMode && model.sync.suspended)
                    assertTrue(first.session.settings.usePrivateMode)
                    assertFalse(first.persist || model.prefs.autofill)
                    assertFalse(model.combinedLibrary.encode().contains("ordinary"))
                    assertNull(model.prefs.suggestKey)
                    model.bookmark(first.page)
                    model.open(site.origin + "/secret")
                }
                awaitTitle("/secret /confidential//confidential")
                val second = checkNotNull(model.pool.active)
                ui.runOnIdle {
                    assertEquals(context, second.session.settings.contextId)
                    assertTrue(model.profile.history.isEmpty() && model.profile.bookmarks.isEmpty())
                    assertTrue(model.profile.icons.isEmpty())
                    model.desktopSite(second, true)
                    assertTrue(second.desktop)
                    model.remove(first.id)
                    assertTrue(model.profile.closed.isEmpty())
                    assertNull(model.undo)
                }
                ui.activityRule.scenario.recreate()
                ui.waitUntil(10_000) { model.pool.active === second && model.privateCount == 1 }
                ui.runOnIdle { assertTrue(secure) }
                ui.onNodeWithText("Regular tabs").performClick()
                ui.runOnIdle {
                    assertFalse(secure || model.privateMode || model.sync.suspended)
                    assertTrue(model.hasPrivate)
                    // Low-memory devices may reload the parked document, changing its dynamic title.
                    assertEquals(regularState.preferences, model.prefs)
                    assertEquals(regularState.sites, model.profile.sites)
                    assertEquals(regularState.sidebar.items.keys, model.sidebar.items.keys)
                    assertFalse(model.profile.encode().contains("/confidential"))
                    assertEquals(regular.id, model.pool.active?.id)
                    assertFalse(model.pool.active!!.desktop)
                    assertFalse(model.diagnosticText().contains("secret"))
                    model.open(site.origin + "/public")
                }
                awaitTitle("/public /ordinary//ordinary")
                ui.onNodeWithContentDescription("Menu").performClick()
                ui.onNodeWithText("Private tabs").performScrollTo().performClick()
                ui.waitUntil(10_000) { model.pool.active?.id == second.id }
                ui.onNodeWithContentDescription("Close all private tabs").performClick()
                ui.runOnIdle {
                    assertFalse(first.session.isOpen || second.session.isOpen || model.hasPrivate)
                    assertFalse(secure)
                    assertTrue(model.pool.active!!.page.url.endsWith("/public"))
                    model.privateTabs(url = site.origin + "/again")
                }
                awaitTitle("/again empty/empty")
                ui.runOnIdle {
                    val tab = checkNotNull(model.pool.active)
                    assertNotEquals(context, tab.session.settings.contextId)
                    assertFalse(tab.desktop)
                    model.remove(tab.id)
                    assertFalse(model.privateMode || model.hasPrivate)
                }
                ui.waitUntil(10_000) { vault.load()?.contains("/public") == true }
                for (value in listOf(vault.load(), journal.load(), model.profile.encode())) {
                    assertFalse(value.orEmpty().contains("/secret"))
                    assertFalse(value.orEmpty().contains("/confidential"))
                }
            } finally {
                ui.runOnIdle {
                    model.closePrivate()
                    model.change(original.sidebar)
                    model.configure(original.preferences)
                    model.forget()
                }
            }
        }
    }

    @Test fun recoveryDiscardsPrivateWindowsAndRestoresTheRegularOne() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        ui.runOnIdle {
            model.privateTabs()
            model.change(model.sidebar.createSpace("Never persist", null, null))
            model.enterRecovery()
        }
        try {
            ui.waitUntil(25_000) { model.preserved != null && !model.recoveryBusy }
            assertEquals(original, model.preserved)
            assertFalse(model.privateMode || model.hasPrivate)
        } finally {
            ui.runOnIdle { model.exitRecovery(emptySet(), resetAppearance = false, blank = false) }
            ui.waitUntil(25_000) { !model.recovering }
            assertEquals(original, model.profile)
        }
    }
}
