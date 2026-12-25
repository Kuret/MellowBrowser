package app.mellowbrowser.android

import android.content.ContentValues
import android.provider.MediaStore
import androidx.test.filters.SdkSuppress
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearanceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test @SdkSuppress(minSdkVersion = 29)
    fun boundedFileImportPreviewsTheLayoutAndApplyCanBeUndone() {
        val model = ui.activity.model
        val resolver = ui.activity.contentResolver
        ui.waitUntil(20_000) { model.ready }
        val original = model.prefs
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "preset-${java.util.UUID.randomUUID()}.json")
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
        }))
        try {
            val expected = MellowMod(tileHeight = 68, tabSize = 19, controlsLeft = true)
            val text = runBlocking {
                writeJson(resolver, uri, expected.share(), 512)
                readJson(resolver, uri, 512)
            }
            assertEquals(expected, MellowMod.parse(text))
            assertTrue(runCatching { runBlocking { readJson(resolver, uri, 4) } }.isFailure)
            ui.runOnIdle { model.panel = Panel.Appearance(model.sidebar.current) }
            ui.onNode(hasSetTextAction() and hasText("Paste a preset")).performScrollTo().performTextInput(text)
            ui.onNodeWithText("Preview preset").performScrollTo().performClick()
            assertEquals(original.mod, model.prefs.mod)
            ui.onNodeWithText("Apply appearance").performScrollTo().performClick()
            assertEquals(expected, model.prefs.mod)
            val window = ui.activity.window.decorView
            // Wait for the dialog and its keyboard to stop receiving touches.
            ui.waitUntil(5_000) {
                ui.runOnUiThread {
                    window.hasWindowFocus() &&
                        ViewCompat.getRootWindowInsets(window)?.isVisible(WindowInsetsCompat.Type.ime()) == false
                }
            }
            ui.onNodeWithText("Undo").assertIsDisplayed().performClick()
            ui.runOnIdle { assertEquals(original.mod, model.prefs.mod) }
        } finally {
            ui.runOnIdle { model.dismiss(); model.configure(original) }
            resolver.delete(uri, null, null)
        }
    }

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
