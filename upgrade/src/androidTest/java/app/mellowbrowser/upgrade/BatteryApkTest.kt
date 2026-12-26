package app.mellowbrowser.upgrade

import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import java.util.regex.Pattern
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BatteryApkTest : BrowserApkTest() {
    @Test fun onlyAnExplicitGrantChangesBatteryAccess() {
        // The system grant must stay on a disposable emulator with a fresh install.
        check(Build.HARDWARE in setOf("ranchu", "goldfish") && version() == null)
        install("previous.apk")
        val context = runner.targetContext
        val power = context.getSystemService(PowerManager::class.java)
        fun allowed() = power.isIgnoringBatteryOptimizations(app)
        fun openMenu() {
            context.startActivity(checkNotNull(context.packageManager.getLaunchIntentForPackage(app))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            find(By.desc("Menu"))
            phone.waitForIdle()
            check(phone.currentPackageName == app)
            find(By.desc("Menu")).click()
            phone.waitForIdle()
        }
        val title = "Unrestricted battery use"
        val allow = By.text(Pattern.compile("Allow", Pattern.CASE_INSENSITIVE))
        fun visitAppInfo() {
            chooseInSheet(title)
            find(By.text("App info"))
            find(By.text("Mellow Browser"))
            check(!phone.hasObject(allow))
            phone.pressBack()
            find(By.text(title))
            phone.waitForIdle()
            check(phone.currentPackageName == app)
        }
        fun request() {
            openMenu()
            chooseInSheet("Zen Sync")
            check(!allowed() && phone.currentPackageName == app)
            chooseInSheet(title)
            find(allow)
            check(phone.currentPackageName != app && !allowed())
        }
        request()
        phone.pressBack()
        find(By.text(title))
        phone.waitForIdle()
        check(!allowed() && phone.currentPackageName == app)
        visitAppInfo()
        check(!allowed())

        request()
        find(allow).click()
        val granted = By.textStartsWith("Allowed for Mellow")
        find(granted)
        check(allowed())
        if (published) {
            openMenu()
            chooseInSheet("Settings")
            chooseInSheet("Browser updates")
            find(granted)
        }
        visitAppInfo()
        find(granted)
        check(allowed())
    }
}
