package app.mellowbrowser.android

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LinkRoutingTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun rememberATargetCheckItAndForgetIt() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>${it.drop(1)}</title>" }.use { site ->
            try {
                ui.runOnIdle {
                    model.change(original.createSpace("Clients", null))
                    model.incoming(site.origin + "/one")
                }
                ui.onNodeWithText("Remember for this site").performClick()
                ui.onNodeWithText("Clients").performClick()
                ui.runOnIdle {
                    assertNull(model.panel)
                    assertEquals("Clients", model.sidebar.space.label)
                    model.select(original.current)
                    model.incoming(site.origin + "/two")
                    assertNull(model.panel)
                    assertEquals(2, model.sidebar.normal.size)
                    assertEquals("Clients", model.sidebar.space.label)
                    model.panel = Panel.Site
                }
                ui.onNodeWithText("Matched 127.0.0.1 → Clients").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("Open somewhere else").performScrollTo().performClick()
                ui.onNodeWithText("Home").performClick()
                ui.runOnIdle {
                    assertEquals("Home", model.sidebar.space.label)
                    model.panel = Panel.Rules
                }
                ui.onNode(hasSetTextAction() and hasText("Test a link")).performTextInput(site.origin)
                ui.onNodeWithText("Check destination").performClick()
                ui.onNodeWithText("127.0.0.1 → Clients").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("127.0.0.1").performScrollTo().performClick()
                ui.onNodeWithText("Open in Glance").performScrollTo().performClick()
                ui.onNodeWithText("Save rule").performScrollTo().performClick()
                ui.runOnIdle { model.incoming(site.origin + "/preview") }
                ui.waitUntil(10_000) { model.pool.preview != null }
                ui.runOnIdle { model.glances.clear(); model.panel = Panel.Rules }
                ui.onNodeWithText("127.0.0.1").performScrollTo().performClick()
                ui.onNodeWithText("Forget rule").performScrollTo().performClick()
                ui.runOnIdle { assertNull(model.profile.rule(site.origin)) }
            } finally {
                ui.runOnIdle {
                    model.glances.clear(); model.dismiss(); model.forgetRule("127.0.0.1")
                    model.change(original); model.forget()
                }
            }
        }
    }

    @Test fun viewShareScanAndWebTapsFollowTheSameFolderRule() {
        val browser = ui.activity
        val model = browser.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { "<title>${it.drop(1)}</title>" }.use { target ->
            TestSite {
                """
                <meta name="viewport" content="width=device-width">
                <a id="open" href="${target.origin}/clicked" style="position:fixed;inset:0">Go</a>
                <script>
                // Wait for a stable hit target. GeckoView can first acquire focus on ACTION_DOWN.
                let visibleSince = null;
                function ready(now) {
                  const link = document.getElementById("open");
                  const hit = document.elementFromPoint(innerWidth / 2, innerHeight / 2);
                  if (document.hidden || hit !== link) visibleSince = null;
                  else if (visibleSince === null) visibleSince = now;
                  else if (now - visibleSince >= 350) { document.title = "Tap"; return; }
                  requestAnimationFrame(ready);
                }
                requestAnimationFrame(ready);
                </script>
                """
            }.use { start ->
                val work = original.createSpace("Work", null, "builtin-3").addFolder("Research")
                val folder = work.pins().first().item.id
                val home = original.current
                try {
                    ui.runOnIdle {
                        model.change(work.switch(home))
                        model.setRule(LinkRule("127.0.0.1", false, Destination.folder(folder)))
                        model.receive(Intent(Intent.ACTION_VIEW, Uri.parse(target.origin + "/first")))
                        assertEquals(folder, model.sidebar.active!!.folder)
                        model.select(home)
                        model.receive(Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, target.origin + "/sent"))
                        assertEquals(folder, model.sidebar.active!!.folder)
                        model.select(home)
                        model.panel = Panel.Scanned(target.origin + "/scanned")
                    }
                    ui.onNodeWithText("Open link").performClick()
                    ui.runOnIdle {
                        assertEquals(folder, model.sidebar.active!!.folder)
                        model.select(home)
                        model.open(start.origin.replace("127.0.0.1", "localhost") + "/start")
                    }
                    ui.waitUntil(15_000) {
                        ui.runOnUiThread {
                            browser.hasWindowFocus() && model.pool.active?.let {
                                it.progress == 100 && it.page.title == "Tap" && it.firstPaintMs >= 0
                            } == true
                        }
                    }
                    tapWebPage()
                    ui.waitUntil(15_000) { model.pool.active?.page?.title == "clicked" }
                    ui.runOnIdle {
                        assertEquals(folder, model.sidebar.active!!.folder)
                        assertEquals(work.current, model.sidebar.current)
                        assertEquals("builtin-3", model.pool.active?.container)
                        assertEquals(4, model.sidebar.items.values.count { it.folder == folder })
                        assertEquals("127.0.0.1", model.routing.source(model.pool.active!!.id)?.domain)
                        model.routing.incoming(target.origin + "/once", false, Destination.space(home))
                        assertEquals(home, model.sidebar.current)
                        assertEquals(folder, model.profile.routes["127.0.0.1"]!!.destination.id)
                        model.change(original)
                        model.incoming(target.origin + "/stale")
                        val stale = model.panel as Panel.PickSpace
                        assertEquals(LinkReason.MISSING, stale.decision!!.reason)
                        model.pickSpace(stale, home)
                        model.pickSpace(stale, home)
                        assertNull(model.panel)
                        assertEquals(1, model.sidebar.normal.size)
                    }
                } finally {
                    ui.runOnIdle {
                        model.dismiss()
                        model.forgetRule("127.0.0.1")
                        model.change(original)
                        model.forget()
                    }
                }
            }
        }
    }
}
