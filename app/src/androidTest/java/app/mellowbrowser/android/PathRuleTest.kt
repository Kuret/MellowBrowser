package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PathRuleTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun testAndOverrideAPathWithoutChangingTheDomainDefault() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val host = "127.0.0.1"
        val path = "/work/*"
        TestSite { "<title>Desk</title>" }.use { site ->
            val original = model.sidebar
            try {
                ui.runOnIdle {
                    model.setRule(LinkRule(host, false, Destination.glance))
                    model.panel = Panel.RouteEditor(host)
                }
                ui.onNode(hasSetTextAction() and hasText("Path pattern (optional)")).performTextInput(path)
                ui.onNodeWithText("Save rule").performScrollTo().performClick()
                val url = site.origin + "/work/items"
                ui.onNode(hasSetTextAction() and hasText("Test a link")).performTextReplacement(url)
                ui.onNodeWithText("Check destination").performClick()
                ui.onNodeWithText("$host$path → Ask every time").performScrollTo().assertIsDisplayed()
                ui.runOnIdle {
                    model.dismiss(); model.incoming(url)
                    assertTrue(model.panel is Panel.PickSpace)
                }
                ui.onNodeWithText(original.space.label).performScrollTo().performClick()
                ui.runOnIdle {
                    assertEquals(url, model.sidebar.active?.url)
                    assertEquals(Destination.picker, model.profile.rule(url)?.destination)
                    assertEquals(Destination.glance, model.profile.rule(site.origin)?.destination)
                }
            } finally {
                ui.runOnIdle {
                    model.dismiss(); model.forgetRule(host); model.forgetRule(host + path)
                    model.change(original); model.forget()
                }
            }
        }
    }
}
