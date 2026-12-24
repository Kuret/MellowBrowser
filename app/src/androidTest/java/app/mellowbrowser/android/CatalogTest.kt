package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import app.mellowbrowser.core.AddonCatalog
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @LargeTest
    @Test fun browseSearchInspectAndInstallFromMozilla() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val model = ui.activity.model
        val addons = model.addons
        val catalog = model.catalog
        val prefs = model.prefs
        ui.waitUntil(20_000) { model.ready && !addons.busy }
        fun tap(name: String) { ui.onNodeWithText(name).performScrollTo().performClick() }
        try {
            ui.runOnIdle { model.panel = Panel.Extensions }
            tap("Browse Android extensions")
            ui.waitUntil(40_000) { catalog.results != null || catalog.error }
            assertFalse(catalog.error)
            assertTrue(catalog.results!!.entries.isNotEmpty())
            tap("Next")
            ui.waitUntil(40_000) { catalog.number == 2 || catalog.error }
            assertFalse(catalog.error)
            val field = ui.onNode(hasSetTextAction() and hasText("Extension name"))
            field.performScrollTo().performTextInput("ublock origin")
            tap("Search Mozilla Add-ons")
            ui.waitUntil(40_000) { catalog.number == 1 || catalog.error }
            assertFalse(catalog.error)
            val listing = catalog.results!!.entries.first { it.id == AddonCatalog.UBLOCK }
            assertTrue(listing.permissions.contains("tabs"))
            assertTrue(listing.authors.isNotEmpty())
            ui.onAllNodesWithText(listing.name)[0].performScrollTo().performClick()
            ui.runOnIdle { assertEquals(listing.id, (model.panel as Panel.AddonDetails).item.id) }
            ui.onNodeWithText(listing.authors.joinToString()).assertIsDisplayed()
            tap("Install extension")
            ui.waitUntil(40_000) { addons.prompt != null || addons.error }
            assertFalse(addons.error)
            tap("Allow")
            ui.waitUntil(30_000) { !addons.busy }
            ui.onNodeWithText(listing.name).assertIsDisplayed()
            ui.runOnIdle {
                val extension = addons.installed.single { it.id == listing.id }
                assertEquals(listing.version, extension.metaData.version)
                assertFalse(extension.isBuiltIn)
                assertTrue(extension.metaData.enabled)
            }
            ui.waitUntil(5_000) { listing.id in addons.buttons }
            tap("Sidebar shortcuts")
            tap(listing.name)
            ui.runOnIdle {
                assertTrue(model.prefs.extensionShortcuts!!.isEmpty())
                assertTrue(addons.installed.single { it.id == listing.id }.metaData.enabled)
                model.dismiss()
                model.drawer = true
            }
            ui.onAllNodesWithContentDescription(listing.name).assertCountEquals(0)
            ui.runOnIdle { model.drawer = false; model.panel = Panel.Extensions }
            ui.onNodeWithContentDescription("Open ${listing.name}").assertIsDisplayed()
            tap("Sidebar shortcuts")
            tap("Show all in the default order")
            ui.runOnIdle { model.dismiss(); model.drawer = true }
            ui.onNodeWithContentDescription(listing.name).assertIsDisplayed()
        } finally {
            ui.runOnIdle {
                addons.prompt?.answer?.invoke(false)
                addons.installed.firstOrNull { it.id == AddonCatalog.UBLOCK }?.let { addons.remove(it) }
                model.dismiss()
                model.configure(prefs)
            }
            ui.waitUntil(30_000) { !addons.busy }
        }
    }
}
