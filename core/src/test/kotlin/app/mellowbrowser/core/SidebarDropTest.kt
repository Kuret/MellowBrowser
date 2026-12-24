package app.mellowbrowser.core

import kotlinx.serialization.json.*
import kotlin.test.*

class SidebarDropTest {
    private val initial = Sidebar.fresh().open("https://a.example", container = "one")
        .open("https://b.example").open("https://c.example").addFolder("Parent")
    private val folder = initial.pins().single().item
    private val a = initial.normal.first().id
    private val b = initial.normal[1].id
    private val c = initial.normal.last().id
    private val nested = initial.addFolder("Child", folder.id)
    private val child = nested.pins(true).last().item

    @Test fun placingASiblingDoesNotSelectItOrTouchOtherTabs() {
        val placed = initial.drop(Drop(b, a, Placement.BEFORE))
        assertEquals(listOf(b, a, c), placed.normal.map { it.id })
        assertEquals(c, placed.active!!.id)
        assertSame(placed, placed.drop(Drop(a, b, Placement.AFTER)))
        assertSame(placed, placed.drop(Drop("missing", a, Placement.AFTER)))
        assertSame(placed, placed.drop(Drop(a, "stale", Placement.INSIDE)))
        assertSame(placed, placed.drop(Drop(a, a, Placement.BEFORE)))
        assertEquals(initial, UndoMove(initial, placed).apply(placed))
        assertEquals(initial.navigate(b, "https://new.example", "New"),
            UndoMove(initial, placed).apply(placed.navigate(b, "https://new.example", "New")))
        assertNull(UndoMove(initial, placed).apply(placed.remove(a)))
    }

    @Test fun moveIntoCollapsedFolderKeepsCookiesAndUndoKeepsNewNavigation() {
        val closed = nested.collapse(child.id)
        val moved = closed.drop(Drop(a, child.id, Placement.INSIDE))
        assertEquals(2, moved.pins().last().depth)
        assertEquals(child.id, moved.items.getValue(a).folder)
        assertEquals("one", moved.items.getValue(a).container)
        assertEquals(c, moved.active!!.id)
        assertSame(moved, moved.drop(Drop(a, c, Placement.BEFORE)))
        val navigated = moved.navigate(a, "https://next.example", "Next")
        assertEquals(closed.navigate(a, "https://next.example", "Next"), UndoMove(closed, moved).apply(navigated))
    }

    @Test fun nestedFoldersCanMoveBetweenSpacesButNeverIntoThemselves() {
        val first = nested.drop(Drop(a, child.id, Placement.INSIDE)).select(a)
        val two = first.createSpace("Two", null, "two")
        val firstSpace = two.switch(first.current)
        assertSame(firstSpace, firstSpace.drop(Drop(folder.id, child.id, Placement.INSIDE)))
        assertSame(firstSpace, firstSpace.drop(Drop(folder.id, a, Placement.AFTER)))
        val moved = firstSpace.drop(Drop(folder.id, two.current, Placement.INSIDE))
        assertEquals(listOf(folder.id, child.id, a), moved.pins().map { it.item.id })
        assertEquals(two.current, moved.current)
        assertEquals(a, moved.active!!.id)
        assertEquals("one", moved.active!!.container)
        assertTrue(moved.switch(first.current).pins().isEmpty())
        assertEquals(firstSpace, UndoMove(firstSpace, moved).apply(moved))
        val raised = moved.drop(Drop(child.id, folder.id, Placement.BEFORE))
        assertEquals(listOf(child.id, a, folder.id), raised.pins().map { it.item.id })
        assertNull(raised.items.getValue(child.id).folder)
        val reordered = moved.drop(Drop(two.current, initial.current, Placement.BEFORE))
        assertEquals(two.current, reordered.spaces.first().id)
        assertEquals(moved, UndoMove(moved, reordered).apply(reordered))
    }

    @Test fun essentialsStayInContainerGroups() {
        val pinned = initial.move(a, Shelf.ESSENTIAL).move(b, Shelf.ESSENTIAL).move(c, Shelf.ESSENTIAL)
        val moved = pinned.drop(Drop(b, c, Placement.AFTER))
        assertEquals(listOf(c, b, a), moved.essentials.map { it.id })
        assertSame(moved, moved.drop(Drop(a, b, Placement.AFTER)))
        assertEquals(pinned, UndoMove(pinned, moved).apply(moved))
        val placed = moved.drop(Drop(a, folder.id, Placement.INSIDE))
        assertEquals(folder.id, placed.items.getValue(a).folder)
        assertEquals("one", placed.items.getValue(a).container)
    }

    @Test fun rejectDesktopManagedItemsAndStaleParents() {
        val split = ZenRecord("group", "split", buildJsonObject { put("tabs", listOf(a, b).array()) })
        val live = folder.patch("live" to buildJsonObject { put("kind", "feed") })
        val state = initial.copy(items = initial.items + (split.id to split) + (folder.id to live))
        assertSame(state, state.drop(Drop(a, c, Placement.BEFORE)))
        assertSame(state, state.drop(Drop(c, folder.id, Placement.INSIDE)))
        assertSame(state, state.drop(Drop(c, a, Placement.AFTER)))
        assertSame(state, state.drop(Drop(folder.id, state.current, Placement.INSIDE)))
    }
}
