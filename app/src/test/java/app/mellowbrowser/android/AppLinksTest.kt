package app.mellowbrowser.android

import android.content.*
import android.content.pm.*
import android.net.Uri
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppLinksTest {
    private val app = RuntimeEnvironment.getApplication()
    private val url = "https://video.example/watch?episode=42"
    private val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    private var choice: String? = null
    private var clock = 0L
    private val links = AppLinks(app, { choice }, { _, target -> choice = target }, { fail(it) }) { clock }

    @Suppress("DEPRECATION")
    private fun install(name: String, host: String? = null) {
        val info = ResolveInfo().apply {
            isDefault = true
            activityInfo = ActivityInfo().apply {
                packageName = name
                this.name = "$name.Viewer"
                exported = true
                enabled = true
                applicationInfo = ApplicationInfo().apply { packageName = name; nonLocalizedLabel = "Player" }
            }
            filter = IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme("https")
                if (host != null) addDataAuthority(host, null)
            }
        }
        Shadows.shadowOf(app.packageManager).addResolveInfoForIntent(intent, info)
    }

    @Test fun neverOffersTheBrowserItselfGenericHandlersOrAnUnsafeScheme() {
        install(app.packageName, "video.example")
        install("browser.generic")
        assertTrue(links.targets(url).isEmpty())
        assertNull(links.request("intent://video.example/watch", true))
        assertNull(links.request(url, true))
        assertNull(links.pending)
    }

    @Test fun remembersOnlyExplicitChoicesAndPreventsImmediateBounceBack() {
        install("video.player", "video.example")
        assertNotNull(links.request(url, true))
        val first = links.pending!!
        links.decide(first, null, true)
        assertEquals("", choice)
        assertNull(links.request(url, true))
        links.manual(url, true)
        val second = links.pending!!
        links.decide(first, first.targets.single(), true)
        assertSame(second, links.pending)
        links.decide(second, second.targets.single(), true)
        assertEquals("video.player", choice)
        assertEquals("video.player", Shadows.shadowOf(app).nextStartedActivity.component?.packageName)
        assertTrue(links.bounced(url))
        assertNull(links.request(url, true))
        clock += 16_000
        assertFalse(links.bounced(url))
        assertNotNull(links.request(url, true))
        assertNull(links.pending)
    }
}
