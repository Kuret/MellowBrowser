package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PopupPrompt
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebResponse

@RunWith(AndroidJUnit4::class)
class TemporaryContainerTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val model get() = ui.activity.model
    private val key = "test" + System.nanoTime()
    private lateinit var original: Profile

    @Before fun init() {
        val browser = model
        ui.waitUntil(20_000) { browser.ready }
        original = model.profile
    }

    @After fun reset() {
        ui.runOnIdle {
            model.closePrivate()
            model.glances.clear()
            model.change(original.sidebar)
            model.configure(original.preferences)
            model.forget()
        }
    }

    private fun fixture(path: String) = """
        <script>
        const cookie = (document.cookie.split('; ').find(x => x.startsWith('$key=')) || '=empty').split('=')[1];
        const local = localStorage.getItem('$key') || 'empty';
        document.title = '$path ' + cookie + ' ' + local;
        if ('$path'.startsWith('/set')) {
            document.cookie = '$key=' + '$path'.slice(4) + ';path=/;SameSite=Lax';
            localStorage.setItem('$key', '$path'.slice(4));
        }
        if ('$path' === '/setParent' && cookie === 'empty') setTimeout(() => window.open('/popup', '_blank'), 500);
        </script>
    """

    private fun loaded(title: String): LiveTab {
        val browser = model
        try {
            ui.waitUntil(15_000) {
                val tab = browser.pool.active
                tab?.progress == 100 && tab.page.title == title
            }
        } catch (e: ComposeTimeoutException) {
            val tab = browser.pool.active
            throw AssertionError("Expected $title, got ${tab?.page}, failed=${tab?.failed}, temp=${tab?.temporary != null}", e)
        }
        return browser.pool.active!!
    }

    /** Reopen the exact retired context, not merely a different randomly named partition. */
    private fun assertEmpty(id: String, url: String, privateMode: Boolean = false) {
        val runtime = (ui.activity.application as MellowBrowser).runtime
        val title = AtomicReference<String>()
        val page = ui.runOnIdle {
            GeckoSession(GeckoSessionSettings.Builder().contextId(id).usePrivateMode(privateMode).build()).also {
                it.contentDelegate = object : GeckoSession.ContentDelegate {
                    override fun onTitleChange(session: GeckoSession, value: String?) { title.set(value) }
                }
                it.open(runtime)
                it.loadUri(url + "/cleared")
            }
        }
        try {
            ui.waitUntil(12_000) { title.get()?.startsWith("/cleared ") == true }
            assertEquals("/cleared empty empty", title.get())
        } finally { ui.runOnIdle { page.close() } }
    }

    @Test fun closingGlanceWhileChoosingAFileClearsItsCookiesAndStorage() {
        val browser = model
        TestSite(page = ::fixture).use { site ->
            val preview = ui.runOnIdle {
                browser.glances.show(site.origin + "/setGlance")
                checkNotNull(browser.glances.current)
            }
            ui.waitUntil(15_000) { preview.progress == 100 && preview.page.title == "/setGlance empty empty" }
            ui.runOnIdle { preview.session.loadUri(site.origin + "/article") }
            ui.waitUntil(15_000) { preview.page.title == "/article Glance Glance" }
            val context = checkNotNull(preview.session.settings.contextId)
            try {
                ui.runOnIdle {
                    val response = WebResponse.Builder(site.origin + "/report.bin").body(byteArrayOf(1).inputStream()).build()
                    browser.download(response)
                    assertTrue(browser.documents.begin(DocumentRequest.Download(response)))
                    browser.glances.close(preview)
                    val session = checkNotNull(browser.downloads.downloadSession)
                    assertFalse(preview.session.isOpen)
                    assertTrue(session.isOpen && session.settings.usePrivateMode)
                    assertNotEquals(context, session.settings.contextId)
                }
                assertEmpty(context, site.origin, privateMode = true)
            } finally {
                ui.runOnIdle { browser.documents.finish(null) }
            }
            assertNull(browser.downloads.downloadSession)
            assertNull(browser.file)
        }
    }

    @Test fun openingGlancePrivatelyClearsOnlyThePreviewContext() {
        val browser = model
        val sent = CopyOnWriteArrayList<String>()
        TestSite(
            inspect = { path, headers ->
                if (path == "/article" || path == "/cleared") {
                    val cookie = headers.firstOrNull { it.startsWith("Cookie:", ignoreCase = true) }.orEmpty()
                    if ("$key-auth=" in cookie) sent.add(path)
                }
            },
            setCookie = { if (it == "/setGlance") "$key-auth=1; Path=/; HttpOnly" else null },
            page = ::fixture,
        ).use { site ->
            ui.runOnIdle { browser.open(site.origin + "/setRegular") }
            val regular = loaded("/setRegular empty empty")
            ui.runOnIdle { regular.session.loadUri(site.origin + "/article") }
            loaded("/article Regular Regular")
            ui.waitUntil(10_000) { browser.profile.history.firstOrNull()?.url == site.origin + "/article" }
            val before = browser.profile

            // A private window may already have its own sign-in for this same site.
            ui.runOnIdle { browser.privateTabs(url = site.origin + "/setPrivate") }
            val existing = loaded("/setPrivate empty empty")
            val preview = ui.runOnIdle {
                browser.regularTabs()
                browser.glances.show(site.origin + "/setGlance")
                checkNotNull(browser.glances.current)
            }
            ui.waitUntil(15_000) { preview.progress == 100 && preview.page.title == "/setGlance empty empty" }
            ui.runOnIdle { preview.session.loadUri(site.origin + "/article") }
            ui.waitUntil(15_000) { preview.back && preview.page.title == "/article Glance Glance" }
            val context = checkNotNull(preview.session.settings.contextId)

            ui.onNodeWithText("Open in private tab").assertIsDisplayed().performClick()
            val opened = loaded("/article Private Private")
            ui.runOnIdle {
                assertTrue(browser.privateMode && browser.sync.suspended)
                assertEquals(2, browser.privateCount)
                assertNull(browser.glances.current)
                assertFalse(preview.session.isOpen)
                assertNotSame(existing, opened)
                assertNotEquals(context, opened.session.settings.contextId)
                assertEquals(existing.session.settings.contextId, opened.session.settings.contextId)
                assertTrue(opened.session.settings.usePrivateMode)
                assertFalse(opened.back || opened.forward || opened.persist)
                assertTrue(opened.previous.isEmpty() && browser.profile.history.isEmpty())
            }
            assertEmpty(context, site.origin, privateMode = true)
            // Only the navigation inside Glance sent its HttpOnly cookie.
            assertEquals(listOf("/article"), sent)

            ui.onNodeWithText("Regular tabs").performClick()
            ui.runOnIdle {
                assertEquals(regular.id, browser.pool.active?.id)
                assertEquals(before.history, browser.profile.history)
                assertEquals(before.closed, browser.profile.closed)
                assertEquals(before.sidebar, browser.sidebar)
                browser.open(site.origin + "/check")
            }
            loaded("/check Regular Regular")
        }
    }

    @Test fun privateSignInSurvivesMemoryPressureBeforeAnotherGlance() {
        val browser = model
        TestSite(page = ::fixture).use { site ->
            ui.runOnIdle { browser.open(site.origin + "/setRegular") }
            loaded("/setRegular empty empty")
            ui.runOnIdle { browser.privateTabs(url = site.origin + "/setPrivate") }
            val first = loaded("/setPrivate empty empty")
            // Reopening the parked URL must not sign us back in.
            ui.runOnIdle { first.session.loadUri(site.origin + "/saved") }
            loaded("/saved Private Private")
            ui.runOnIdle {
                browser.regularTabs()
                browser.pool.trim(1)
            }
            ui.waitUntil(10_000) { ui.runOnUiThread { first.eviction?.isActive != true } }
            val preview = ui.runOnIdle {
                assertTrue(first.session.isOpen)
                assertFalse(first.onScreen)
                browser.glances.show(site.origin + "/setGlance")
                browser.glances.current!!
            }
            ui.waitUntil(15_000) { preview.page.title == "/setGlance empty empty" && preview.progress == 100 }
            ui.runOnIdle { preview.session.loadUri(site.origin + "/article") }
            ui.waitUntil(15_000) { preview.page.title == "/article Glance Glance" }
            ui.runOnIdle {
                // Even with a priority hint, Android can reclaim a parked renderer.
                first.session.close()
                first.session.contentDelegate!!.onKill(first.session)
                browser.glances.openPrivate(preview)
            }
            loaded("/article Private Private")
            ui.runOnIdle {
                assertFalse(preview.session.isOpen)
                assertFalse(first.session.isOpen)
            }
            assertEmpty(preview.id, site.origin, privateMode = true)
            ui.runOnIdle {
                browser.closePrivate()
                browser.privateTabs(url = site.origin + "/new")
            }
            loaded("/new empty empty")
        }
    }

    @Test fun editRulesThenOverrideAChoiceForOneNewTab() {
        val browser = model
        TestSite(page = ::fixture).use { site ->
            ui.runOnIdle { browser.panel = Panel.Settings }
            ui.onNodeWithText("Privacy and security").performScrollTo().performClick()
            ui.onNodeWithText("Temporary containers").performScrollTo().performClick()
            ui.onNodeWithText("Blocklist").performClick()
            ui.onNode(hasSetTextAction() and hasText("Domain")).performTextInput("127.0.0.1")
            ui.onNodeWithText("Add domain").performScrollTo().performClick()
            assertTrue(browser.prefs.containers.temporary(site.origin))
            ui.runOnIdle { browser.open(site.origin + "/setTemp") }
            loaded("/setTemp empty empty")
            ui.onNodeWithContentDescription("Temporary container").assertExists()
            ui.onNodeWithContentDescription("Site settings").performClick()
            ui.onNodeWithText("Use this space’s cookies once").performScrollTo().performClick()
            val regular = loaded("/setTemp empty empty")
            assertNull(regular.temporary)
            assertTrue(browser.prefs.containers.temporary(site.origin))
            ui.runOnIdle { browser.panel = Panel.PickSpace(site.origin + "/again") }
            ui.onNodeWithText("Temporary container").performClick()
            ui.onNode(hasText(browser.sidebar.space.label) and hasAnyAncestor(isDialog()))
                .performScrollTo().performClick()
            assertNull(loaded("/again Temp Temp").temporary)
            ui.runOnIdle { browser.panel = Panel.Containers }
            ui.onNodeWithContentDescription("Remove 127.0.0.1").performScrollTo().performClick()
            assertFalse(browser.prefs.containers.temporary(site.origin))
        }
    }

    @Test fun shareWithPopupUntilLastCloseEvenWhenUnloaded() {
        TestSite(page = ::fixture).use { site ->
            val browser = model
            ui.runOnIdle {
                browser.open(site.origin + "/setParent", storage = StorageOnce.TEMPORARY)
            }
            ui.waitUntil(15_000) {
                browser.pool.prompts.current is PopupPrompt || browser.pool.active?.page?.title?.startsWith("/popup") == true
            }
            if (browser.pool.prompts.current is PopupPrompt) ui.onNodeWithText("Allow").performClick()
            val popup = loaded("/popup Parent Parent")
            val id = popup.temporary!!.id
            val parent = browser.sidebar.normal.single { it.id != popup.id }
            ui.runOnIdle {
                assertTrue(parent.id in browser.profile.temporaryTabs && popup.id in browser.profile.temporaryTabs)
                assertFalse(browser.profile.encode().contains(id))
                assertFalse(popup.durable)
                browser.remove(popup.id)
                browser.pool.active!!.session.loadUri(site.origin + "/check")
            }
            loaded("/check Parent Parent")
            ui.runOnIdle {
                browser.pool.unloadAll()
                browser.pool.reconcile(browser.sidebar)
                val restored = browser.pool.active!!
                assertEquals(id, restored.temporary?.id)
            }
            loaded("/check Parent Parent")
            ui.runOnIdle { browser.remove(parent.id) }
            assertEmpty(id, site.origin)
            ui.runOnIdle { browser.reopen() }
            val fresh = loaded("/check empty empty")
            assertNotNull(fresh.temporary)
            assertNotEquals(id, fresh.temporary?.id)
        }
    }

    @Test fun enforceBothPoliciesOnActualHttpRedirects() {
        val delivered = CopyOnWriteArrayList<List<String>>()
        var host = ""
        var other = ""
        TestSite(redirect = {
            when (it) {
                "/into" -> "$host/isolated"
                "/out" -> "$other/normal"
                else -> null
            }
        }, inspect = { path, headers -> if (path == "/isolated") delivered += headers }, page = ::fixture).use { site ->
            host = site.origin
            other = host.replace("127.0.0.1", "localhost")
            ui.runOnIdle { model.open("$host/setOriginal") }
            loaded("/setOriginal empty empty")
            ui.runOnIdle { model.open("$other/setOther") }
            loaded("/setOther empty empty")
            for (policy in listOf(
                ContainerRules(TemporaryMode.ALLOWLIST, allowed = setOf("localhost")),
                ContainerRules(TemporaryMode.BLOCKLIST, blocked = setOf("127.0.0.1")),
            )) {
                ui.runOnIdle {
                    model.configure(model.prefs.copy(containers = policy))
                    model.incoming("$other/into")
                }
                val temporary = loaded("/isolated empty empty")
                assertNotNull(temporary.temporary)
                assertTrue(delivered.isNotEmpty())
                assertTrue(delivered.flatten().none { it.contains("$key=Original") })
                ui.runOnIdle { temporary.session.loadUri("$host/out") }
                val kept = loaded("/normal Other Other")
                assertNull(kept.temporary)
                assertEquals(temporary.id, kept.id)
                ui.runOnIdle { model.open("$host/once", storage = StorageOnce.PERSISTENT) }
                assertNull(loaded("/once Original Original").temporary)
            }
            ui.runOnIdle { model.privateTabs(url = "$other/private") }
            val privateTab = loaded("/private empty empty")
            assertTrue(privateTab.session.settings.usePrivateMode)
            assertFalse(privateTab.durable)
            assertNull(privateTab.temporary)
        }
    }

    @Test fun aPopupCannotInheritPersistentCookiesAcrossAPolicyBoundary() {
        var address = ""
        val browser = model
        val received = CopyOnWriteArrayList<List<String>>()
        TestSite(inspect = { path, headers -> if (path == "/cross") received += headers }) { path ->
            if (path == "/start") """<script>setTimeout(() => window.open('$address/cross', '_blank'), 500)</script>"""
            else fixture(path)
        }.use { site ->
            address = site.origin
            ui.runOnIdle { browser.open("$address/setOriginal") }
            loaded("/setOriginal empty empty")
            ui.runOnIdle {
                val rules = ContainerRules(TemporaryMode.BLOCKLIST, blocked = setOf("127.0.0.1"))
                browser.configure(browser.prefs.copy(containers = rules))
                browser.open(address.replace("127.0.0.1", "localhost") + "/start")
            }
            ui.waitUntil(15_000) {
                browser.pool.prompts.current is PopupPrompt || browser.pool.active?.page?.url?.endsWith("/cross") == true
            }
            if (browser.pool.prompts.current is PopupPrompt) ui.onNodeWithText("Allow").performClick()
            val popup = loaded("/cross empty empty")
            assertNotNull(popup.temporary)
            assertTrue(received.isNotEmpty())
            assertTrue(received.flatten().none { it.contains("$key=Original") })
        }
    }

    @Test fun interruptedShutdownLeavesOnlyAnOpaqueCleanupMarker() {
        TestSite(page = ::fixture).use { site ->
            ui.runOnIdle { model.open(site.origin + "/setCrash", storage = StorageOnce.TEMPORARY) }
            val id = loaded("/setCrash empty empty").temporary!!.id
            val app = ui.activity.application as MellowBrowser
            val saved = app.getSharedPreferences("temporary-contexts", android.content.Context.MODE_PRIVATE)
            assertTrue(saved.contains(id))
            assertTrue(saved.all.keys.all { it.startsWith("temporary-") })
            ui.runOnIdle {
                model.pool.unloadAll()
                TemporaryContexts(app, app.runtime.storageController::clearDataForSessionContext)
            }
            assertEmpty(id, site.origin)
        }
    }
}
