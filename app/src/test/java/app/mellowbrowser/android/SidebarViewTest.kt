package app.mellowbrowser.android

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode


internal fun sampleSidebar(): Sidebar {
    var state = Sidebar.fresh()
    for (domain in listOf("music.example", "calendar.example", "mail.example", "forum.example", "photos.example")) {
        state = state.open("https://$domain")
        state = state.move(state.active!!.id, Shelf.ESSENTIAL)
    }
    state = state.open("https://github.com/example/recipebox")
    state = state.move(state.active!!.id, Shelf.PINNED).rename(state.active!!.id, "Recipe Box · Shared shopping list")
    for (name in listOf("Reading", "Projects", "Recipes", "Android", "Photography", "Travel")) {
        state = state.addFolder(name)
        state = state.collapse(state.pins().last().item.id)
    }
    for (domain in listOf("example.com", "developer.mozilla.org", "github.com")) {
        state = state.open("https://$domain")
    }
    state = state.navigate(state.active!!.id, "https://github.com", "Kuret/MellowBrowser")
    val home = state.current
    return state.createSpace("Work", "💻").createSpace("Games", "🎮").createSpace("Stores", "🛒").switch(home)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SidebarViewTest {
    @get:Rule val ui = createComposeRule()

    @Test @Config(qualifiers = "w400dp-h800dp-xhdpi")
    fun switchingSpacesPreservesPositionAndKeepsTheHeaderStill() {
        val today = Sidebar.fresh()
        val withFolders = (1..32).fold(today) { state, n -> state.addFolder("Workshop $n · Reading list") }
        val plans = withFolders.createSpace("Plans", null).addFolder("Summer")
        var state by mutableStateOf(plans.switch(today.current))
        ui.setContent {
            MellowTheme {
                SidebarContent(state, Modifier.width(260.dp), emptyMap(), { state = state.switch(it) }, {}, {}, {}, {}) {
                    AddressField("https://example.org", true, {}, {})
                }
            }
        }
        val address = ui.onNodeWithContentDescription("Address")
        val header = address.fetchSemanticsNode().boundsInRoot
        ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToIndex(12)
        val row = ui.onNodeWithText("Workshop 12 · Reading list")
        val start = row.fetchSemanticsNode().boundsInRoot
        row.performTouchInput {
            down(center)
            moveBy(Offset(-width * .42f, 0f), 150)
        }
        ui.onNodeWithText("Summer").assertDoesNotExist()
        assertEquals(header, address.fetchSemanticsNode().boundsInRoot)
        val image = ui.onRoot().captureToImage().asAndroidBitmap()
        val file = File("build/reports/renders/space-swipe.png")
        file.parentFile.mkdirs()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        ui.onRoot().performTouchInput { up() }
        ui.onNodeWithText("Summer").assertIsDisplayed().performTouchInput { swipeRight() }
        assertEquals(start, row.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun aLockedNeighborNeverComposesItsRowsDuringAPeek() {
        val work = Sidebar.fresh().addFolder("Public")
        val secret = work.createSpace("Other", null).addFolder("Travel plans")
        var requested = ""
        ui.setContent {
            MellowTheme {
                SidebarContent(secret.switch(work.current), Modifier.width(260.dp), emptyMap(),
                    { requested = it }, {}, {}, {}, {}, locked = { it == secret.current }) {}
            }
        }
        val row = ui.onNodeWithText("Public")
        row.performTouchInput { down(center); moveBy(Offset(-width * .42f, 0f), 120) }
        ui.onNodeWithText("Travel plans", useUnmergedTree = true).assertDoesNotExist()
        assertTrue(requested.isEmpty())
        ui.onRoot().performTouchInput { up() }
        ui.waitForIdle()
        assertEquals(secret.current, requested)
        row.assertIsDisplayed()
        ui.onNodeWithText("Travel plans", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun activeTabFolderAndSpaceActionsAreReachable() {
        val sidebar = sampleSidebar()
        var picked = ""
        ui.setContent {
            MellowTheme {
                SidebarContent(sidebar, Modifier.width(260.dp), emptyMap(), { picked = it }, {}, {}, {}, {}) {
                    RailToolbar(true, true, false, true, false, {}, {}, {}, {}, {})
                    AddressField("https://github.com", true, {}, {})
                }
            }
        }
        ui.onNodeWithText("Kuret/MellowBrowser").assertIsSelected()
        ui.onNodeWithText("Reading").performClick()
        assertEquals("Reading", sidebar.items.getValue(picked).label)
        ui.onNodeWithContentDescription("Work").performClick()
        assertEquals("Work", sidebar.items.getValue(picked).label)
        ui.onNodeWithContentDescription("Close tab").assertHasClickAction()
        val destination = File("build/reports/renders/sidebar.png")
        destination.parentFile!!.mkdirs()
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        destination.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
