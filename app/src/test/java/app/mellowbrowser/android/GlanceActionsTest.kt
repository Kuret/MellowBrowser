package app.mellowbrowser.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.GlanceAction
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w800dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlanceActionsTest {
    @get:Rule val ui = createComposeRule()

    private fun render(
        width: Dp, scale: Float, name: String, action: GlanceAction = GlanceAction.BACKGROUND, private: Boolean = false,
    ) {
        val actions = mutableListOf<String>()
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                MellowTheme {
                    Column(Modifier.width(width).background(Paper)) {
                        GlanceActions(action,
                            promote = { actions.add("quick") }, choose = { actions.add("choose") },
                            openPrivate = if (private) null else ({ actions.add("private") }))
                    }
                }
            }
        }
        val quick = when (action) {
            GlanceAction.TAB -> "New Tab"
            GlanceAction.PIN -> "Pin tab"
            GlanceAction.BACKGROUND -> "Background tab"
        }
        val labels = listOfNotNull(quick, "Open in…", "Open in private tab".takeUnless { private })
        ui.onRoot().saveRender("glance-$name")
        for (label in labels) {
            ui.onNodeWithText(label).assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(48.dp)
                .performTouchInput { click() }
        }
        if (private) ui.onNodeWithText("Open in private tab").assertDoesNotExist()
        assertEquals(listOf("quick", "choose", "private").take(labels.size), actions)
    }

    @Test fun coverDisplay() = render(296.dp, 1f, "cover", GlanceAction.TAB)
    @Test fun phone() = render(370.dp, 1f, "phone", GlanceAction.TAB)
    @Test fun smallPhoneWithBackgroundAction() = render(324.dp, 1f, "small")
    @Test fun unfolded() = render(720.dp, 1f, "fold", GlanceAction.PIN)
    @Test fun narrowWithLargeType() = render(296.dp, 2f, "narrow")
    @Test fun alreadyPrivate() = render(370.dp, 1f, "private", GlanceAction.TAB, private = true)
}
