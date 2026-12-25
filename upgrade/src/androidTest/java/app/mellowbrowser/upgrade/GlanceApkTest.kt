package app.mellowbrowser.upgrade

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import app.mellowbrowser.android.TestSite
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GlanceApkTest : BrowserApkTest() {
    @Test fun privateActionKeepsHttpOnlySignInsSeparate() {
        check(Build.HARDWARE in setOf("ranchu", "goldfish") && version() == null)
        install("previous.apk")
        val cookies = CopyOnWriteArrayList<Pair<String, String>>()
        TestSite(
            inspect = { path, headers ->
                val cookie = headers.firstOrNull { it.startsWith("Cookie:", ignoreCase = true) }
                cookies += path to cookie?.substringAfter(':')?.trim().orEmpty()
            },
            setCookie = { path ->
                when (path) {
                    // A reclaimed background tab must keep its login on a reload.
                    "/account" -> "regular".takeIf { cookies.count { it.first == path } == 1 }
                    "/preview" -> "preview"
                    "/signin" -> "private"
                    else -> null
                }?.let { "session=$it; Path=/; HttpOnly; SameSite=Lax" }
            },
        ) { path ->
            val body = when (path) {
                "/account" -> """<a href="/preview">Reading list</a><a href="/check">Account settings</a>"""
                "/preview" -> """<a href="/article">Read full article</a>"""
                "/article" -> """<a href="/signin">Sign in to save</a>"""
                "/signin" -> "Article saved"
                else -> "Your account"
            }
            """<meta name="viewport" content="width=device-width"><title>Library</title>
               <style>body { margin:0 }
               a { display:grid; place-items:center; font-size:20px; height:45vh }
               a:only-child { height:90vh }</style>$body"""
        }.use { site ->
            runner.targetContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site.origin + "/account"))
                .setClassName(app, "app.mellowbrowser.android.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            for (count in 1..2) {
                val list = find(By.text("Reading list"), 45_000)
                phone.waitForIdle()
                list.click(1_200L) // Hold the link until Gecko opens its context menu.
                find(By.text("Open in Glance"), 8_000).click()
                val article = find(By.text("Read full article"))
                phone.waitForIdle()
                article.click()
                find(By.text("Sign in to save"))
                find(By.text("Open in private tab")).click()
                find(By.text("Private · $count"))
                check(phone.wait(Until.gone(By.desc("Close Glance")), 5_000))
                val signIn = find(By.text("Sign in to save"))
                if (count == 1) {
                    signIn.click()
                    find(By.text("Article saved"))
                }
                find(By.text("Regular tabs")).click()
                check(phone.wait(Until.gone(By.text("Regular tabs")), 5_000))
            }
            find(By.text("Account settings")).click()
            find(By.text("Your account"))
            fun sent(path: String) = cookies.filter { it.first == path }.map { it.second }
            assertEquals("", sent("/account").first())
            assertTrue(sent("/account").drop(1).all { it == "session=regular" })
            assertEquals(listOf("", ""), sent("/preview"))
            assertEquals(listOf("session=preview", "", "session=preview", "session=private"), sent("/article"))
            assertEquals(listOf("session=regular"), sent("/check"))
            android.util.Log.i("MellowGlance", "regularReloads=${sent("/account").size - 1}")
        }
    }
}
