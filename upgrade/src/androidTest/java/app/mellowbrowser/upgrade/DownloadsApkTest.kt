package app.mellowbrowser.upgrade

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import app.mellowbrowser.android.TestSite
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadsApkTest : BrowserApkTest() {
    @Test fun saveFromGlanceWithOrWithoutNotificationPermission() {
        check(Build.HARDWARE in setOf("ranchu", "goldfish") && version() == null)
        install("previous.apk")
        val deny = InstrumentationRegistry.getArguments().getString("denyNotifications") == "true"
        val finish = CountDownLatch(1)
        val save = By.text(Pattern.compile("Save", Pattern.CASE_INSENSITIVE))
        val report = ByteArray(256 * 1024)
        val generated = "local export"
        fun expectSaved(bytes: Int) {
            val size = Formatter.formatShortFileSize(runner.targetContext, bytes.toLong())
            find(By.textStartsWith("Saved · $size"))
        }
        fun tapLink(label: String) {
            find(By.text(label))
            phone.waitForIdle()
            runner.uiAutomation.clearCache()
            find(By.text(label)).click()
        }
        TestSite(mime = "application/octet-stream", binary = { report },
            halfway = { check(finish.await(90, TimeUnit.SECONDS)) }) { "" }.use { files ->
            TestSite { path ->
                val link = if (path == "/preview") """
                    <a href="${files.origin}/report.bin">Download report</a>
                    <a id="local" download="export.bin">Download export</a>
                    <script>
                      const file = new Blob(["$generated"], {type: "application/octet-stream"});
                      document.getElementById("local").href = URL.createObjectURL(file);
                    </script>"""
                    else """<a href="/preview">Reports</a>"""
                // Gecko reports virtual link bounds relative to its view inside Glance.
                // Side-by-side links keep both tap targets clear of the preview header.
                """<meta name="viewport" content="width=device-width">
                    <style>body { display:flex }
                    a { flex:1;display:grid;place-items:center;height:86vh;font-size:20px;text-align:center }</style>$link"""
            }.use { site ->
                try {
                    runner.targetContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site.origin + "/home"))
                        .setPackage(app).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    find(By.text("Reports"), 80_000)
                    phone.waitForIdle()
                    runner.uiAutomation.clearCache()
                    find(By.text("Reports")).click(1_200L)
                    find(By.text("Open in Glance")).click()
                    tapLink("Download report")
                    find(By.text("Save as…")).click()
                    val action = if (deny) "deny" else "allow"
                    find(By.res(Pattern.compile(".*:id/permission_${action}_button"))).click()
                    find(save).click()
                    find(By.desc("Cancel download"))
                    if (deny) {
                        find(By.text("Download notifications")).click()
                        find(By.pkg("com.android.settings").textContains("Mellow Browser"))
                        phone.pressBack()
                        find(By.desc("Cancel download"))
                    } else {
                        phone.pressBack()
                        find(By.desc("Close Glance"))
                        check(phone.pressHome())
                        phone.waitForIdle()
                        check(phone.openNotification())
                        find(By.text("50%"), 8_000)
                        find(By.text("Downloading file"), 8_000).click()
                        find(By.desc("Cancel download"))
                    }
                    phone.pressBack()
                    find(By.desc("Close Glance"))
                    tapLink("Download export")
                    find(By.text("Save as…")).click()
                    // Finish or cancel a second save while the first is still in flight.
                    val export = find(save)
                    if (deny) {
                        export.click()
                        expectSaved(generated.toByteArray().size)
                    }
                    phone.pressBack()
                    find(By.desc("Close Glance")).click()
                    find(By.desc("Menu")).click()
                    chooseInSheet("Downloads")
                    find(By.desc("Cancel download"))
                    finish.countDown()
                    expectSaved(report.size)
                } finally {
                    finish.countDown()
                }
            }
        }
    }
}
