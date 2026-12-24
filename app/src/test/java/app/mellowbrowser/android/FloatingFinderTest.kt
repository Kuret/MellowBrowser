package app.mellowbrowser.android

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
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

    @Test fun selectingAnEngineDoesNotChangeTheDefault() {
        val profile = Profile()
        var result: SearchInput? = null
        ui.setContent { MellowTheme { FloatingFinder("", profile, {}, { result = it }, {}) } }
        ui.onNodeWithContentDescription("Search with DuckDuckGo").performClick()
        ui.onNodeWithText("Kagi").performClick()
        ui.onNodeWithContentDescription("Search or enter address").apply {
            performTextInput("coffee beans")
            performImeAction()
        }
        assertEquals("https://kagi.com/search?q=coffee+beans", result?.resolve())
        assertEquals("DuckDuckGo", profile.preferences.defaultEngine.label)
    }

    @Test fun suggestionsRespectProviderChoiceCancellationAndDisabling() {
        val enabled = Profile(preferences = Preferences(suggestKey = "g"))
        val profile = mutableStateOf(enabled)
        val privateMode = mutableStateOf(false)
        val calls = mutableListOf<SuggestRequest>()
        val first = CompletableDeferred<List<String>>()
        var result: SearchInput? = null
        ui.setContent {
            MellowTheme {
                FloatingFinder("", profile.value, {}, { result = it }, {}, privateMode = privateMode.value,
                    suggest = { request ->
                        calls.add(request)
                        if (request.query == "first") withContext(NonCancellable) { first.await() }
                        else listOf("second search")
                    })
            }
        }
        val field = ui.onNodeWithContentDescription("Search or enter address")
        field.performTextInput("first")
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        ui.waitForIdle()
        assertEquals("Google", calls.single().label)
        field.performTextReplacement("second")
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        ui.waitForIdle()
        ui.onNodeWithText("second search").assertIsDisplayed()
        first.complete(listOf("late reply"))
        ui.onNodeWithText("late reply").assertDoesNotExist()
        ui.onNodeWithText("second search").performClick()
        assertEquals("https://duckduckgo.com/?q=second+search", result?.resolve())
        field.performTextReplacement("https://example.com/secret")
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        ui.waitForIdle()
        privateMode.value = true
        field.performTextReplacement("private")
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        ui.waitForIdle()
        profile.value = Profile()
        privateMode.value = false
        field.performTextReplacement("disabled")
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        ui.waitForIdle()
        assertEquals(listOf("first", "second"), calls.map { it.query })
    }

    @Test fun addressSelectionIsReplacedByTheFirstKeystroke() {
        var value = ""
        ui.setContent {
            MellowTheme { FloatingFinder("https://current.example", Profile(), {}, { value = it.query }, {}) }
        }
        ui.onNodeWithContentDescription("Search or enter address").apply { performTextInput("next.example"); performImeAction() }
        assertEquals("next.example", value)
    }
}
