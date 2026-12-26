package app.mellowbrowser.upgrade

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import app.mellowbrowser.android.TestSite
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RefreshApkTest : BrowserApkTest() {
    @Test fun pullRefreshesThePageAndLinksStillWork() {
        check(Build.HARDWARE in setOf("ranchu", "goldfish") && version() == null)
        install("previous.apk")
        val requests = AtomicInteger()
        TestSite { path ->
            val text = when (path) {
                "/reading" -> "Reading list ${requests.incrementAndGet()}"
                "/detail" -> "Saved article"
                else -> return@TestSite ""
            }
            """<meta name="viewport" content="width=device-width"><title>Library</title>
               <style>body {margin:0;height:500vh} a {display:grid;place-items:center;height:68vh;font-size:26px}</style>
               <a href="/detail">$text</a>"""
        }.use { site ->
            runner.targetContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site.origin + "/reading"))
                .setPackage(app).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            find(By.text("Reading list 1"), 90_000)
            phone.waitForIdle()
            runner.uiAutomation.clearCache()
            val x = find(By.text("Reading list 1")).visibleCenter.x
            val h = phone.displayHeight
            check(phone.swipe(x, h / 4, x, h * 2 / 3, 60))
            val fresh = find(By.text("Reading list 2"), 30_000)
            check(requests.get() == 2)
            fresh.click()
            find(By.text("Saved article"))
            check(requests.get() == 2)
        }
    }
}
