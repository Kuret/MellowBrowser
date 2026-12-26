package app.mellowbrowser.upgrade

import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*

abstract class BrowserApkTest {
    protected val runner = InstrumentationRegistry.getInstrumentation()
    protected val phone = UiDevice.getInstance(runner)
    protected val published = InstrumentationRegistry.getArguments().getString("published") == "true"
    protected val app = if (published) "app.mellowbrowser.android" else "app.mellowbrowser.android.smoke"

    protected fun version(): Long? = try {
        runner.targetContext.packageManager.getPackageInfo(app, PackageManager.PackageInfoFlags.of(0))
            .longVersionCode
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    protected fun install(asset: String): Long {
        check(Build.HARDWARE in setOf("ranchu", "goldfish"))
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

    protected fun chooseInSheet(label: String) {
        val item = By.text(label)
        for (i in 1..5) {
            if (phone.wait(Until.hasObject(item), 1_000)) break
            find(By.scrollable(true)).scroll(Direction.DOWN, .7f)
        }
        find(item).click()
        phone.waitForIdle()
    }

    protected fun find(selector: BySelector, timeout: Long = 25_000): UiObject2 =
        checkNotNull(phone.wait(Until.findObject(selector), timeout)) { "Missing $selector" }
}
