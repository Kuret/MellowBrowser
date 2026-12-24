package app.mellowbrowser.upgrade

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.junit.Test
import org.junit.runner.RunWith

/** A third APK survives process replacement. Run on a fresh managed emulator only. */
@RunWith(AndroidJUnit4::class)
class UpgradeTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val phone = UiDevice.getInstance(runner)
    private val app = "app.mellowbrowser.android.smoke"
    private val network = InstrumentationRegistry.getArguments().getString("network") == "true"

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

    private fun find(selector: BySelector): UiObject2 =
        checkNotNull(phone.wait(Until.findObject(selector), 25_000)) { "Missing $selector" }

    private fun openSidebar() {
        runner.targetContext.startActivity(Intent(Intent.ACTION_MAIN)
            .setClassName(app, "app.mellowbrowser.android.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        find(By.desc("Show sidebar")).click()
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
        phone.pressHome()
        phone.waitForIdle()
        check(install("current.apk") > oldCode)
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
