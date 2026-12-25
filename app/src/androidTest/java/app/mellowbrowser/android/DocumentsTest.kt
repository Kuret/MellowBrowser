package app.mellowbrowser.android

import android.content.ContentValues
import android.content.pm.PackageManager
import android.accessibilityservice.AccessibilityService
import androidx.test.platform.app.InstrumentationRegistry
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class DocumentsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun pdf() = ByteArrayOutputStream().also { out ->
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(250, 400, 1).create())
            page.canvas.drawText("Mellow PDF", 15f, 60f, Paint().apply { textSize = 17f })
            document.finishPage(page)
            document.writeTo(out)
        } finally { document.close() }
    }.toByteArray()

    @Test fun geckoDisplaysAWebPdfInsideTheTab() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val content = pdf()
        TestSite(mime = "application/pdf", binary = { content }) { "" }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/details.pdf"); model.pool.active!! }
                ui.waitUntil(20_000) { model.file != null || tab.failed || tab.progress == 100 && tab.loadStarted > 0 }
                assertNull(model.file)
                assertFalse(tab.failed)
                runBlocking {
                    withTimeout(10_000) {
                        while (withContext(Dispatchers.Main) { tab.session.isPdfJs().value() } != true) delay(100)
                    }
                }
                ui.runOnIdle { assertNotNull(tab.session.printDelegate) }
            } finally {
                ui.runOnIdle { model.saveDownload(null); model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun printLayoutCanBeSavedFromTheMenu() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>Field notes</title><article><h1>Sample</h1></article>" }.use { site ->
            try {
                ui.runOnIdle { model.open(site.origin + "/sample") }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Field notes" && model.pool.active?.progress == 100 }
                ui.onNodeWithContentDescription("Menu").performClick()
                ui.onNodeWithText("Save as PDF").performScrollTo().performClick()
                ui.waitUntil(15_000) { model.file != null }
                val file = model.file!!
                assertEquals("application/pdf", file.mime)
                assertEquals("page.pdf", file.filename)
                val head = ByteArray(5)
                java.io.DataInputStream(file.body).readFully(head)
                assertEquals("%PDF-", String(head))
            } finally {
                ui.runOnIdle { model.saveDownload(null); model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test fun dismissSystemPrintPreviewWithoutPrinting() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val browser = ui.activity
        val available = browser.packageManager.hasSystemFeature(PackageManager.FEATURE_PRINTING)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        TestSite { "<title>Print preview</title><article><h1>Testing</h1></article>" }.use { site ->
            try {
                ui.runOnIdle { model.open(site.origin + "/print") }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "Print preview" && model.pool.active?.progress == 100 }
                ui.onNodeWithContentDescription("Menu").performClick()
                ui.onNodeWithText("Print").performScrollTo().performClick()
                if (available) {
                    ui.waitUntil(15_000) { automation.rootInActiveWindow?.packageName?.contains("printspooler") == true }
                    assertTrue(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
                    ui.waitUntil(8_000) {
                        ui.runOnUiThread {
                            browser.hasWindowFocus() && browser.lifecycle.currentState == Lifecycle.State.RESUMED
                        }
                    }
                    android.util.Log.i("MellowPrint", "Returned from system print preview")
                } else ui.waitUntil(5_000) { model.panel == null }
                assertEquals("Print preview", model.pool.active?.page?.title)
            } finally {
                ui.runOnUiThread { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    fun localFileIsReadInAPrivateSessionWithNoSidebarEntry() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val app = ui.activity.application as MellowBrowser
        val resolver = app.contentResolver
        val before = model.profile
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "test-${java.util.UUID.randomUUID()}.pdf")
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
        }))
        resolver.openOutputStream(uri)!!.use { it.write(pdf()) }
        val preview = ui.runOnIdle { LocalPdf(uri) }
        runBlocking { withContext(Dispatchers.Main) { preview.openFile(app) } }
        try {
            ui.waitUntil(15_000) { preview.loaded || preview.failed }
            assertTrue(preview.loaded)
            val copy = runBlocking {
                withTimeout(12_000) {
                    withContext(Dispatchers.Main) { preview.session.saveAsPdf().value() }
                }
            }
            assertEquals("%PDF-", java.io.DataInputStream(copy).use {
                val header = ByteArray(5)
                it.readFully(header)
                String(header)
            })
            assertTrue(ui.runOnUiThread { preview.session.settings.usePrivateMode })
            assertEquals(before.sidebar, model.sidebar)
            assertEquals(before.history, model.profile.history)
            ui.runOnIdle { model.panel = Panel.Document(uri) }
            ui.onNodeWithContentDescription("Close PDF").assertIsDisplayed()
            ui.waitUntil(15_000) { ui.onAllNodes(hasText("Print") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription("Close PDF").performClick()
            resolver.openOutputStream(uri, "wt")!!.use { it.write("<html>wrong type</html>".toByteArray()) }
            ui.runOnIdle { model.panel = Panel.Document(uri) }
            ui.waitUntil(5000) { ui.onAllNodesWithText("Couldn’t open this PDF.").fetchSemanticsNodes().isNotEmpty() }
        } finally {
            ui.runOnIdle { preview.session.close(); model.dismiss() }
            resolver.delete(uri, null, null)
        }
    }
}
