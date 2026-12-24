package app.mellowbrowser.core

import kotlin.test.*

class VisibleLibraryTest {
    @Test fun hiddenPinsFoldersAndSharedDataAreExcludedWithoutEditingSync() {
        val home = Sidebar.fresh().open("https://public.example")
        val second = home.createSpace("Finance", null).addFolder("Payroll").open("https://private.example")
        val id = second.active!!.id
        val state = second.move(id, Shelf.PINNED, folder = second.pins().first().item.id)
            .navigate(id, "https://private.example/tax", "Salary")
        val source = Profile(sidebar = state.switch(home.current),
            history = listOf(Page("https://private.example/history")),
            bookmarks = listOf(Page("https://private.example/bookmark")),
            checkpoint = Checkpoint("zen", "account", state.items, true, "9"))
        val public = source.publicSearch(setOf(state.current))
        assertTrue(listOf("Payroll", "private", "Salary").all { public.suggestions(it).isEmpty() })
        assertEquals(home.active!!.id, public.suggestions("public").first().tabId)
        assertFalse(id in public.sidebar.items)
        assertTrue(public.sidebar.visitedPins.isEmpty())
        assertNull(public.checkpoint)
        assertEquals(state.items, source.checkpoint!!.records)
        assertSame(source, source.publicSearch(emptySet()))
    }
}
