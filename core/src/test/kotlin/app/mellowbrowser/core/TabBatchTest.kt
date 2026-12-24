package app.mellowbrowser.core

import kotlin.test.*

class TabBatchTest {
    private val source = Sidebar.fresh().open("https://a.example", container = "acct")
        .open("https://b.example").open("https://c.example")
    private val ids = source.normal.map { it.id }
    private val other = source.createSpace("Work", null)
    private val state = other.switch(source.current).move(ids.first(), Shelf.PINNED)
    private val selection = ids.take(2).toSet()
    private val prefs = Preferences(syncMode = SyncMode.TWO_WAY)
    private val profile = Profile(sidebar = state, preferences = prefs, temporaryTabs = setOf(ids[1]),
        checkpoint = Checkpoint("zen", "account", state.items - ids[1] - ids[2], false, "9"))

    @Test fun moveKeepsContainersPinsAndOrderAndCanUndoNewFolders() {
        val move = profile.reviewTabs(selection, TabTarget(other.current))!!
        assertEquals(1, move.synced)
        val changed = move.applyTo(profile)!!
        assertEquals(listOf(ids[0]), changed.sidebar.pins().map { it.item.id })
        assertEquals(listOf(ids[1]), changed.sidebar.normal.map { it.id })
        assertEquals("acct", changed.sidebar.items[ids[0]]!!.container)
        assertTrue(ids[1] in changed.temporaryTabs)
        val pin = profile.reviewTabs(selection, TabTarget(other.current, newFolder = "News"))!!
        assertEquals(2, pin.synced)
        val after = pin.applyTo(profile)!!.sidebar
        assertEquals(listOf("News") + state.batchCandidates().take(2).map { it.label }, after.pins().map { it.item.label })
        val undo = UndoMove(state, after)
        assertEquals(state, undo.apply(after))
        assertNull(undo.apply(after.rename(after.pins().first().item.id, "Changed")))
    }

    @Test fun closeIsAtomicAndRejectsChangedSelectionOrSyncScope() {
        val close = profile.reviewTabs(selection, null)!!
        assertNull(close.applyTo(profile.copy(sidebar = state.navigate(ids[0], "https://new.example", ""))))
        assertNull(close.applyTo(profile.copy(sidebar = state.remove(ids[0]))))
        assertNull(close.applyTo(profile.copy(checkpoint = null)))
        assertNull(close.applyTo(profile.copy(preferences = prefs.copy(syncMode = SyncMode.PAUSED))))
        val closed = close.applyTo(profile)!!
        assertEquals(selection, closed.sidebar.removed)
        assertEquals(selection, closed.closed.map { it.tab.id }.toSet())
        assertTrue(closed.closed.single { it.tab.id == ids[1] }.temporary)
        assertTrue(closed.temporaryTabs.isEmpty())
        assertEquals(state.items, closed.closed.fold(closed) { s, entry -> s.reopen(entry)!! }.sidebar.items)
    }

    @Test fun protectedRecordsAndBadTargetsCannotEnterAReview() {
        assertNull(profile.reviewTabs(selection, TabTarget("missing")))
        assertNull(profile.reviewTabs(selection, TabTarget(other.current, ids[2])))
        assertNull(profile.reviewTabs(emptySet(), null))
        assertNull(profile.reviewTabs(selection + state.current, null))
        assertNull(profile.copy(sidebar = source.shareSplit(ids.take(2), true)).reviewTabs(selection, null))
        assertNull(profile.copy(sidebar = state.move(ids[0], Shelf.ESSENTIAL)).reviewTabs(selection, null))
    }
}
