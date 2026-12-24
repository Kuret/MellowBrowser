package app.mellowbrowser.android

import android.app.Activity
import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.concurrent.CancellationException

@RunWith(AndroidJUnit4::class)
class PasskeyTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun resultIsBoundToOneLiveDocument() {
        var document: Any? = Any()
        val bridge = PasskeyRequest { document }
        val payload = Intent()
        val pending = bridge.start {}
        val other = bridge.start { fail("Unexpected second launch") }
        bridge.finish(Activity.RESULT_OK, payload)
        assertSame(payload, pending.poll(100))
        assertThrows(CancellationException::class.java) { other.poll(100) }
        val stale = bridge.start {}
        document = Any()
        bridge.finish(Activity.RESULT_OK, payload)
        assertThrows(CancellationException::class.java) { stale.poll(100) }
        val unavailable = bridge.start { throw android.content.ActivityNotFoundException() }
        assertThrows(CancellationException::class.java) { unavailable.poll(100) }
        val cancelled = bridge.start {}
        bridge.finish(Activity.RESULT_CANCELED, payload)
        assertThrows(CancellationException::class.java) { cancelled.poll(100) }
        document = null
        assertThrows(CancellationException::class.java) { bridge.start {}.poll(100) }
    }

    @Test fun onlyConfirmedHttpsOriginsCanOfferRelatedPasskeys() {
        val page = "https://login.example.org/a"
        val site = "https://login.example.org"
        assertEquals(site to "example.com", relatedWebOrigin(page, site, "example.com"))
        assertNull(relatedWebOrigin(page, "https://login.example.org:81", "example.com"))
        assertNull(relatedWebOrigin(page, site, "other.example/path"))
        assertNull(relatedWebOrigin(page, null, "example.com"))
        assertNull(relatedWebOrigin("http://example.org", "http://example.org", "example.com"))
    }

    @Test fun cancelledLocalWebAuthnCallLeavesTheTabUsable() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite {
            """<title>Local test</title><script>
            const cancel = new AbortController();
            cancel.abort();
            if (window.PublicKeyCredential && navigator.credentials) {
              navigator.credentials.get({publicKey:{challenge:new Uint8Array(32)},signal:cancel.signal})
                .catch(e => document.title=e.name);
            }
            </script>"""
        }.use { site ->
            try {
                ui.runOnIdle {
                    assertNotNull((ui.activity.application as MellowBrowser).runtime.activityDelegate)
                    model.open(site.origin.replace("127.0.0.1", "localhost") + "/test")
                }
                ui.waitUntil(12_000) { model.pool.active?.page?.title == "AbortError" }
                ui.runOnIdle {
                    assertNull(model.pool.prompts.current)
                    assertTrue(model.pool.active!!.session.isOpen)
                }
            } finally { ui.runOnIdle { model.dismiss(); model.change(original); model.forget() } }
        }
    }
}
