package app.mellowbrowser.core

import kotlinx.serialization.json.*
import kotlin.test.*

class ZenSplitTest {
    private val source = Sidebar.fresh().open("https://a.example").open("https://b.example").open("https://c.example")
    private val ids = source.normal.map { it.id }
    private val pair = ids.take(2)
    private val shared = source.shareSplit(pair, true)
    private val group = shared.zenSplit(pair.first())!!
    private fun snapshot(remote: Sidebar) = RemoteSidebar("zen", remote.items, emptySet(), "2")
    private fun sync(before: Sidebar, phone: Sidebar, remote: Sidebar = before, regular: Boolean = true): Plan {
        val checkpoint = Checkpoint("zen", "account", before.items, regular, "1")
        return Reconcile.plan(phone, checkpoint, snapshot(remote), "account", regular)
    }

    @Test fun createMoveAndDissolveRoundTripThroughTheDesktopShape() {
        assertEquals(2, shared.space.children.size)
        assertEquals(listOf(group.id, ids.last()), shared.space.children)
        assertEquals(ids, shared.normal.map { it.id })
        val result = sync(source, shared)
        assertEquals(setOf(group.id, shared.current), result.changes.upserts.keys)
        assertEquals(0, result.outgoing(SyncMode.DOWNLOAD).size)
        assertEquals(0, sync(shared, shared).changes.size)
        val reversed = shared.shareSplit(ids.reversed(), true)
        val edited = sync(shared, reversed)
        assertEquals(ids.reversed(), edited.sidebar.normal.map { it.id })
        assertEquals(ids.reversed(), edited.changes.upserts[group.id]!!.members)
        assertEquals(listOf(group.id), reversed.space.children)
        val smaller = reversed.shareSplit(pair, true)
        assertEquals(ids, smaller.normal.map { it.id })
        val removed = smaller.dissolveSplit(group.id, true)
        assertEquals(source.items, removed.items)
        val teardown = sync(smaller, removed)
        assertEquals(setOf(group.id), teardown.changes.deletions)
        assertEquals(setOf(removed.current), teardown.changes.upserts.keys)
        assertEquals(ids, teardown.sidebar.normal.map { it.id })
    }

    @Test fun supportPinnedFoldersWithoutRegularTabSync() {
        val parent = source.addFolder("Weekends")
        val folder = parent.pins().first().item.id
        val pinned = ids.fold(parent) { current, id -> current.move(id, Shelf.PINNED, folder = folder) }
        val organized = pinned.shareSplit(pair, false)
        val split = organized.zenSplit(pair.first())!!
        assertEquals(folder, split.folder)
        assertTrue(split.data.flag("pinned"))
        assertTrue(split.id in organized.items.getValue(folder).children)
        assertEquals(2, sync(pinned, organized, regular = false).changes.size)
        val unknown = split.patch("gridType" to "vsep".json(), "future" to JsonPrimitive(2))
        val desktop = organized.copy(items = organized.items + (split.id to unknown))
        val next = desktop.shareSplit(pair.reversed(), false)
        assertEquals(unknown.data - "tabs", next.items.getValue(split.id).data - "tabs")
    }

    @Test fun onlyCompatibleTabsCanBeGrouped() {
        assertSame(source, source.shareSplit(pair, false))
        val mixed = source.move(ids.first(), Shelf.PINNED)
        assertSame(mixed, mixed.shareSplit(pair, true))
        val essential = source.move(ids.first(), Shelf.ESSENTIAL)
        assertSame(essential, essential.shareSplit(pair, true))
        val many = source.open("https://d.example").open("https://e.example")
        assertSame(many, many.shareSplit(many.normal.map { it.id }, true))
        val two = many.shareSplit(pair, true).shareSplit(many.normal.takeLast(2).map { it.id }, true)
        assertSame(two, two.shareSplit(listOf(pair.first(), many.normal.last().id), true))
        assertSame(shared, shared.dissolveSplit(group.id, false))
        val forged = shared.copy(items = shared.items + (group.id to group.patch("tabs" to listOf("ghost", "no").array())))
        assertEquals(SyncBlocked.Reason.PARENT, assertFailsWith<SyncBlocked> { sync(source, forged) }.reason)
    }

    @Test fun aConcurrentMoveOrRegroupNeverStrandsMembersOrDuplicatesThem() {
        fun expectDesktop(before: Sidebar, phone: Sidebar, desktop: Sidebar) {
            val result = sync(before, phone, desktop)
            assertEquals(Changes(), result.changes)
            assertEquals(desktop.items, result.sidebar.items)
        }
        expectDesktop(source, shared, source.move(pair.first(), Shelf.PINNED))
        expectDesktop(source, shared, source.remove(pair.first()))
        expectDesktop(source, shared, source.shareSplit(ids.takeLast(2), true))
        expectDesktop(shared, shared.dissolveSplit(group.id, true), shared.shareSplit(ids, true))
        expectDesktop(shared, shared.shareSplit(ids, true), shared.dissolveSplit(group.id, true))
        expectDesktop(source, source.remove(pair.first()), shared)
        expectDesktop(source, source.move(pair.first(), Shelf.ESSENTIAL), shared)
    }

    @Test fun keepIndependentEditsOnBothDevices() {
        val desktop = source.navigate(pair.first(), "https://new.example", "New")
        val phone = shared.shareSplit(ids, true).addFolder("Art")
        val plan = sync(source, phone, desktop)
        assertEquals(ids, plan.sidebar.zenSplit(pair.first())!!.members)
        assertEquals("https://new.example", plan.sidebar.items.getValue(pair.first()).url)
        assertTrue(plan.sidebar.pins().any { it.item.label == "Art" })
    }
}
