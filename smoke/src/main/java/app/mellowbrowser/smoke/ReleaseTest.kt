package app.mellowbrowser.smoke

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.mellowbrowser.android.TestSite
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.*
import org.junit.runner.RunWith

/** Runs in a separate APK. No test hooks or keep rules in the optimized browser. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class ReleaseTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val phone = UiDevice.getInstance(runner)
    private val app = "app.mellowbrowser.android.smoke"

    private fun start(url: String? = null) {
        val intent = if (url == null) checkNotNull(runner.context.packageManager.getLaunchIntentForPackage(app))
            else Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        runner.context.startActivity(intent.setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun find(selector: BySelector): UiObject2 =
        checkNotNull(phone.wait(Until.findObject(selector), 20_000)) { "Missing $selector" }

    private fun tapInSheet(label: String) {
        val item = By.text(label)
        // A newly opened sheet may still have the previous window's accessibility tree.
        phone.waitForIdle()
        if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        if (!phone.wait(Until.hasObject(item), 2_000)) find(By.scrollable(true)).scroll(Direction.DOWN, .8f)
        find(item).click()
    }

    @Test fun launchAndOpenFinder() {
        val started = android.os.SystemClock.elapsedRealtime()
        start()
        val newTab = find(By.desc("New Tab"))
        android.util.Log.i("MellowMetrics", "launchMs=${android.os.SystemClock.elapsedRealtime() - started}")
        newTab.click()
        find(By.desc("Search or enter address"))
        phone.pressBack()
        if (phone.hasObject(By.desc("Search or enter address"))) phone.pressBack()
        find(By.desc("Show sidebar")).click()
        find(By.text("Home"))
        find(By.desc("Hide sidebar")).click()
    }

    @Suppress("DEPRECATION")
    @Test fun manifestExposesOnlyReviewedEntryPoints() {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_PROVIDERS or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PERMISSIONS or PackageManager.MATCH_DISABLED_COMPONENTS
        val info = runner.context.packageManager.getPackageInfo(app, flags)
        val application = requireNotNull(info.applicationInfo)
        val forbidden = ApplicationInfo.FLAG_DEBUGGABLE or ApplicationInfo.FLAG_ALLOW_BACKUP or
            ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC
        Assert.assertEquals(0, application.flags and forbidden)
        val links = "app.mellowbrowser.android.LinkActivity"
        Assert.assertEquals(setOf("app.mellowbrowser.android.MainActivity", "app.mellowbrowser.android.RecoveryActivity", links),
            info.activities.orEmpty().filter { it.exported }.map { it.name }.toSet())
        val receiver = info.activities.orEmpty().single { it.name == links }
        Assert.assertNull(receiver.taskAffinity)
        Assert.assertTrue(receiver.flags and ActivityInfo.FLAG_NO_HISTORY != 0)
        Assert.assertTrue(receiver.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        val view = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org/")).addCategory(Intent.CATEGORY_BROWSABLE)
        val share = Intent(Intent.ACTION_SEND).setType("text/plain")
        for (intent in listOf(view, share)) {
            val resolved = runner.context.packageManager.queryIntentActivities(intent.setPackage(app), PackageManager.MATCH_DEFAULT_ONLY)
            Assert.assertEquals(listOf(links), resolved.map { it.activityInfo.name })
        }
        Assert.assertTrue(info.providers.orEmpty().none { it.exported })
        for (service in info.services.orEmpty().filter { it.exported }) {
            Assert.assertEquals(service.name, "android.permission.BIND_JOB_SERVICE", service.permission)
        }
        for (receiver in info.receivers.orEmpty().filter { it.exported }) {
            Assert.assertEquals(receiver.name, "android.permission.DUMP", receiver.permission)
        }
        val wideAccess = setOf("MANAGE_EXTERNAL_STORAGE", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE",
            "QUERY_ALL_PACKAGES", "READ_CONTACTS", "ACCESS_BACKGROUND_LOCATION")
        Assert.assertTrue(info.requestedPermissions.orEmpty().none { it.substringAfterLast('.') in wideAccess })
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            for (permission in listOf(android.Manifest.permission.CREDENTIAL_MANAGER_SET_ORIGIN,
                    android.Manifest.permission.CREDENTIAL_MANAGER_QUERY_CANDIDATE_CREDENTIALS)) {
                Assert.assertEquals(permission, PackageManager.PERMISSION_GRANTED,
                    runner.context.packageManager.checkPermission(permission, app))
            }
        }
    }

    // The host checks logcat for these synthetic markers. Neither is in the launch intent.
    @Test fun navigationPrivacy() {
        val loaded = CountDownLatch(1)
        TestSite { path ->
            when (path) {
                "/start" -> """<!doctype html><script>location.replace('/destination?sample=mellowNavigationMarker')</script>"""
                "/destination?sample=mellowNavigationMarker" ->
                    """<!doctype html><script>console.warn("mellowConsoleMarker"); fetch("/loaded")</script>"""
                "/loaded" -> "OK".also { loaded.countDown() }
                else -> ""
            }
        }.use { site ->
            start(site.origin + "/start")
            Assert.assertTrue(loaded.await(30, TimeUnit.SECONDS))
        }
    }

    @androidx.test.filters.LargeTest
    @Test fun realPageAndMozillaSignIn() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        start("https://example.com/")
        find(By.textContains("Example Domain"))
        find(By.desc("Menu")).click()
        find(By.text("Pin to space")).click()
        find(By.desc("Show sidebar")).click()
        find(By.text("Example Domain")).click()
        find(By.desc("Show sidebar"))
        find(By.desc("Menu")).click()
        tapInSheet("Zen Sync")
        tapInSheet("Sign in with Mozilla")
        find(By.text("accounts.firefox.com"))
        find(By.desc("Close")).click()
    }
}
