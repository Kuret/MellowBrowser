package app.mellowbrowser.android

import android.content.ContentValues
import android.provider.MediaStore
import androidx.test.filters.SdkSuppress
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsTransferTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test @SdkSuppress(minSdkVersion = 29)
    fun reviewChangesBeforeApplyingOrUndoingAnImport() {
        val model = ui.activity.model
        val resolver = ui.activity.contentResolver
        ui.waitUntil(20_000) { model.ready }
        val original = model.prefs
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "settings-${java.util.UUID.randomUUID()}.json")
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
        }))
        try {
            val file = SettingsFile.from(original.copy(readerSize = 25, syncMode = SyncMode.TWO_WAY, protect = false))
            val text = runBlocking {
                writeJson(resolver, uri, file.encode(), SettingsFile.LIMIT)
                readJson(resolver, uri, SettingsFile.LIMIT)
            }
            assertEquals(file, SettingsFile.parse(text))
            ui.runOnIdle {
                val sheet = Panel.Transfer()
                model.panel = sheet
                assertTrue(model.documents.begin(DocumentRequest.Settings(sheet, SettingsFile.LIMIT, "test.json", null)))
            }
            ui.activityRule.scenario.recreate()
            ui.runOnIdle { model.documents.finish(uri) }
            ui.waitUntil(10_000) { (model.panel as? Panel.Transfer)?.file != null }
            ui.onNodeWithText("19 → 25").assertIsDisplayed()
            assertEquals(original, model.prefs)
            ui.onNodeWithText("Apply settings").performScrollTo().performClick()
            assertEquals(25, model.prefs.readerSize)
            assertEquals(original.protect, model.prefs.protect)
            assertEquals(original.syncMode, model.prefs.syncMode)
            ui.onNodeWithText("Undo").performClick()
            assertEquals(original, model.prefs)
        } finally {
            ui.runOnIdle { model.dismiss(); model.configure(original) }
            resolver.delete(uri, null, null)
        }
    }
}
