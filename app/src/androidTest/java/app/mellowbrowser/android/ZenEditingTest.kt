package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZenEditingTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun editThemeWithoutSharingTheLocalTint() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val prefs = model.prefs
        try {
            ui.runOnIdle {
                model.configure(prefs.withTint(original.current, Tint.FOREST))
                model.panel = Panel.Appearance(original.current)
            }
            ui.onNodeWithText("Edit Zen theme").performScrollTo().performClick()
            ui.onNodeWithText("Dusk").performScrollTo().performClick()
            ui.onNodeWithText("Add color").performScrollTo().performClick()
            ui.onNodeWithText("Save Zen theme").performScrollTo().performClick()
            ui.runOnIdle {
                assertEquals(Tint.DUSK.stops + 0x4CBCDC, ZenTheme.from(model.sidebar.space)!!.stops)
                assertFalse(model.prefs.tints.containsKey(original.current))
            }
        } finally { ui.runOnIdle { model.dismiss(); model.configure(prefs); model.change(original) } }
    }

    @Test fun anExplicitActionSavesTheGroupAcrossWindowSizes() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>Two panes</title>" }.use { site ->
            try {
                val ids = ui.runOnIdle {
                    var state = original.open(site.origin + "/one")
                    val first = state.active!!.id
                    state = state.move(first, Shelf.PINNED).open(site.origin + "/two")
                    val second = state.active!!.id
                    model.change(state.move(second, Shelf.PINNED))
                    val ids = listOf(first, second)
                    model.layout(SpaceLayout(tabs = ids))
                    model.panel = Panel.Split
                    ids
                }
                assertNull(model.sidebar.zenSplit(ids.first()))
                ui.onNodeWithText("Save split to Zen").performScrollTo().performClick()
                ui.runOnIdle {
                    assertEquals(ids, model.sidebar.zenSplit(ids.first())?.members)
                    assertTrue(model.profile.layout.tabs.isEmpty())
                    assertEquals(ids, model.panes.view?.tabs)
                    model.panel = Panel.Split
                }
                ui.onNodeWithText("Remove split from Zen").performScrollTo().performClick()
                ui.onNodeWithText("Remove split").performClick()
                ui.runOnIdle {
                    assertNull(model.sidebar.zenSplit(ids.first()))
                    assertTrue(ids.all { model.sidebar.items[it]?.pinned == true })
                }
            } finally { ui.runOnIdle { model.dismiss(); model.change(original); model.forget() } }
        }
    }
}
