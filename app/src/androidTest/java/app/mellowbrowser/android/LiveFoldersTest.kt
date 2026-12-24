package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import app.mellowbrowser.core.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveFoldersTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun Sidebar.withFeed(url: String): Pair<Sidebar, ZenRecord> {
        val state = addFolder("Releases")
        val item = state.pins().map { it.item }.first { it.label == "Releases" }
        val feed = item.patch("live" to buildJsonObject {
            put("type", "rss")
            putJsonObject("state") { put("url", url) }
        })
        return state.copy(items = state.items + (item.id to feed)) to feed
    }

    @Test fun failedRefreshKeepsTheLastResultsAndDoesNotMutateTheFolder() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        // A loopback source exercises offline handling without making an external request.
        val (state, folder) = original.withFeed("https://127.0.0.1/feed")
        val source = folder.liveSource() as LiveSource.Feed
        val page = Page("https://news.example/first", "First article")
        val items = FeedReader.read(source.url, """<rss><channel><item><title>${page.title}</title>
            <link>${page.url}</link></item></channel></rss>""".toByteArray())
        assertEquals(listOf(page), items)
        try {
            ui.runOnIdle {
                model.change(state)
                model.select(folder.id)
                assertEquals(Panel.LiveFolder(folder.id), model.panel)
                assertNull(model.feeds.entries(folder.id, source))
            }
            ui.onNodeWithText("Load feed").performClick()
            ui.waitUntil(5_000) { ui.onAllNodesWithText("Couldn’t load the feed. Try again later.").fetchSemanticsNodes().isNotEmpty() }
            var available = true
            val cached = FeedCache { if (available) items else throw java.io.IOException() }
            runBlocking { withContext(Dispatchers.Main) { cached.refresh(folder.id, source) } }
            available = false
            val result = runBlocking { withContext(Dispatchers.Main) { runCatching { cached.refresh(folder.id, source) } } }
            assertTrue(result.isFailure)
            assertEquals(items, cached.entries(folder.id, source))
            assertNull(cached.entries(folder.id, source.copy(url = "https://new.example")))
            assertEquals(folder, model.sidebar.items[folder.id])
        } finally { ui.runOnIdle { model.dismiss(); model.change(original) } }
    }

    @Test @LargeTest fun refreshZensPublicReleaseFeed() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val (state, folder) = original.withFeed("https://github.com/zen-browser/desktop/releases.atom")
        val source = folder.liveSource() as LiveSource.Feed
        try {
            ui.runOnIdle { model.change(state); model.select(folder.id) }
            ui.onNodeWithText("Load feed").performClick()
            ui.waitUntil(25_000) { !model.feeds.entries(folder.id, source).isNullOrEmpty() }
            assertTrue(model.feeds.entries(folder.id, source)!!.all { Address.domain(it.url) == "github.com" })
            ui.onNodeWithText("Refresh feed").assertIsEnabled()
        } finally { ui.runOnIdle { model.dismiss(); model.feeds.clear(); model.change(original) } }
    }
}
