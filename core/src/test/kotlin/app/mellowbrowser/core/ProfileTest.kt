package app.mellowbrowser.core

import kotlin.test.*

class ProfileTest {
    @Test fun matchingTabsTakePriorityAndEmptyFinderHasNoHistory() {
        val old = Page("https://old.example", "History")
        val page = Page("https://news.example", "News")
        val local = Profile(sidebar = Sidebar.fresh().open(page.url)).visit(old).visit(page).visit(old)
            .toggleBookmark(page)
        assertTrue(local.suggestions(" ").isEmpty())
        val matches = local.suggestions("EXAMPLE")
        assertEquals(2, matches.size)
        assertEquals(local.sidebar.active!!.id, matches.first().tabId)
        assertEquals(listOf(old, page), local.history)
        assertEquals(local, Profile.read(local.encode()))
    }

    @Test fun iconCacheOnlyPersistsWhileTheHostHasATab() {
        val original = Profile(sidebar = Sidebar.fresh().open("https://news.example/read"))
        val data = "data:image/png;base64,aGVsbG8="
        val state = original.withIcon("news.example", data).withIcon("gone.example", data)
        assertEquals(mapOf("news.example" to data), Profile.read(state.encode()).icons)
        assertEquals(original.sidebar, state.sidebar)
        assertEquals(original, original.withIcon("news.example", "https://icons.example/site"))
        assertEquals(original, original.withIcon("news.example", data + "a".repeat(24_000)))
    }

    @Test fun noHistoryWhenDisabled() {
        val disabled = Profile(preferences = Preferences(rememberHistory = false))
        assertEquals(disabled, disabled.visit(Page("https://private.example")))
    }
}
