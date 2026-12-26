package app.mellowbrowser.android

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LinkActivityTest {
    private fun forward(source: Intent): Intent? {
        val activity = Robolectric.buildActivity(LinkActivity::class.java, source).create().get()
        assertTrue(activity.isFinishing)
        return shadowOf(activity).nextStartedActivity
    }

    @Test fun replayingTheTaskCannotReopenAPrivateLink() {
        val url = "https://example.org/article?key=sample"
        val source = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .putExtra(Intent.EXTRA_TEXT, url)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        source.clipData = ClipData.newPlainText("Link", url)
        val target = checkNotNull(forward(source))
        assertEquals(MainActivity::class.java.name, target.component?.className)
        assertEquals(Intent.ACTION_MAIN, target.action)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, target.flags)
        assertNull(target.data)
        assertNull(target.clipData)
        val extras = checkNotNull(target.extras)
        val key = extras.keySet().single()
        assertNotNull(extras.getBinder(key))
        val replay = Intent(target)
        assertEquals(BrowserRequest.Open(url), LinkActivity.take(target))
        assertNull(LinkActivity.take(replay))
        assertNull(LinkActivity.take(Intent(Intent.ACTION_MAIN)
            .putExtras(Bundle().apply { putBinder(key, Binder()) })))
    }

    @Test fun separateSharesAreDeliveredOnceEvenOutOfOrder() {
        fun share(text: String) = checkNotNull(forward(Intent(Intent.ACTION_SEND)
            .setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)))
        val first = share("first search")
        val second = share("https://example.org/")
        assertNull(first.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(BrowserRequest.Open("https://example.org/"), LinkActivity.take(second))
        assertEquals(BrowserRequest.Find("first search"), LinkActivity.take(first))
        assertNull(LinkActivity.take(first))
    }

    @Test fun rejectReplayedLinksInvalidSchemesAndInternalActions() {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org/"))
        assertNull(forward(link.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
        assertNull(forward(Intent(Intent.ACTION_VIEW, Uri.parse("file:///example"))))
        assertNull(forward(Intent(OPEN_DOWNLOADS).putExtra("key", "sample")))
        assertNull(forward(Intent(RECOVER)))
    }
}
