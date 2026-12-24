package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.SiteSettings
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SiteTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun locationRequiresExplicitApprovalAndDenialCanBeReset() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { """<title>Request</title><script>
            window.onload = () => navigator.geolocation.getCurrentPosition(
                () => document.title = "unexpected", () => document.title = "declined");
            </script>""" }.use { site ->
            try {
                ui.runOnIdle { model.open("${site.origin}/location") }
                ui.waitUntil(15_000) { model.pool.permissions.request != null }
                ui.onNodeWithText(site.origin).assertIsDisplayed()
                ui.onNodeWithText("Don’t allow").performClick()
                ui.waitUntil(10_000) { model.pool.active?.page?.title == "declined" }
                ui.onNodeWithContentDescription("Site settings").performClick()
                ui.waitUntil(5000) { Access.LOCATION in model.pool.permissions.blocked(model.pool.active!!) }
                ui.onNodeWithContentDescription("Reset Location").performScrollTo().performClick()
                ui.onNodeWithContentDescription("Dismiss").performClick()
                ui.runOnIdle { model.pool.active!!.session.reload() }
                ui.waitUntil(10_000) { model.pool.permissions.request != null }
                val request = model.pool.permissions.request!!
                ui.runOnIdle {
                    model.open("${site.origin}/another")
                    assertNotSame(request, model.pool.permissions.request)
                    var launched = false
                    model.pool.permissions.answer(request, true) { launched = true }
                    assertFalse(launched)
                }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun aDelayedAndroidResultCannotGrantAccessToANewDocumentAtTheSameOrigin() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val permissions = model.pool.permissions
        TestSite { """<title>Request</title><script>
            window.onload = () => navigator.geolocation.getCurrentPosition(
                () => document.title = "unexpected", () => document.title = "declined");
            </script>""" }.use { site ->
            try {
                ui.runOnIdle { model.open(site.origin + "/one") }
                ui.waitUntil(15_000) { permissions.request != null }
                val tab = model.pool.active!!
                val first = permissions.request!!
                ui.runOnIdle {
                    assertFalse(Access.LOCATION.available(ui.activity))
                    permissions.answer(first, true) { /* defer Android's reply until after navigation */ }
                    assertSame(first, permissions.waitingForAndroid)
                    tab.session.loadUri(site.origin + "/two")
                }
                ui.waitUntil(10_000) { tab.document !== first.document && tab.page.title == "declined" && tab.progress == 100 }
                ui.runOnIdle {
                    assertNull(permissions.waitingForAndroid)
                    assertNull(permissions.request)
                    permissions.androidResult(mapOf(android.Manifest.permission.ACCESS_COARSE_LOCATION to true))
                    assertTrue(tab.grants.isEmpty())
                    tab.session.reload()
                }
                ui.waitUntil(10_000) { permissions.request != null }
                ui.runOnIdle {
                    assertNotSame(first.document, permissions.request!!.document)
                    permissions.answer(permissions.request!!, true) { throw IllegalStateException("No permission UI") }
                    assertNull(permissions.waitingForAndroid)
                    assertTrue(tab.grants.isEmpty())
                }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); permissions.androidResult(emptyMap()); model.forget() }
            }
        }
    }

    @Test fun siteChoicesOverrideTheDefaultAndCanBeForgottenWithoutClearingCookies() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { """<script>
            document.title = document.cookie.includes("saved=yes") ? "Remembered" : "First visit";
            document.cookie="saved=yes; SameSite=Lax";
            </script>""" }.use { site ->
            val host = "127.0.0.1"
            val old = model.profile.sites[host] ?: SiteSettings()
            try {
                ui.runOnIdle { model.open("${site.origin}/") }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "First visit" }
                ui.onNodeWithContentDescription("Site settings").performClick()
                ui.onNodeWithText("Block ads and trackers").performScrollTo().performClick()
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Remembered" }
                ui.onNodeWithText("Desktop site").performScrollTo().performClick()
                ui.runOnIdle {
                    assertTrue(model.pool.active!!.desktop)
                    assertFalse(model.pool.active!!.session.settings.useTrackingProtection)
                    assertEquals(false, model.pool.protection.overrides[host])
                    assertEquals(SiteSettings(protection = false, desktop = true), model.profile.sites[host])
                }
                ui.onNodeWithText("Forget site settings").performScrollTo().performClick()
                ui.runOnIdle {
                    assertFalse(model.pool.active!!.desktop)
                    assertTrue(model.pool.active!!.session.settings.useTrackingProtection)
                    assertNull(model.profile.sites[host])
                }
                ui.waitUntil(10_000) { model.pool.active?.page?.title == "Remembered" }
            } finally {
                ui.runOnIdle {
                    model.dismiss()
                    model.change(original)
                    model.setSite(host, old)
                    model.forget()
                }
            }
        }
    }
}
