package app.mellowbrowser.core

import kotlin.test.*

class ClosedTabsTest {
    private val regular = Sidebar.fresh().addFolder("Saved").open("https://example.org/a", container = "special")
    private val folder = regular.pins().first().item.id
    private val id = regular.active!!.id
    private val pinned = regular.move(id, Shelf.PINNED, folder = folder).navigate(id, "https://example.org/b", "Article")

    @Test fun rotatedListIsBoundedAndRespectsHistory() {
        var p = Profile()
        repeat(30) {
            val state = p.sidebar.open("https://example.org/$it")
            p = p.copy(sidebar = state).closeTab(state.active!!.id)
        }
        assertEquals(24, Profile.read(p.encode()).closed.size)
        assertEquals("https://example.org/29", p.closed.first().page.url)
        assertTrue(Profile(sidebar = regular, preferences = Preferences(rememberHistory = false)).closeTab(id).closed.isEmpty())
    }

    @Test fun restoringPinKeepsFolderVisitedAddressAndContainer() {
        val closed = Profile(sidebar = pinned).closeTab(id)
        val restored = closed.reopen(closed.closed.single())!!
        assertEquals(pinned, restored.sidebar)
        assertTrue(restored.closed.isEmpty())
        assertNull(restored.reopen(closed.closed.single()))
    }

    @Test fun destinationMustBeChosenIfTheFolderWasDeleted() {
        val closed = Profile(sidebar = pinned).closeTab(id)
        val other = closed.copy(sidebar = closed.sidebar.remove(folder).createSpace("Elsewhere", null))
        assertNull(other.reopen(closed.closed.first()))
        val restored = other.reopen(closed.closed.first(), other.sidebar.current)!!.sidebar.active!!
        assertEquals(other.sidebar.current, restored.space)
        assertEquals("special", restored.container)
        assertNull(restored.folder)
    }

    @Test fun restoringSyncedRemovalDoesNotResurrectItsOldRecord() {
        val checkpoint = Checkpoint("test", "account", pinned.items, true, null)
        val closed = Profile(sidebar = pinned, checkpoint = checkpoint).closeTab(id)
        val undo = closed.reopen(closed.closed.first())!!
        assertEquals(pinned, undo.sidebar)
        val synced = closed.copy(sidebar = closed.sidebar.copy(removed = emptySet()))
        val reopened = synced.reopen(synced.closed.first())!!.sidebar.active!!
        assertNotEquals(id, reopened.id)
        assertEquals(reopened, ZenRecord.decode(reopened.wire()))
    }

    @Test fun originalOrderRestoredForRegularTabsAndEssentials() {
        for (shelf in listOf(Shelf.TAB, Shelf.ESSENTIAL)) {
            var sidebar = regular.move(id, shelf).open("https://example.org/other", container = "special")
            sidebar = sidebar.move(sidebar.active!!.id, shelf)
            val closed = Profile(sidebar = sidebar).closeTab(id)
            val restored = closed.reopen(closed.closed.first())!!.sidebar
            assertEquals(sidebar.items, restored.items)
            assertEquals(id, restored.active!!.id)
        }
    }
}
