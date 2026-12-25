package app.mellowbrowser.android

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsIndexTest {
    @get:Rule val ui = createComposeRule()

    @Test fun landingPageOnlyOpensDestinations() {
        var opened: Panel? = null
        ui.setContent {
            MellowTheme {
                Sheet("Settings", {}) {
                    SettingsIndex("Two-way sync", "DuckDuckGo", null) { opened = it }
                }
            }
        }
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)).assertCountEquals(0)
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(0)
        ui.onNodeWithText("Zen Sync").assertIsDisplayed()
        ui.onNodeWithText("Appearance and layout").assertIsDisplayed().performClick()
        assertEquals(Panel.SettingsPage(SettingsSection.LAYOUT), opened)
        val file = File("build/reports/renders/settings.png")
        file.parentFile.mkdirs()
        val image = ui.onNode(isDialog()).captureToImage().asAndroidBitmap()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w320dp-h680dp-xhdpi")
    fun narrowLayoutAndLargeFontsKeepEveryCategoryReachable() {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MellowTheme {
                    Sheet("Settings", {}) {
                        SettingsIndex("Connect your Mozilla account", "DuckDuckGo", "1.1.0") {}
                    }
                }
            }
        }
        for (page in listOf("Zen Sync", "Appearance and layout", "Tabs and spaces", "Gestures and keyboard",
                "Search", "Links and sites", "Privacy and security", "Extensions", "Data and recovery",
                "Browser updates", "About Mellow Browser")) {
            ui.onNodeWithText(page).performScrollTo().assertIsDisplayed().assertHasClickAction()
                .assertHeightIsAtLeast(48.dp)
        }
    }
}
