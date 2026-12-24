package app.mellowbrowser.android

import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.mozilla.geckoview.WebResponse
import java.io.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class DownloadsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun document(): Uri = checkNotNull(ui.activity.contentResolver.insert(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "mellow-test-${java.util.UUID.randomUUID()}.bin")
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
        }))

    @Test fun geckoStreamsTheActualResponseIntoTheChosenFile() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val content = ByteArray(150_562) { (it % 208).toByte() }
        val uri = document()
        val resolver = ui.activity.contentResolver
        TestSite(mime = "application/octet-stream", binary = { content }) { "" }.use { site ->
            try {
                ui.runOnIdle { model.open(site.origin + "/test.bin") }
                ui.waitUntil(15_000) { model.file != null }
                ui.onNodeWithText("Download file").assertIsDisplayed()
                val saved = ui.runOnIdle {
                    model.saveDownload(uri)
                    model.downloads.items(false).first()
                }
                ui.waitUntil(10_000) { saved.state != TransferState.RUNNING }
                assertEquals(TransferState.SAVED, saved.state)
                assertEquals(content.size.toLong(), saved.bytes)
                ui.onNodeWithText("Clear list").performClick()
                assertArrayEquals(content, resolver.openInputStream(uri)!!.use { it.readBytes() })
                assertTrue(model.downloads.items(false).isEmpty())
            } finally {
                ui.runOnIdle { model.saveDownload(null); model.dismiss(); model.change(original); model.forget() }
                resolver.delete(uri, null, null)
            }
        }
    }

    @Test fun anInterruptedResponseFailsWithoutClaimingASavedFile() {
        val model = ui.activity.model
        val resolver = ui.activity.contentResolver
        ui.waitUntil(20_000) { model.ready }
        val uri = document()
        try {
            val item = ui.runOnIdle {
                val response = WebResponse.Builder("https://example.org/cut.bin")
                    .body(byteArrayOf(1, 2, 3).inputStream()).header("Content-Length", "400").build()
                model.download(response)
                model.saveDownload(uri)
                model.downloads.items(false).first()
            }
            ui.waitUntil(8000) { item.state != TransferState.RUNNING }
            assertEquals(TransferState.FAILED, item.state)
            ui.onNodeWithText("Download failed").assertExists()
            assertTrue(ui.runOnUiThread { model.downloads.active.isEmpty() })
        } finally {
            ui.runOnIdle { model.dismiss(); model.downloads.clear(false) }
            resolver.delete(uri, null, null)
        }
    }

    private class HeldBody : InputStream() {
        val release = CountDownLatch(1)
        var first = true
        override fun read(): Int = error("Expected a buffered read")
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (first) {
                first = false
                buffer[offset] = 77
                return 1
            }
            check(release.await(18, TimeUnit.SECONDS))
            return -1
        }
        override fun close() { release.countDown() }
    }

    @Test fun progressSurvivesBackgroundingAndCancelClosesTheStream() {
        val model = ui.activity.model
        val resolver = ui.activity.contentResolver
        val scenario = ui.activityRule.scenario
        ui.waitUntil(20_000) { model.ready }
        val uri = document()
        val held = HeldBody()
        try {
            val item = ui.runOnIdle {
                val response = WebResponse.Builder("https://example.org/slow.bin").body(held)
                    .header("Content-Length", "2").build()
                model.download(response)
                model.saveDownload(uri)
                model.downloads.items(false).first()
            }
            ui.waitUntil(5000) { item.bytes == 1L }
            assertEquals(.5f, item.ratio!!, 0f)
            scenario.moveToState(Lifecycle.State.CREATED)
            assertEquals(TransferState.RUNNING, item.state)
            assertTrue(model.downloads.items(true).isEmpty())
            scenario.moveToState(Lifecycle.State.RESUMED)
            ui.onNodeWithContentDescription("Cancel download").performClick()
            ui.waitUntil(5000) { item.state == TransferState.CANCELLED }
            assertEquals(0L, held.release.count)
            ui.runOnIdle { model.downloads.clear(false) }
        } finally {
            held.close()
            scenario.moveToState(Lifecycle.State.RESUMED)
            ui.runOnIdle { model.dismiss() }
            resolver.delete(uri, null, null)
        }
    }
}
