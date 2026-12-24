package app.mellowbrowser.core

import kotlin.test.*

class TabArchiveTest {
    private val state = Sidebar.fresh().open("https://a.example").open("https://b.example")
    private val id = state.normal.first().id
    private val selected = state.active!!.id
    private val profile = Profile(sidebar = state, preferences = Preferences(archiveDays = 1))
    private val now = 90_000_000L

    @Test fun archivedTabsPersistSeparatelyFromRecentlyClosed() {
        val saved = profile.archiveTab(id, now)
        assertFalse(id in saved.sidebar.items)
        assertTrue(saved.sidebar.removed.isEmpty())
        assertTrue(saved.closed.isEmpty())
        val copy = Profile.read(saved.encode())
        val restored = copy.restoreArchived(copy.archived.single())!!
        assertEquals(state.items, restored.sidebar.items)
        assertEquals(id, restored.sidebar.active!!.id)
        assertTrue(restored.archived.isEmpty())
        assertTrue(restored.closed.isEmpty())
        assertNull(restored.restoreArchived(copy.archived.single()))
    }

    @Test fun aMissingSpaceRequiresAChoiceBeforeRestore() {
        val saved = profile.archiveTab(id, now)
        val current = saved.copy(sidebar = Sidebar.fresh())
        assertNull(current.restoreArchived(saved.archived.single()))
        assertEquals(current.sidebar.current, current.restoreArchived(saved.archived.single(), current.sidebar.current)!!.sidebar.active?.space)
    }

    @Test fun automaticCleanupOnlyAppliesToVisitedIdleUnsyncedTabs() {
        val eligible = profile.withIdleTab(id, 1_000).withIdleTab(selected, 1_000)
        assertEquals(eligible, eligible.archiveIdle(1001, emptySet()))
        assertEquals(eligible, eligible.archiveIdle(now, setOf(id)))
        val saved = eligible.archiveIdle(now, emptySet())
        assertEquals(id, saved.archived.single().entry.tab.id)
        assertTrue(saved.archived.first().automatic)
        assertTrue(saved.sidebar.removed.isEmpty())
        assertEquals(selected, saved.sidebar.active!!.id)
        val layout = eligible.saveLayout(SpaceLayout(tabs = listOf(id, selected)))
        assertEquals(layout, layout.archiveIdle(now, emptySet()))
        for (prefs in listOf(Preferences(), Preferences(archiveDays = 1, syncTabs = true),
            Preferences(archiveDays = 1, includeRegular = true), Preferences(archiveDays = 1, rememberHistory = false))) {
            val result = eligible.copy(preferences = prefs).archiveIdle(now, emptySet())
            assertTrue(result.archived.isEmpty())
            assertTrue(result.idleTabs.isEmpty())
        }
        assertTrue(Preferences(archiveDays = 1).privateSession().archived.isEmpty())
        assertFalse(Preferences(archiveDays = 1).privateSession().preferences.archiveLocalTabs)
    }

    @Test fun pinsTemporaryTabsAndSharedMembersStayOpen() {
        val split = state.shareSplit(listOf(id, selected), true)
        for (safe in listOf(profile.copy(sidebar = state.move(id, Shelf.PINNED)),
            profile.copy(temporaryTabs = setOf(id)), profile.copy(sidebar = split))) {
            assertSame(safe, safe.archiveTab(id, now))
        }
        val checkpoint = Checkpoint("zen", "account", state.items, true, "1")
        val synced = profile.copy(checkpoint = checkpoint).withIdleTab(id, 1)
        assertEquals(synced, synced.archiveIdle(now, emptySet()))
        val explicit = synced.archiveTab(id, now)
        assertTrue(id in explicit.sidebar.removed)
        val confirmed = explicit.copy(sidebar = explicit.sidebar.copy(removed = emptySet()))
        val restored = confirmed.restoreArchived(explicit.archived.single())!!
        assertNotEquals(id, restored.sidebar.active!!.id)
    }
}
