package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackgroundSettingsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun backgroundSyncCanBeDisabledBeforeSigningIn() {
        val model = ui.activity.model
        val store = (ui.activity.application as MellowBrowser).store
        ui.waitUntil(20_000) { model.ready }
        val initial = model.prefs
        try {
            ui.onNodeWithContentDescription("Menu").performClick()
            ui.onNodeWithText("Zen Sync").performScrollTo().performClick()
            val option = ui.onNodeWithText("Sync in the background")
            val battery = ui.onNodeWithText("Unrestricted battery use")
            battery.performScrollTo().assertIsDisplayed().assertHasClickAction()
            option.performScrollTo().assertIsOn().performClick()
            option.assertIsOff()
            ui.runOnIdle { assertEquals(initial.copy(backgroundSync = false), model.prefs) }
            runBlocking(Dispatchers.IO) {
                store.awaitSaved()
                assertFalse(store.read().preferences.backgroundSync)
            }
            option.performClick().assertIsOn()
        } finally {
            ui.runOnIdle {
                model.sync.setBackground(initial.backgroundSync)
                model.dismiss()
            }
        }
    }
}
