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

    @Test fun geckoStripsTrackingParametersOnlyWhenEnabled() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val settings = (ui.activity.application as MellowBrowser).runtime.settings.contentBlocking
        val requests = CopyOnWriteArrayList<String>()
        val query = "?keep=one%20two&fbclid=sample&part=3"
        TestSite(inspect = { path, _ -> if (path.startsWith("/target")) requests += path }) {
            "<title>Arrived</title>"
        }.use { target ->
            TestSite {
                """<title>Start</title><a style="position:fixed;inset:0" href="${target.origin}/target$query">Next</a>"""
            }.use { source ->
                try {
                    for (enabled in listOf(true, false)) {
                        ui.runOnIdle {
                            model.configure(model.prefs.copy(stripParameters = enabled))
                            assertEquals(enabled, settings.queryParameterStrippingEnabled)
                            assertEquals(enabled, settings.queryParameterStrippingPrivateBrowsingEnabled)
                            model.open(source.origin.replace("127.0.0.1", "localhost") + "/start")
                        }
                        ui.waitUntil(15_000) { model.pool.active?.let { it.progress == 100 && it.page.title == "Start" } == true }
                        ui.onRoot().performTouchInput { click(center) }
                        ui.waitUntil(15_000) { model.pool.active?.page?.title == "Arrived" }
                        assertEquals("/target" + if (enabled) "?keep=one%20two&part=3" else query, requests.last())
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
