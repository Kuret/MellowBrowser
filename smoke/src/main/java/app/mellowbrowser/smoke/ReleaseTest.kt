package app.mellowbrowser.smoke

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.junit.*
import org.junit.runner.RunWith

/** Runs in a separate APK. No test hooks or keep rules in the optimized browser. */
@RunWith(AndroidJUnit4::class)
class ReleaseTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val phone = UiDevice.getInstance(runner)
    private val app = "app.mellowbrowser.android.smoke"

    private fun start(url: String? = null) {
        val intent = if (url == null) Intent(Intent.ACTION_MAIN) else Intent(Intent.ACTION_VIEW, Uri.parse(url))
        runner.context.startActivity(intent.setClassName(app, "app.mellowbrowser.android.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun find(selector: BySelector): UiObject2 =
        checkNotNull(phone.wait(Until.findObject(selector), 20_000)) { "Missing $selector" }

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

    @androidx.test.filters.LargeTest
    @Test fun realPageAndMozillaSignIn() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        start("https://example.com/")
        find(By.textContains("Example Domain"))
        find(By.desc("Menu")).click()
        find(By.text("Pin to space")).click()
        find(By.desc("Show sidebar")).click()
        find(By.text("Example Domain")).click()
        find(By.desc("Menu")).click()
        find(By.text("Zen Sync")).click()
        val login = By.text("Sign in with Mozilla")
        if (!phone.wait(Until.hasObject(login), 2000)) find(By.scrollable(true)).scroll(Direction.DOWN, 1f)
        find(login).click()
        find(By.text("accounts.firefox.com"))
        find(By.desc("Close")).click()
    }
}
