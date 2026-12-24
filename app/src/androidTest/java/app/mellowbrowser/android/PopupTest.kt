package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PopupTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @LargeTest
    @Test fun actionsUseTheWholePhone() {
        checkPopup(ui, ui.activity.model, wide = false) { ui.activityRule.scenario.recreate() }
    }
}

internal fun checkPopup(ui: ComposeTestRule, model: BrowserModel, wide: Boolean, recreate: () -> Unit) {
    Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
    val addons = model.addons
    ui.waitUntil(20_000) { model.ready && !addons.busy }
    val original = model.sidebar
    val prefs = model.prefs
    val id = "uBlock0@raymondhill.net"
    TestSite { "<title>Extension test</title>" }.use { site ->
        try {
            ui.runOnIdle {
                model.open(site.origin)
                addons.install("ublock-origin")
            }
            ui.waitUntil(50_000) { addons.prompt != null || !addons.busy }
            ui.runOnIdle { checkNotNull(addons.prompt).answer(true) }
            ui.waitUntil(30_000) { !addons.busy && addons.buttons[id] != null }
            if (!wide) ui.runOnIdle { model.drawer = true }
            val button = ui.onNodeWithContentDescription("uBlock Origin", substring = true)
            val anchor = button.fetchSemanticsNode().boundsInRoot
            button.performClick()
            ui.waitUntil(20_000) { addons.popup != null }
            val session = ui.runOnIdle { addons.popup!!.session.also { assertTrue(it.isOpen) } }
            val window = ui.onRoot().fetchSemanticsNode().boundsInRoot
            val node = ui.onNodeWithContentDescription("Extension popup")
            val bounds = node.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            if (wide) {
                assertTrue(bounds.width < window.width * .7)
                assertTrue(bounds.right <= anchor.left)
                ui.runOnIdle { model.configure(prefs.copy(rightSide = false)) }
                ui.waitForIdle()
                assertTrue(node.fetchSemanticsNode().boundsInRoot.left < bounds.left)
            } else assertTrue(bounds.width > window.width * .9)
            recreate()
            node.assertIsDisplayed()
            ui.runOnIdle { assertSame(session, addons.popup?.session); assertTrue(session.isOpen) }
            ui.onNodeWithContentDescription("Close").performClick()
            ui.runOnIdle { assertNull(addons.popup); assertFalse(session.isOpen) }
        } finally {
            ui.runOnIdle {
                addons.closePopup()
                addons.prompt?.answer?.invoke(false)
                model.dismiss()
                model.configure(prefs)
                model.change(original)
                model.forget()
            }
            // Recreating the activity can start a foreground update. Gecko must
            // finish it before removal, or uBlock will affect later navigation tests.
            ui.waitUntil(30_000) { !model.addonUpdates.running && !addons.busy }
            ui.runOnIdle { addons.installed.find { it.id == id }?.let { addons.remove(it) } }
            ui.waitUntil(30_000) { !addons.busy }
            ui.runOnIdle { assertTrue(addons.installed.none { it.id == id }) }
        }
    }
}
