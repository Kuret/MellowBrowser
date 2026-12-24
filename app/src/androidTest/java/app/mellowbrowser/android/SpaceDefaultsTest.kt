package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpaceDefaultsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun tabsKeepTheSettingsOfTheirOwnSpaceUntilASiteOverridesThem() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val host = "127.0.0.1"
        TestSite { "<title>Preferences</title>" }.use { site ->
            try {
                val home = ui.runOnIdle { model.open(site.origin + "/home"); model.pool.active!! }
                ui.waitUntil(12_000) { home.page.title == "Preferences" }
                val work = ui.runOnIdle {
                    model.change(model.sidebar.createSpace("Work", null))
                    val id = model.sidebar.current
                    model.configure(model.prefs.withSpace(id, SpacePreferences(protect = false, desktop = true)))
                    model.open(site.origin + "/work")
                    model.pool.active!!
                }
                ui.waitUntil(12_000) { work.page.title == "Preferences" }
                ui.runOnIdle {
                    assertTrue(home.protected)
                    assertFalse(work.protected)
                    assertTrue(work.desktop)
                    assertFalse(home.desktop)
                    model.setSite(host, SiteSettings(protection = true, desktop = false))
                    assertTrue(work.protected)
                    assertFalse(work.desktop)
                    model.setSite(host, SiteSettings())
                    model.panel = Panel.Defaults(model.sidebar.current)
                }
                ui.onNodeWithText("Search engine").performClick()
                ui.onNodeWithText("Google").performScrollTo().performClick()
                ui.runOnIdle {
                    assertEquals(SearchEngine.GOOGLE.engine, model.spacePrefs.defaultEngine)
                    assertEquals(original.preferences.defaultEngine, model.tabSettings(home.id).defaultEngine)
                }
                ui.onNodeWithText("Use browser defaults").performScrollTo().performClick()
                ui.runOnIdle {
                    assertTrue(work.protected)
                    assertFalse(work.desktop)
                    assertEquals(model.prefs, model.spacePrefs)
                }
            } finally {
                ui.runOnIdle {
                    model.dismiss(); model.configure(original.preferences)
                    model.setSite(host, original.sites[host] ?: SiteSettings())
                    model.change(original.sidebar); model.forget()
                }
            }
        }
    }
}
