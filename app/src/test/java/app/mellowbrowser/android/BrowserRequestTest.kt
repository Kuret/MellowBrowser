package app.mellowbrowser.android

import android.content.*
import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BrowserRequestTest {
    @Test fun linkCopyMarksTheClipboardPreviewAsSensitive() {
        val url = "https://example.org/callback?token=sample"
        val data = linkClip(url)
        assertTrue(data.description.extras!!.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
        assertEquals(url, data.getItemAt(0).text)
        assertEquals(1, data.itemCount)
    }

    @Test fun viewOpensOnlyCompleteWebAddresses() {
        fun view(url: String) = BrowserRequest.parse(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        val site = "https://example.org/doc?q=letters"
        assertEquals(BrowserRequest.Open(site), view(site))
        for (invalid in listOf("https://person@example.org/", "file:///tmp/file", "intent://site",
                "content://provider/document", "javascript:void(0)", "https://", site + "q".repeat(16_384))) {
            assertNull(view(invalid))
        }
    }

    @Test fun onlyPlainTextSurvivesAQueuedShare() {
        val link = "https://example.org/"
        val request = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, link).putExtra(Intent.EXTRA_SUBJECT, "Ignored")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        request.clipData = ClipData.newRawUri("Ignored", Uri.parse("content://provider/document"))
        assertEquals(BrowserRequest.Open(link), BrowserRequest.parse(request))
        request.putExtra(Intent.EXTRA_TEXT, "  A few words  ")
        assertEquals(BrowserRequest.Find("A few words"), BrowserRequest.parse(request))
        assertNull(BrowserRequest.parse(request.setType("image/png")))
        assertNull(BrowserRequest.parse(request.setType("text/plain").putExtra(Intent.EXTRA_TEXT, "a".repeat(16_385))))
        assertNull(BrowserRequest.parse(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, 99)))
    }

    @Test fun notificationCommandsNeedAnOpaqueKey() {
        for (action in listOf(WebAlerts.OPEN, OPEN_DOWNLOADS, OPEN_PLAYER)) {
            val command = Intent(action)
            assertNull(BrowserRequest.parse(command))
            command.putExtra("key", "x".repeat(200)).putExtra("owner", "")
            assertNull(BrowserRequest.parse(command))
        }
    }
}
