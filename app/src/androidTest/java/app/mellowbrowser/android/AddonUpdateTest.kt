package app.mellowbrowser.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import app.mellowbrowser.core.AddonCatalog
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.mozilla.geckoview.AllowOrDeny

@RunWith(AndroidJUnit4::class)
class AddonUpdateTest {
    @LargeTest
    @Test fun upgradeSignedExtensionAndRequireAFreshDecisionForMoreAccess() =
        upgrade("privacy-badger17", "2026.8.7", "4944345/privacy_badger17-2026.8.7.xpi")

    @LargeTest
    @Test fun handleAnExtensionThatStagesUpdatesUntilRestart() =
        upgrade("ublock-origin", "1.78.0", "5440433/ublock_origin-1.78.0.xpi", canDefer = true)

    private fun upgrade(slug: String, version: String, path: String, canDefer: Boolean = false) {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
        val latest = AddonCatalog(Https, ENGINE_VERSION).lookup(slug)
        val previous = latest.copy(version = version,
            file = "https://addons.mozilla.org/firefox/downloads/file/$path")
        runBlocking(Dispatchers.Main) {
            val addons = Addons(app.runtime, this)
            val prefs = app.getSharedPreferences("extension-updates", android.content.Context.MODE_PRIVATE)
            prefs.edit().clear().commit()
            var now = 1760000000000L
            val automatic = AddonUpdates(app, addons, this) { now }
            try {
                withTimeout(100_000) {
                    while (addons.busy) delay(50)
                    addons.install(previous)
                    while (addons.prompt == null && addons.busy) delay(50)
                    checkNotNull(addons.prompt).answer(true)
                    while (addons.busy) delay(50)
                    val old = addons.installed.single { it.id == latest.id }
                    assertEquals(previous.version, old.metaData.version)

                    val permission = requireNotNull(addons.onUpdatePrompt(old, arrayOf("downloads"),
                        arrayOf("https://example.org/*"), arrayOf("browsingActivity")))
                    val prompt = checkNotNull(addons.prompt)
                    assertTrue(prompt.update)
                    assertEquals(3, prompt.permissions.size)
                    assertNull(addons.onUpdatePrompt(old, emptyArray(), emptyArray(), emptyArray()))
                    prompt.answer(false)
                    assertEquals(AllowOrDeny.DENY, permission.value())
                    val fresh = requireNotNull(addons.onUpdatePrompt(old, arrayOf("tabs"), emptyArray(), emptyArray()))
                    prompt.answer(true)
                    assertNotNull(addons.prompt)
                    checkNotNull(addons.prompt).answer(true)
                    assertEquals(AllowOrDeny.ALLOW, fresh.value())

                    automatic.configure(false)
                    automatic.foreground(true)
                    assertFalse(automatic.running)
                    automatic.configure(true)
                    yield()
                    while (automatic.running || addons.busy) {
                        addons.prompt?.let { request ->
                            assertTrue(request.update)
                            request.answer(true)
                        }
                        delay(50)
                    }
                    assertFalse("Update failed (${addons.updateIssue}) version ${addons.installed.firstOrNull()?.metaData?.version}", addons.error)
                    assertEquals(1, automatic.count)
                    assertEquals(now, automatic.checked)
                    val installed = app.runtime.webExtensionController.list().value()!!.single { it.id == latest.id }
                    if (canDefer && latest.id in addons.postponed) {
                        assertEquals(previous.version, addons.postponed[latest.id])
                    } else {
                        assertNotEquals(previous.version, installed.metaData.version)
                    }
                    now += 60_000
                    automatic.foreground(true)
                    assertFalse(automatic.running)
                    assertNotEquals(now, automatic.checked)
                    now += 86_400_000
                    automatic.foreground(true)
                    yield()
                    while (automatic.running || addons.busy) delay(50)
                    assertFalse("Update failed (${addons.updateIssue}) version ${addons.installed.firstOrNull()?.metaData?.version}", addons.error)
                    assertEquals(now, automatic.checked)
                    assertEquals(0, automatic.count)
                }
            } finally {
                automatic.foreground(false)
                addons.prompt?.answer?.invoke(false)
                withTimeoutOrNull(12_000) { while (addons.busy) delay(50) }
                addons.installed.find { it.id == latest.id }?.let { addons.remove(it) }
                withTimeoutOrNull(12_000) { while (addons.busy) delay(50) }
                addons.close()
                prefs.edit().clear().commit()
            }
        }
    }
}
