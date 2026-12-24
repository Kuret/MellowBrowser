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

    @Test fun noHistoryWhenDisabled() {
        val disabled = Profile(preferences = Preferences(rememberHistory = false))
        assertEquals(disabled, disabled.visit(Page("https://private.example")))
    }
}
