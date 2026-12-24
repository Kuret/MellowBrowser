package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearanceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun changingThePreviewRequiresAnExplicitApplyAndNeverEditsZen() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.prefs
        val before = model.sidebar
        try {
            ui.runOnIdle { model.panel = Panel.Appearance(before.current) }
            ui.onNodeWithText("Dusk").performScrollTo().performClick()
            ui.onNodeWithText("Larger text").performScrollTo().performClick()
            ui.runOnIdle { assertEquals(original, model.prefs) }
            ui.onNodeWithText("Apply appearance").performScrollTo().performClick()
            ui.runOnIdle {
                assertEquals(Tint.DUSK, model.prefs.tints[before.current])
                assertEquals(17, model.prefs.mod.tabSize)
                assertEquals(before, model.sidebar)
                model.drawer = true
            }
            ui.onNodeWithText(before.space.label).performClick()
            ui.onNodeWithText("Appearance").performClick()
            ui.onNodeWithText("Reset theme and Mods").performScrollTo().performClick()
            ui.runOnIdle {
                assertTrue(model.prefs.tints.isEmpty())
                assertEquals(MellowMod(), model.prefs.mod)
                assertEquals(before, model.sidebar)
            }
        } finally {
            ui.runOnIdle { model.dismiss(); model.configure(original) }
        }
    }
}
