package app.mellowbrowser.upgrade

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith

/** A third APK survives process replacement. Run on a fresh managed emulator only. */
@RunWith(AndroidJUnit4::class)
class UpgradeTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val phone = UiDevice.getInstance(runner)
    private val published = InstrumentationRegistry.getArguments().getString("published") == "true"
    private val app = if (published) "app.mellowbrowser.android" else "app.mellowbrowser.android.smoke"
    private val network = !published && InstrumentationRegistry.getArguments().getString("network") == "true"

    private fun version(): Long? = try {
        runner.targetContext.packageManager.getPackageInfo(app, PackageManager.PackageInfoFlags.of(0))
            .longVersionCode
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    private fun install(asset: String): Long {
        val assets = runner.context.assets
        val length = assets.openFd(asset).use { it.length }
        val (output, input) = runner.uiAutomation.executeShellCommandRw("pm install -r -t -S $length")
        val response = ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { result ->
            ParcelFileDescriptor.AutoCloseOutputStream(input).use { stream ->
                assets.open(asset).use { it.copyTo(stream, 128 * 1024) }
            }
            result.readText()
        }
        check("Success" in response) { response }
        return checkNotNull(version())
    }

    private fun find(selector: BySelector, timeout: Long = 25_000): UiObject2 =
        checkNotNull(phone.wait(Until.findObject(selector), timeout)) { "Missing $selector" }

    private fun openSidebar() {
        runner.targetContext.startActivity(Intent(Intent.ACTION_MAIN)
            .setClassName(app, "app.mellowbrowser.android.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        find(By.desc("Show sidebar")).click()
    }

    private fun choose(label: String) {
        val item = By.text(label)
        repeat(5) {
            phone.wait(Until.findObject(item), 1_500)?.let { it.click(); return }
            find(By.scrollable(true)).scroll(Direction.DOWN, .7f)
        }
        find(item).click()
    }

    /** Exercise the published ARM64 app, including the Android confirmation and retry. */
    private fun updateFromBrowser(oldCode: Long) {
        find(By.desc("Hide sidebar")).click()
        find(By.desc("Menu")).click()
        choose("Settings")
        choose("Browser updates")
        find(By.text("Download update")).click()
        find(By.text("Pause download")).click()
        find(By.text("Download update"))
        choose("Download automatically")
        choose("Check for updates")
        val install = find(By.text("Install update"), 150_000)
        val target = find(By.textStartsWith("Available · ")).text.split("·")[1].trim()
        install.click()

        // Only the disposable API 35 image gets this permission.
        find(By.text("Mellow Browser"))
        find(By.text("Allow from this source"))
        val source = find(By.pkg("com.android.settings").checkable(true))
        if (!source.isChecked) source.click()
        phone.waitForIdle()
        phone.pressBack()
        find(By.text("Update"))
        find(By.text("Cancel")).click()
        find(By.text("Installation cancelled."))
        check(version() == oldCode)
        choose("Install update")
        // PackageManager can report the new version before it is ready to launch.
        val context = runner.targetContext
        val installed = CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.data?.schemeSpecificPart == app) installed.countDown()
            }
        }
        val filter = IntentFilter(Intent.ACTION_PACKAGE_REPLACED).apply { addDataScheme("package") }
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        try {
            find(By.text("Update")).click()
            check(installed.await(60, TimeUnit.SECONDS))
        } finally {
            context.unregisterReceiver(receiver)
        }
        val pkg = context.packageManager.getPackageInfo(app, PackageManager.PackageInfoFlags.of(0))
        check(pkg.versionName == target && pkg.longVersionCode > oldCode)
        phone.pressHome()
        phone.waitForIdle()
    }

    private fun startLogin() {
        find(By.desc("Hide sidebar")).click()
        find(By.desc("Menu")).click()
        find(By.text("Zen Sync")).click()
        val login = By.text("Sign in with Mozilla")
        if (!phone.wait(Until.hasObject(login), 2000)) find(By.scrollable(true)).scroll(Direction.DOWN, 1f)
        find(login).click()
        find(By.text("accounts.firefox.com"))
        find(By.clazz("android.widget.EditText"))
    }

    private fun AccessibilityNodeInfo.all(): List<AccessibilityNodeInfo> =
        listOf(this) + (0 until childCount).flatMap { getChild(it)?.all().orEmpty() }

    private fun waitFor(predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val automation = runner.uiAutomation
        repeat(120) {
            automation.clearCache()
            automation.rootInActiveWindow?.all()?.firstOrNull(predicate)?.let { return it }
            android.os.SystemClock.sleep(200)
        }
        throw AssertionError("Mozilla sign-in did not advance")
    }

    @Test fun preservesEncryptedSpacesAcrossAnOptimizedApkUpgrade() {
        check(Build.HARDWARE in setOf("ranchu", "goldfish") && version() == null)
        if (published) check("arm64-v8a" in Build.SUPPORTED_ABIS)
        val oldCode = install("previous.apk")
        openSidebar()
        find(By.desc("New space")).click()
        find(By.clazz("android.widget.EditText")).text = "Upgrade example"
        find(By.text("Create space")).click()
        find(By.desc("Upgrade example"))
        if (network) {
            startLogin() // Cache the old built-in extension before the update.
            find(By.desc("Close")).click()
        }
        if (published) {
            updateFromBrowser(oldCode)
        } else {
            phone.pressHome()
            phone.waitForIdle()
            check(install("current.apk") > oldCode)
        }
        openSidebar()
        find(By.desc("Upgrade example"))
        find(By.text("Upgrade example"))
        find(By.desc("Home"))
        if (network) {
            startLogin()
            val email = "mellow-test-${System.nanoTime()}@example.com"
            val field = waitFor { it.isEditable && !it.isPassword }
            check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, email)
            }))
            waitFor { it.text?.toString() == email }
            val button = waitFor { it.className == "android.widget.Button" && it.isEnabled &&
                it.text?.toString() in setOf("Continue", "Sign up or sign in") }
            check(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            waitFor { it.isEditable && it.isPassword }
            find(By.desc("Close")).click()
        }
    }
}
