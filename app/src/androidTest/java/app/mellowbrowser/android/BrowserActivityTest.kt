package app.mellowbrowser.android

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserActivityTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @androidx.test.filters.LargeTest
    @Test fun browsePinSwitchSpacesAndReturn() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        try {
            ui.onNodeWithContentDescription("New Tab").performClick()
            val address = ui.onNodeWithContentDescription("Search or enter address")
            address.assertIsFocused()
            address.performTextInput("example.com")
            address.performImeAction()
            ui.waitUntil(30_000) { model.pool.active?.let { it.failed || (it.progress == 100 && it.page.title == "Example Domain") } == true }
            ui.runOnIdle {
                assertFalse("Failed to load example.com", model.pool.active!!.failed)
                assertEquals("Example Domain", model.pool.active!!.page.title)
            }
            ui.onNodeWithContentDescription("Menu").performClick()
            ui.onNodeWithText("Pin to space").performClick()
            ui.onNodeWithContentDescription("Show sidebar").performClick()
            ui.onNodeWithText("Example Domain").assertIsSelected()
            ui.onNodeWithContentDescription("New space").performClick()
            ui.onNode(hasSetTextAction() and hasText("Space name")).performTextInput("Travel")
            ui.onNodeWithText("Create space").performClick()
            ui.onNodeWithContentDescription("Travel").assertIsSelected()
            ui.onNodeWithContentDescription("Home").performClick()
            ui.onNodeWithText("Example Domain").performClick()
            ui.onNodeWithContentDescription("Show sidebar").assertIsDisplayed()
            ui.runOnIdle {
                assertEquals("Home", model.sidebar.space.label)
                assertTrue(model.sidebar.active!!.pinned)
                assertTrue(model.pool.active!!.session.isOpen)
            }
            ui.activityRule.scenario.recreate()
            ui.runOnIdle { assertTrue(model.pool.active!!.session.isOpen) }
            ui.onNodeWithContentDescription("Address").performClick()
            ui.onNodeWithContentDescription("Search or enter address").assertIsFocused()
        } finally {
            ui.runOnIdle {
                model.dismiss()
                model.change(original)
                model.forget()
            }
        }
    }

    @androidx.test.filters.LargeTest
    @Test fun mozillasSignInPageNegotiatesTheWebChannel() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        ui.onNodeWithContentDescription("Menu").performClick()
        ui.onNodeWithText("Zen Sync").performScrollTo().performClick()
        ui.onNodeWithText("Sign in with Mozilla").performScrollTo().performClick()
        try {
            ui.waitUntil(35_000) {
                model.sync.signingIn?.webChannelReady == true || model.sync.problem != null
            }
            ui.runOnIdle {
                assertTrue(model.sync.signingIn!!.webChannelReady)
                assertFalse(model.sync.connected)
            }
        } finally {
            ui.runOnIdle { model.sync.cancelLogin() }
        }
    }

    @Test fun selectingASpaceDismissesRepeatedIdenticalLinkRequests() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        try {
            ui.runOnIdle { model.change(original.createSpace("Open here", "📂")) }
            repeat(2) {
                ui.runOnIdle {
                    model.receive(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/repeated")))
                }
                ui.onNodeWithText("Choose destination").assertIsDisplayed()
            }
            ui.onNodeWithText("Open here").performClick()
            ui.onNodeWithText("Choose destination").assertDoesNotExist()
            ui.runOnIdle {
                assertNull(model.panel)
                assertEquals(1, model.sidebar.normal.size)
            }
        } finally {
            ui.runOnIdle { model.dismiss(); model.change(original) }
        }
    }

    @Test fun menuAllowsReachingSyncAndAddonsWithoutSignIn() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        ui.onNodeWithContentDescription("Menu").performClick()
        ui.onNodeWithText("Zen Sync").performScrollTo().performClick()
        ui.onNodeWithText("Sign in with Mozilla").performScrollTo().assertHasClickAction()
        ui.onNodeWithContentDescription("Dismiss").performClick()
        ui.onNodeWithContentDescription("Menu").performClick()
        ui.onNodeWithText("Extensions").performScrollTo().performClick()
        ui.onNodeWithText("Install uBlock Origin").assertHasClickAction()
    }
}
