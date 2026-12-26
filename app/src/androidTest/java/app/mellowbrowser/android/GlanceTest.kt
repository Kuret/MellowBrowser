package app.mellowbrowser.android

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Offset
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import app.mellowbrowser.core.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GlanceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun swipeFromTitleWithAnEditingPageKeepsTheSidebarUntouched() {
        val browser = ui.activity
        val model = browser.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        TestSite {
            """<title>Writing</title><meta name="viewport" content="width=device-width">
                <textarea style="position:fixed;inset:0;width:100%;height:100%" onfocus="document.title='Editing'"></textarea>"""
        }.use { site ->
            try {
                ui.runOnIdle {
                    model.configure(model.prefs.copy(glance = GlanceOptions(returnToSource = false)))
                    model.glances.show(site.origin + "/preview", external = true)
                }
                ui.waitUntil(15_000) { model.glances.current?.page?.title == "Writing" }
                tapWebPage()
                ui.waitUntil(8000) { model.glances.current?.page?.title == "Editing" }
                ui.waitForIdle()
                val visible = ui.runOnUiThread {
                    ViewCompat.getRootWindowInsets(browser.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())
                }
                android.util.Log.i("MellowGlance", "Input focused. IME visible: $visible")
                ui.onNodeWithText("Glance").performTouchInput { swipe(center, center + Offset(0f, 355f), durationMillis = 220) }
                ui.waitUntil(5000) { model.glances.current == null }
                assertEquals(original.sidebar, model.sidebar)
            } finally {
                ui.runOnIdle { model.glances.clear(); model.dismiss(); model.configure(original.preferences) }
            }
        }
    }

    @Test fun configureBackgroundPromotionAndKeepTheSourceTabSelected() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        TestSite { "<title>Read</title>" }.use { site ->
            try {
                val tab = ui.runOnIdle {
                    model.open(site.origin + "/source")
                    model.panel = Panel.GlanceSettings
                    model.sidebar.active!!
                }
                ui.onNodeWithText("Open in the background").performScrollTo().performClick()
                ui.onNodeWithText("Links to other sites").performScrollTo().performClick()
                ui.runOnIdle {
                    model.dismiss()
                    assertEquals(GlanceAction.BACKGROUND, model.prefs.glance.action)
                    model.routing.tapped(model.pool.active!!, site.origin.replace("127.0.0.1", "localhost") + "/other")
                    assertNotNull(model.glances.current)
                }
                ui.waitUntil(12_000) { model.glances.current?.page?.title == "Read" }
                ui.onNodeWithText("Background tab").performClick()
                ui.runOnIdle {
                    assertNull(model.glances.current)
                    assertEquals(tab.id, model.sidebar.active!!.id)
                    assertTrue(model.sidebar.normal.any { it.url.endsWith("/other") })
                }
            } finally {
                ui.runOnIdle {
                    model.glances.clear(); model.dismiss(); model.change(original.sidebar)
                    model.configure(original.preferences); model.forget()
                }
            }
        }
    }

    @Test fun queuedIncomingLinksAreIsolatedAndPromotedOnlyOnce() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val work = original.sidebar.createSpace("Work", "🚋", "builtin-2").addFolder("Read later")
        val folder = work.pins().first().item
        val before = work.switch(original.sidebar.current)
        TestSite { path ->
            """<script>
            document.title = document.cookie.includes('preview=1') ? 'Leaked' : '$path';
            document.cookie = 'preview=1;path=/;SameSite=Lax';
            </script>"""
        }.use { site ->
            try {
                ui.runOnIdle {
                    model.configure(original.preferences.copy(glanceFirst = true))
                    model.change(before)
                    for (path in listOf("/first", "/second")) {
                        model.receive(Intent(Intent.ACTION_VIEW, Uri.parse(site.origin + path)))
                    }
                }
                val first = checkNotNull(model.glances.current)
                ui.waitUntil(15_000) { first.page.title == "/first" && first.progress == 100 }
                ui.runOnIdle {
                    assertTrue(first.session.settings.usePrivateMode)
                    assertFalse(first.persist)
                    assertEquals(1, model.glances.pending)
                    assertFalse(model.profile.encode().contains(site.origin))
                    assertFalse(model.glances.close(first))
                    assertFalse(model.glances.close(first))
                    assertNull(model.glances.promote(first, work.current, folder.id))
                }
                val next = checkNotNull(model.glances.current)
                ui.waitUntil(15_000) { next.page.title == "/second" && next.progress == 100 }
                ui.runOnIdle {
                    assertFalse(first.session.isOpen)
                    assertFalse(model.profile.encode().contains(site.origin))
                    assertEquals(before, model.sidebar)
                    assertNull(model.glances.promote(next, work.current, "stale"))
                    assertSame(next, model.glances.current)
                }
                ui.onNodeWithText("Open in…").performClick()
                ui.onNodeWithContentDescription("Folders in Work").performClick()
                ui.onNodeWithText("Read later").performClick()
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "/second" }
                ui.runOnIdle {
                    assertNull(model.glances.current)
                    assertNull(model.glances.promote(next, work.current))
                    assertEquals(work.current, model.sidebar.current)
                    assertEquals(folder.id, model.sidebar.active!!.folder)
                    assertEquals("builtin-2", model.pool.active!!.container)
                    assertEquals(1, model.sidebar.items.values.count { it.url.startsWith(site.origin) })
                    assertFalse(model.pool.active!!.session.settings.usePrivateMode)
                    assertFalse(model.profile.encode().contains(site.origin + "/first"))
                    assertEquals(original.closed, model.profile.closed)
                }
            } finally {
                ui.runOnIdle {
                    model.glances.clear()
                    model.change(original.sidebar)
                    model.configure(original.preferences)
                    model.forget()
                }
            }
        }
    }

    @Test fun privateActionOpensOnlyTheCurrentLinkAndKeepsTheRestInRegularTabs() {
        val browser = ui.activity
        val model = browser.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.profile
        val requests = CopyOnWriteArrayList<String>()
        val key = "test" + System.nanoTime()
        TestSite(inspect = { path, _ -> requests.add(path) }) { path ->
            """<script>
            document.title = document.cookie.includes('$key=1') ? 'Leaked' : '$path';
            document.cookie = '$key=1;path=/;SameSite=Lax';
            </script>"""
        }.use { site ->
            try {
                ui.runOnIdle {
                    model.configure(original.preferences.copy(glanceFirst = true, glance = GlanceOptions(
                        action = GlanceAction.BACKGROUND, returnToSource = true)))
                }
                val context = browser.applicationContext
                fun send(intent: Intent) {
                    context.startActivity(intent.setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                send(Intent(Intent.ACTION_VIEW, Uri.parse(site.origin + "/first")).addCategory(Intent.CATEGORY_BROWSABLE))
                ui.waitUntil(15_000) { model.glances.current?.page?.title == "/first" }
                val preview = checkNotNull(model.glances.current)
                send(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, site.origin + "/second"))
                ui.waitUntil(10_000) { model.glances.pending == 1 }
                send(Intent(Intent.ACTION_VIEW, Uri.parse(site.origin + "/third")))
                ui.waitUntil(15_000) {
                    ui.runOnUiThread { model.glances.pending == 2 && preview.progress == 100 && browser.hasWindowFocus() }
                }
                ui.onNodeWithText("Background tab").assertIsDisplayed()
                ui.onNodeWithText("Open in…").assertIsDisplayed()
                ui.onNodeWithText("Open in private tab").performTouchInput { click() }
                ui.waitUntil(15_000) { model.pool.active?.let { it.page.title == "/first" && it.progress == 100 } == true }
                ui.runOnIdle {
                    assertTrue(model.privateMode)
                    assertFalse(preview.session.isOpen)
                    assertNull(model.glances.current)
                    assertEquals(0, model.glances.pending)
                    assertEquals(1, model.privateCount)
                    assertTrue(model.profile.history.isEmpty())
                    assertEquals(2, requests.count { it == "/first" })
                    assertFalse("/second" in requests || "/third" in requests)
                    model.glances.show(site.origin + "/private")
                    model.glances.show(site.origin + "/private-waiting")
                }
                ui.waitUntil(15_000) { model.glances.current?.page?.title == "/private" }
                ui.onNodeWithText("Open in private tab").assertDoesNotExist()
                ui.onNodeWithText("Regular tabs").performClick()
                ui.waitUntil(15_000) { model.glances.current?.page?.title == "/second" }
                ui.runOnIdle {
                    val second = checkNotNull(model.glances.current)
                    assertEquals(1, model.glances.pending)
                    model.glances.openPrivate(preview)
                    assertSame(second, model.glances.current)
                    assertFalse(model.privateMode)
                    assertFalse(model.glances.close(second))
                }
                ui.waitUntil(15_000) { model.glances.current?.page?.title == "/third" }
                ui.runOnIdle {
                    assertFalse(model.glances.close(checkNotNull(model.glances.current)))
                    assertEquals(original.sidebar, model.sidebar)
                    assertEquals(original.history, model.profile.history)
                    assertFalse("/private-waiting" in requests)
                    assertFalse(model.profile.encode().contains(site.origin))
                }
            } finally {
                ui.runOnIdle {
                    model.closePrivate()
                    model.glances.clear()
                    model.configure(original.preferences)
                    model.change(original.sidebar)
                }
            }
        }
    }

    @Test fun closingAnInternalPreviewKeepsTheOriginalTab() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { path -> "<title>$path</title>" }.use { site ->
            try {
                ui.runOnIdle { model.open(site.origin + "/start") }
                ui.waitUntil(15_000) { model.pool.active?.page?.title == "/start" }
                val tab = model.pool.active
                ui.runOnIdle { model.linkMenu(site.origin + "/preview") }
                ui.onNodeWithText("Open in Glance").performClick()
                ui.waitUntil(15_000) { model.glances.current?.page?.title == "/preview" }
                ui.onNodeWithContentDescription("Close Glance").performClick()
                ui.runOnIdle {
                    assertNull(model.glances.current)
                    assertSame(tab, model.pool.active)
                    assertFalse(model.profile.encode().contains("/preview"))
                }
            } finally {
                ui.runOnIdle { model.glances.clear(); model.dismiss(); model.change(original); model.forget() }
            }
        }
    }
}
