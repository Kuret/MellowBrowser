package app.mellowbrowser.core

import kotlinx.serialization.json.*
import kotlin.test.*

class ReconcileTest {
    private val one = Sidebar.fresh().open("https://music.example")
    private val pinned = one.move(one.active!!.id, Shelf.PINNED)
    private val desktop = pinned.addFolder("News").open("https://zen.example")
    private val account = "one"
    private fun snapshot(items: Records = desktop.items, removed: Set<String> = emptySet()) =
        RemoteSidebar("v3", items, removed, "42.45")
    private fun restore(normal: Boolean = false, remote: RemoteSidebar = snapshot()) =
        Reconcile.plan(Sidebar.fresh(), null, remote, account, normal)
    private fun sync(first: Plan, edited: Sidebar, remote: RemoteSidebar = snapshot(), now: Long = 1_000L) =
        Reconcile.plan(edited, first.confirmed(now), remote, account, first.beforeUpload.includeRegular, now)

    @Test fun firstImportIsReadOnlyWithNoGhostHomeOrSelectedSite() {
        val first = restore()
        assertEquals(0, first.changes.size)
        assertEquals(desktop.spaces, first.sidebar.spaces)
        assertNull(first.sidebar.active)
        assertTrue(first.sidebar.normal.isEmpty())
        assertEquals(2, first.sidebar.pins().size)
        assertEquals(0, sync(first, first.sidebar).changes.size)
        assertEquals(desktop.normal, restore(true).sidebar.normal)
    }

    @Test fun regularTabsStayLocalEvenWhenAParentIsEdited() {
        val first = restore()
        val withTab = first.sidebar.open("https://never-upload.example")
        assertEquals(0, sync(first, withTab).changes.size)
        val change = sync(first, withTab.addFolder("Reading"))
        assertEquals(2, change.changes.size)
        val written = change.changes.upserts.getValue(desktop.current)
        assertTrue(desktop.active!!.id in written.children)
        assertFalse(withTab.active!!.id in written.children)
        assertEquals(withTab.active, change.sidebar.active)
        val after = change.confirmed(2000)
        assertEquals(0, sync(change, change.sidebar, snapshot(after.records)).changes.size)
    }

    @Test fun explicitUnpinDoesNotLeakALocalAddressIntoTheSharedPin() {
        val first = restore()
        val pin = pinned.active!!
        val phone = Profile(sidebar = first.sidebar.navigate(pin.id, "https://local.example", "Away"),
            checkpoint = first.confirmed(1000))
        val moved = phone.moveTab(pin.id, Shelf.TAB)
        assertNotEquals(pin.id, moved.active!!.id)
        assertEquals("https://local.example", moved.active!!.url)
        val change = sync(first, moved)
        assertEquals(setOf(pin.id), change.changes.deletions)
        assertFalse(change.changes.upserts.toString().contains("local.example"))
        val next = sync(change, change.sidebar, snapshot(change.confirmed(2000).records))
        assertEquals(moved.active, next.sidebar.active)
        assertEquals(0, next.changes.size)
    }

    @Test fun droppingASharedPinKeepsLocalVisitsOutOfSyncAndPreservesSelection() {
        val first = restore()
        val pin = pinned.active!!
        val local = first.sidebar.open("https://one.example").open("https://two.example")
        val anchor = local.normal.first()
        val phone = Profile(sidebar = local.navigate(pin.id, "https://local.example", "Away"),
            checkpoint = first.confirmed(1000))
        val moved = phone.drop(Drop(pin.id, anchor.id, Placement.AFTER))
        assertEquals(local.active, moved.active)
        assertEquals(listOf(anchor.url, "https://local.example", local.active!!.url), moved.normal.map { it.url })
        assertFalse(pin.id in moved.items)
        val change = sync(first, moved)
        assertEquals(setOf(pin.id), change.changes.deletions)
        assertFalse(change.changes.upserts.toString().contains("local.example"))
        val after = sync(change, change.sidebar, snapshot(change.confirmed(2000).records))
        assertEquals(moved.normal, after.sidebar.normal)
        assertEquals(0, after.changes.size)
        val selected = phone.copy(sidebar = phone.sidebar.select(pin.id))
        val firstRow = selected.drop(Drop(pin.id, local.current, Placement.REGULAR))
        assertEquals("https://local.example", firstRow.active!!.url)
        assertEquals(firstRow.active, firstRow.normal.first())
        val all = selected.copy(preferences = Preferences(includeRegular = true), checkpoint = restore(true).confirmed(1000))
        val regular = all.drop(Drop(pin.id, anchor.id, Placement.BEFORE))
        assertEquals(pin.id, regular.active!!.id)
        assertFalse(pin.id in regular.removed)
        assertEquals(all.sidebar, UndoMove(all.sidebar, regular).apply(regular))
    }

    @Test fun newPinArrivesWithParentAndVisitingOtherPagesStaysLocal() {
        val first = restore()
        val open = first.sidebar.open("https://news.example")
        val id = open.active!!.id
        val folder = open.pins().last().item
        val moved = open.move(id, Shelf.PINNED, folder = folder.id).navigate(id, "https://local.example", "Away")
        val plan = sync(first, moved)
        assertEquals(setOf(folder.id, id), plan.changes.upserts.keys)
        assertEquals("https://news.example", plan.changes.upserts[id]!!.url)
        assertEquals("https://local.example", plan.sidebar.page(plan.sidebar.active!!).url)
        assertFalse(plan.changes.upserts.toString().contains("local.example"))
    }

