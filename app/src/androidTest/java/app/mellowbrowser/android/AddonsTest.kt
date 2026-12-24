package app.mellowbrowser.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession

@RunWith(AndroidJUnit4::class)
class AddonsTest {
    @androidx.test.filters.LargeTest
    @Test fun installsAndRemovesSignedAndroidExtension() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
        runBlocking(Dispatchers.Main) {
            val addons = Addons(app.runtime, this)
            val ubo = "uBlock0@raymondhill.net"
            val page = GeckoSession()
            page.open(app.runtime)
            page.loadUri("https://example.com/")
            page.setActive(true)
            app.runtime.webExtensionController.setTabActive(page, true)
            try {
                withTimeout(60_000) {
                    while (addons.busy) delay(100)
                    addons.install("ublock-origin")
                    while (addons.prompt == null && addons.busy) delay(100)
                    val prompt = checkNotNull(addons.prompt) { "No permission request" }
                    assertTrue(prompt.name.contains("uBlock"))
                    assertTrue(prompt.permissions.isNotEmpty())
                    prompt.answer(true)
                    while (addons.busy) delay(100)
                    val extension = addons.installed.single { it.id == ubo }
                    assertTrue(extension.metaData.enabled)
                    while (addons.buttons[ubo] == null) delay(100)
                    addons.buttons.getValue(ubo).click()
                    while (addons.popup == null) delay(100)
                    assertTrue(addons.popup!!.session.isOpen)
                    addons.closePopup()
                    assertTrue(addons.recovery(true))
                    while (addons.busy) delay(100)
                    assertFalse(addons.installed.single { it.id == ubo }.metaData.enabled)
                    assertTrue(addons.recovery(false))
                    while (addons.busy) delay(100)
                    assertTrue(addons.installed.single { it.id == ubo }.metaData.enabled)
                    addons.setEnabled(extension, false)
                    while (addons.busy) delay(100)
                    val disabled = addons.installed.single { it.id == ubo }
                    assertFalse(disabled.metaData.enabled)
                    addons.remove(disabled)
                    while (addons.busy) delay(100)
                    assertTrue(addons.installed.none { it.id == ubo })
                }
            } finally {
                addons.close()
                page.close()
            }
        }
    }
}
