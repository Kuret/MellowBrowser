package app.mellowbrowser.upgrade

import android.content.Intent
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
        fun current() = web.resolveActivity(context.packageManager)?.packageName
        val original = current()
        check(original != app)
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
        find(By.text("Browser app"))
        check(phone.currentPackageName != app)
    }
}