    @Test fun concurrentDesktopAndPhoneEditsSurviveOnDifferentFields() {
        val first = restore()
        val phone = first.sidebar.editSpace(desktop.current, "Work", "🏠", null).addFolder("Phone")
        val other = desktop.addFolder("Remote")
        val serverSpace = other.space.patch("theme" to buildJsonObject { put("gradient", true) })
        val plan = sync(first, phone, snapshot(other.items + (desktop.current to serverSpace)))
        assertEquals("Work", plan.sidebar.space.label)
        assertEquals(serverSpace.data["theme"], plan.sidebar.space.data["theme"])
        assertEquals(setOf("Phone", "Remote", "News"), plan.sidebar.pins().filter { it.item.kind == "folder" }
            .map { it.item.label }.toSet())
        assertTrue(plan.sidebar.space.children.containsAll(other.space.children))
    }

    @Test fun disappearingRowsNeverCauseTombstones() {
        val first = restore()
        val missing = first.sidebar.copy(items = first.sidebar.items - one.active!!.id)
        val conservative = sync(first, missing)
        assertEquals(0, conservative.changes.size)
        assertEquals(pinned.active, conservative.sidebar.items[one.active!!.id])
        val deliberate = sync(first, first.sidebar.remove(one.active!!.id))
        assertEquals(setOf(one.active!!.id), deliberate.changes.deletions)
        val alreadyDeleted = Reconcile.plan(deliberate.sidebar, deliberate.confirmed(1000), snapshot(), account, false, 2000)
        assertNull(alreadyDeleted.sidebar.items[one.active!!.id])
        assertEquals(0, alreadyDeleted.changes.size)
    }

    @Test fun aRemoteDeleteNeverRecreatesALocallyEditedPin() {
        val first = restore()
        val id = one.active!!.id
        val phone = first.sidebar.rename(id, "New name")
        val plan = sync(first, phone, snapshot(desktop.remove(id).items, setOf(id)))
        assertNull(plan.sidebar.items[id])
        assertEquals(0, plan.changes.size)
    }

    @Test fun aRemoteEditVetoesDeletionOfBothTabAndParentReference() {
        val first = restore()
        val id = pinned.active!!.id
        val remote = desktop.rename(id, "Updated on desktop")
        val plan = sync(first, first.sidebar.remove(id), snapshot(remote.items))
        assertEquals(0, plan.changes.size)
        assertEquals("Updated on desktop", plan.sidebar.items.getValue(id).label)
        assertTrue(id in plan.sidebar.space.children)
    }

    @Test fun simultaneousMovesNeverLeaveATabInTwoFolders() {
        val folders = desktop.addFolder("Other")
        val first = restore(remote = snapshot(folders.items))
        val id = pinned.active!!.id
        val (left, right) = folders.pins().filter { it.item.kind == "folder" }.map { it.item.id }
        val local = first.sidebar.move(id, Shelf.PINNED, folder = left)
        val remote = folders.move(id, Shelf.PINNED, folder = right)
        val plan = sync(first, local, snapshot(remote.items))
        assertEquals(0, plan.changes.size)
        assertEquals(right, plan.sidebar.items.getValue(id).folder)
        assertFalse(id in plan.sidebar.items.getValue(left).children)
    }

    @Test fun deletingASpaceOnDesktopDoesNotDiscardLocalOnlyTabs() {
        val other = desktop.createSpace("Temporarily here", "X")
        val first = restore(remote = snapshot(other.items))
        val local = first.sidebar.open("https://private.example", other.current)
        val plan = sync(first, local, snapshot())
        assertEquals(0, plan.changes.size)
        assertEquals("https://private.example", plan.sidebar.normal.single().url)
        assertEquals(desktop.current, plan.sidebar.normal.single().space)
        assertEquals(0, sync(plan, plan.sidebar).changes.size)
    }

    @Test fun desktopFolderDeletionStopsAnOrphanedUpload() {
        val first = restore()
        val target = first.sidebar.pins().last().item.id
        val added = first.sidebar.open("https://reading.example")
        val moved = added.move(added.active!!.id, Shelf.PINNED, folder = target)
        val remote = desktop.remove(target)
        val error = assertFailsWith<SyncBlocked> { sync(first, moved, snapshot(remote.items)) }
        assertEquals(SyncBlocked.Reason.PARENT, error.reason)
    }

    @Test fun unknownRecordsRemainUnmodified() {
        val future = ZenRecord("extra", "nextFeature", buildJsonObject { put("x", 123) })
        val remote = snapshot(desktop.items + ("extra" to future))
        val first = restore(remote = remote)
        val plan = sync(first, first.sidebar.addFolder("Projects"), remote)
        assertEquals(future, plan.sidebar.items[future.id])
        assertFalse(plan.changes.upserts.containsKey(future.id))
        assertFalse(plan.sidebar.canRemove(future.id))
    }

    @Test fun rejectsAnEmptyAccountAnEngineResetAndAMassDeletion() {
        val first = restore()
        assertFailsWith<SyncBlocked> { restore(remote = snapshot(emptyMap())) }
        assertFailsWith<SyncBlocked> { sync(first, first.sidebar, snapshot().copy(engine = "reset")) }
        assertFailsWith<SyncBlocked> { Reconcile.plan(first.sidebar, first.beforeUpload, snapshot(), "two", false) }
        val lots = (1..10).fold(desktop) { s, n -> s.open("https://example.com/$n") }
        val full = restore(true, snapshot(lots.items))
        val closed = lots.normal.take(6).fold(full.sidebar) { s, item -> s.remove(item.id) }
        assertFailsWith<SyncBlocked> { sync(full, closed, snapshot(lots.items)) }
        assertFailsWith<SyncBlocked> { sync(full, full.sidebar) }
    }
}
