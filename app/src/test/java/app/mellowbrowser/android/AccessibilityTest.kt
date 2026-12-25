package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h740dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccessibilityTest {
    @get:Rule val ui = createComposeRule()

    @Composable private fun LargeText(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
            MellowTheme { content() }
        }
    }

    private fun SemanticsNodeInteraction.assertTarget() =
        assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).assertHasClickAction()

    @Test fun narrowSidebarOffersFullSizeTargetsAndNonDestructivePinSelection() {
        var sidebar = Sidebar.fresh().open("https://example.com/")
        val id = sidebar.active!!.id
        sidebar = sidebar.move(id, Shelf.ESSENTIAL).rename(id, "Library")
            .navigate(id, "https://example.com/book", "Book")
        var reset = ""
        var select = ""
        ui.setContent {
            LargeText {
                SidebarContent(sidebar, Modifier.width(240.dp), emptyMap(), { select = it },
                    {}, {}, {}, {}, reset = { reset = it }) {
                    RailToolbar(true, true, true, true, false, {}, {}, {}, {}, {})
                    AddressField("https://example.com/book", true, {}, {})
                }
            }
        }
        for (name in listOf("Back", "Forward", "Menu", "Hide sidebar", "Reload", "Site settings", "Address")) {
            ui.onNodeWithContentDescription(name).assertTarget()
        }
        ui.onNodeWithText("New Tab").assertTarget()
        val tile = ui.onNodeWithContentDescription("Library").assertTarget().assertIsSelected()
        tile.performClick()
        assertEquals(id, select)
        assertTrue(reset.isEmpty())
        val action = tile.fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Return to pinned page", action.label)
        ui.runOnIdle { assertTrue(action.action()) }
        assertEquals(id, reset)
    }

    @Test fun startupRecoveryHidesBackupsUntilLocksAreReadableAndRequiresConfirmation() {
        var problem by mutableStateOf(StartupIssue.LOCKS)
        val chosen = Snapshot(1, 2000L)
        val attempts = mutableListOf<Snapshot?>()
        ui.setContent { LargeText { StartupRecovery(problem, listOf(chosen)) { attempts += it } } }
        ui.onNodeWithText("Sidebar backup").assertDoesNotExist()
        ui.onNodeWithText("Try again").assertTarget().performScrollTo().performClick()
        ui.runOnIdle { assertNull(attempts.single()); problem = StartupIssue.PROFILE }
        ui.onNodeWithText("Sidebar backup").performScrollTo().performClick()
        ui.onNodeWithText("Cancel").performScrollTo().performClick()
        ui.runOnIdle { assertNull(attempts.single()) }
        ui.onNodeWithText("Sidebar backup").performScrollTo().performClick()
        ui.onNodeWithText("Replace profile").assertTarget().performScrollTo().performClick()
        ui.runOnIdle { assertEquals(listOf(null, chosen), attempts) }
    }

    @Test fun keyboardAndLargeTextWorkInFinder() {
        var closed = false
        val profile = Profile(bookmarks = listOf(Page("https://example.org", "Reading list")))
        ui.setContent { LargeText { FloatingFinder("", profile, { closed = true }, {}, {}, scan = {}) } }
        for (name in listOf("Search with DuckDuckGo", "Paste and go", "Scan QR")) {
            ui.onNodeWithContentDescription(name).assertTarget().assertIsDisplayed()
        }
        val field = ui.onNodeWithContentDescription("Search or enter address")
        field.assertIsFocused().performTextInput("reading")
        field.performKeyInput { pressKey(Key.DirectionDown) }
        field.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Reading list"))
        ui.onNodeWithText("Reading list").assertIsSelected().assertTarget()
        field.performKeyInput { pressKey(Key.Escape) }
        ui.runOnIdle { assertTrue(closed) }
    }

    @Test fun optionsWrapAndExposeTheirState() {
        val label = "Check for browser updates automatically"
        lateinit var modes: InputModeManager
        var automatic by mutableStateOf(false)
        var closed = false
        ui.setContent {
            LargeText {
                Sheet("Update settings", { closed = true }) {
                    modes = LocalInputModeManager.current
                    Section("Updates")
                    SwitchOption(label, automatic) { automatic = it }
                    ChoiceLine("Wi-Fi only", true) {}
                }
            }
        }
        ui.onNodeWithText("Updates").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        ui.onNodeWithText(label).assertTarget().assertIsOff()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).performClick()
        ui.onNodeWithText(label).assertIsOn()
        val lines = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(lines) }
        assertTrue(lines.single().lineCount > 1)
        assertFalse(lines.single().hasVisualOverflow)
        ui.onNodeWithText("Wi-Fi only").assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        val dismiss = ui.onNodeWithContentDescription("Dismiss").assertTarget()
        ui.runOnIdle { assertTrue(modes.requestInputMode(InputMode.Keyboard)) }
        dismiss.requestFocus().assertIsFocused().performKeyInput { pressKey(Key.Escape) }
        ui.runOnIdle { assertTrue(closed) }
    }

    @Test @Config(qualifiers = "w1100dp-h780dp-xhdpi")
    fun dividerSupportsKeyboardAndAccessibilityAdjustmentOnEitherSide() {
        var width by mutableIntStateOf(240)
        var right by mutableStateOf(false)
        ui.setContent {
            LargeText {
                Box(Modifier.fillMaxSize()) {
                    ResizeHandle(AreaDp(240, 0, 20, 600), true, "Resize sidebar", width,
                        200..400, {}, { width = it }, {}, reverse = right)
                }
            }
        }
        val handle = ui.onNodeWithContentDescription("Resize sidebar")
        handle.requestFocus().assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        ui.runOnIdle { assertEquals(252, width); right = true }
        handle.performKeyInput { pressKey(Key.DirectionRight) }
        ui.runOnIdle { assertEquals(240, width) }
        handle.performSemanticsAction(SemanticsActions.SetProgress) { it(450f) }
        ui.runOnIdle { assertEquals(400, width) }
    }

    @Test fun reducedMotionSnapsToTargetAndFollowsDrag() {
        val motion = SidebarMotion(true)
        var open by mutableStateOf(false)
        val frames = mutableListOf<Float>()
        ui.setContent {
            val current = motion.openFraction(open, reduceMotion = true)
            SideEffect { frames += current }
        }
        ui.runOnIdle { assertEquals(0f, frames.last(), 0f); open = true }
        ui.runOnIdle { assertEquals(1f, frames.last(), 0f); motion.preview(true, .4f) }
        ui.runOnIdle { assertEquals(listOf(0f, 1f, .4f), frames.distinct()) }
    }

    @Test fun textContrastHoldsEvenWithWhiteOrBlackDesktopTints() {
        for (tone in listOf(0, 0xffffff, 0xff0000, 0x00ff00, 0x0000ff, 0x1e1e1e, 0x8047c9)) {
            val appearance = Appearance(SpaceColors(listOf(tone), 1f), MellowMod())
            for (fg in listOf(Bright, Soft, Muted, Peach, Danger, appearance.accent)) {
                for (bg in listOf(Ink, Paper, Tile, Rail, Selected, appearance.surface, appearance.selected)) {
                    val contrast = (fg.luminance() + .05f) / (bg.luminance() + .05f)
                    assertTrue("$fg on $bg has contrast $contrast", contrast >= 4.5f)
                }
            }
        }
    }
}
