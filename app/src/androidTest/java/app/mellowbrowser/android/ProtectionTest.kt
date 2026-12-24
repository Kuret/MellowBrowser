package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtectionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun onlyRejectExplicitChoicesOnSupportedPagesWithConsent() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready && model.pool.protection.applied != null }
        val original = model.profile
        val host = "127.0.0.1"
        val siteSettings = original.sites[host] ?: app.mellowbrowser.core.SiteSettings()
        TestSite { path ->
            val cookieBot = path == "/later"
            val root = if (cookieBot) "CybotCookiebotDialog" else "onetrust-banner-sdk"
            val button = if (cookieBot) "CybotCookiebotDialogBodyButtonDecline" else "onetrust-reject-all-handler"
            val accept = if (cookieBot) "CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll" else "onetrust-accept-btn-handler"
            val text = when (path) {
                "/ambiguous" -> "Continue"
                "/later" -> "Alles weigeren"
                else -> "Reject all"
            }
            val extra = when (path) {
                "/form" -> "<input type=password>"
                "/paywall" -> "<input autocomplete=cc-number>"
                else -> ""
            }
            val style = if (path == "/hidden") "display:none" else ""
            """
                <!doctype html><meta name="viewport" content="width=device-width">
                <title>Waiting</title>
                $extra
                <script>
                window.clicked = false;
                const action = (answer) => { window.clicked = true; document.title = '$path ' + answer };
                setTimeout(() => {
                    document.body.innerHTML += '<section id="$root" style="$style">' +
                      '<button type="button" id="$button">$text</button><button id="$accept">Accept all</button></section>';
                    document.getElementById('$button').onclick = () => action('rejected');
                    document.getElementById('$accept').onclick = () => action('accepted');
                }, ${if (cookieBot) 550 else 0});
                setTimeout(() => { if (!window.clicked) document.title = '$path untouched' }, 1500);
                </script><body></body>
            """
        }.use { site ->
            fun visit(path: String, expected: String) {
                ui.runOnIdle { model.open(site.origin + path) }
                ui.waitUntil(8_000) { model.pool.active?.page?.title?.startsWith("$path ") == true }
                assertEquals("$path $expected", model.pool.active?.page?.title)
            }
            try {
                assertFalse(model.prefs.rejectCookies)
                visit("/off", "untouched")
                ui.runOnIdle { model.panel = Panel.Protection }
                ui.onNodeWithText("Reject optional cookies").performScrollTo().performClick()
                visit("/news", "rejected")
                visit("/later", "rejected")
                for (path in listOf("/ambiguous", "/sign-in", "/checkout", "/form", "/paywall", "/hidden")) {
                    visit(path, "untouched")
                }
                ui.runOnIdle { model.setSite(host, siteSettings.copy(keepBanners = true)) }
                visit("/except", "untouched")
                ui.runOnIdle {
                    model.setSite(host, siteSettings)
                    model.privateTabs()
                }
                visit("/confidential", "untouched")
            } finally {
                ui.runOnIdle {
                    model.closePrivate()
                    model.change(original.sidebar)
                    model.configure(original.preferences)
                    model.setSite(host, siteSettings)
                    model.forget()
                }
            }
        }
    }

    @Test fun geckoStripsTrackingParametersOnlyWhenEnabled() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val settings = (ui.activity.application as MellowBrowser).runtime.settings.contentBlocking
        val requests = CopyOnWriteArrayList<String>()
        val query = "?keep=one%20two&fbclid=sample&part=3&msclkid=gone"
        TestSite(inspect = { path, _ -> if (path.startsWith("/target")) requests += path }) {
            "<title>Arrived</title>"
        }.use { target ->
            TestSite { step ->
                """<title>Start</title><a style="position:fixed;inset:0" href="${target.origin}/target$step$query">Next</a>"""
            }.use { source ->
                try {
                    for (enabled in listOf(true, false)) {
                        ui.runOnIdle {
                            model.configure(model.prefs.copy(stripParameters = enabled))
                            assertEquals(enabled, settings.queryParameterStrippingEnabled)
                            assertEquals(enabled, settings.queryParameterStrippingPrivateBrowsingEnabled)
                            model.open(source.origin.replace("127.0.0.1", "localhost") + "/start$enabled")
                        }
                        ui.waitUntil(15_000) { model.pool.active?.let { it.progress == 100 && it.page.title == "Start" &&
                            model.pool.protection.strippingApplied == enabled } == true }
                        ui.onRoot().performTouchInput { click(center) }
                        ui.waitUntil(15_000) { model.pool.active?.page?.title == "Arrived" }
                        val expected = if (enabled) "?keep=one%20two&part=3" else query
                        assertEquals("Observed $requests, extensions=${model.addons.installed.size}",
                            "/target/start$enabled$expected", requests.last())
                    }
                } finally {
                    ui.runOnIdle {
                        model.change(original.sidebar)
                        model.configure(original.preferences)
                        model.forget()
                    }
                }
            }
        }
    }
}
