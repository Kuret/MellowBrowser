package app.mellowbrowser.upgrade

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserRoleApkTest : BrowserApkTest() {
    @Test fun changingTheBrowserRequiresAnExplicitChoice() {
        // Only change the role on a fresh, disposable managed device.
        check(Build.HARDWARE in setOf("ranchu", "goldfish") && version() == null)
        install("previous.apk")
        val context = runner.targetContext
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE)
        val packages = context.packageManager
        fun current() = web.resolveActivity(packages)?.packageName
        val original = checkNotNull(current())
        check(original != app)
        val previous = packages.getApplicationInfo(original, PackageManager.ApplicationInfoFlags.of(0))
        context.startActivity(checkNotNull(context.packageManager.getLaunchIntentForPackage(app))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val choose = By.text(Pattern.compile("Set as default", Pattern.CASE_INSENSITIVE))
        fun openChooser() {
            find(By.desc("Menu")).click()
            chooseInSheet("Default browser")
            find(choose)
            check(phone.currentPackageName != app)
        }
        openChooser()
        phone.pressBack()
        find(By.text("Choose in Android settings"))
        check(current() == original)
        find(By.desc("Dismiss")).click()
        openChooser()
        find(By.text("Mellow Browser")).click()
        find(choose).click()
        find(By.text("Default browser"))
        check(phone.wait(Until.gone(By.text("Set Mellow Browser as default")), 5_000))
        check(current() == app)
        find(By.text("Default browser")).click()
        find(By.text("Browser app")).click()
        check(phone.currentPackageName != app)
        find(By.text(packages.getApplicationLabel(previous).toString())).click()
        phone.waitForIdle()
        for (i in 1..3) {
            if (phone.currentPackageName == app) break
            phone.pressBack()
            phone.waitForIdle()
        }
        check(current() == original)
        find(By.text("Choose in Android settings"))
        check(phone.currentPackageName == app)
    }
}
