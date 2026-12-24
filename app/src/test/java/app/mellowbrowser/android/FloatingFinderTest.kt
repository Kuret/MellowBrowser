package app.mellowbrowser.android

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.mellowbrowser.core.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FloatingFinderTest {
    @get:Rule val ui = createComposeRule()

    @Test fun typingAMatchAndUsingArrowKeysSwitchesTabs() {
        val profile = Profile(sidebar = sampleSidebar(),
            bookmarks = listOf(Page("https://docs.github.com", "GitHub Docs")),
            history = listOf(Page("https://github.com/zen-browser/desktop", "Zen Browser")))
        var picked: Suggestion? = null
        ui.setContent {
            MellowTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFF36363B))) {
                    FloatingFinder("", profile, {}, { fail("Unexpected submit") }, { picked = it })
                }
            }
        }
        val input = ui.onNodeWithContentDescription("Search or enter address")
        input.assertIsFocused().performTextInput("git")
        ui.onNodeWithText("GitHub Docs").assertIsDisplayed()
        input.performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionDown) }
        val destination = File("build/reports/renders/finder.png")
        destination.parentFile!!.mkdirs()
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        destination.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        input.performKeyInput { pressKey(Key.Enter) }
        assertEquals(profile.sidebar.active!!.id, picked?.tabId)
    }

    @Test fun addressSelectionIsReplacedByTheFirstKeystroke() {
        var value = ""
        ui.setContent {
            MellowTheme { FloatingFinder("https://current.example", Profile(), {}, { value = it }, {}) }
        }
        ui.onNodeWithContentDescription("Search or enter address").apply { performTextInput("next.example"); performImeAction() }
        assertEquals("next.example", value)
    }
}
