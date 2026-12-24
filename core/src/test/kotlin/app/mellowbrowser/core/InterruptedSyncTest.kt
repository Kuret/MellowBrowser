package app.mellowbrowser.core

import kotlin.test.*

class InterruptedSyncTest {
    private val source = Sidebar.fresh().open("https://example.org/news").open("https://example.org/weather")
    private val first = source.normal.first()
    private val second = source.normal.last()
    private val prefs = Preferences(syncMode = SyncMode.TWO_WAY, includeRegular = true)
    private val start = sync(Profile(preferences = prefs), source).applyTo(Profile(preferences = prefs), false, 10)
    private fun sync(profile: Profile, remote: Sidebar, deleted: Set<String> = emptySet()) =
        Reconcile.plan(profile.sidebar, profile.checkpoint, RemoteSidebar("v3", remote.items, deleted, "1"),
            "account", true, 1_000L)

    @Test fun offlineChangesSurviveProcessDeathBeforeOrAfterTheServerCommit() {
        val edited = start.closeTab(first.id).let { it.copy(sidebar = it.sidebar.addFolder("Local")) }
        val plan = sync(edited, source)
        val restored = Profile.read(plan.stageUpload(edited).encode())
        assertNull(restored.checkpoint!!.modified)
        assertEquals(10, restored.syncedAt)
        assertEquals(setOf(first.id), restored.checkpoint.unconfirmedDeletes)
        val retry = sync(restored, source)
        assertEquals(plan.changes, retry.changes)
        val accepted = sync(restored, plan.sidebar, setOf(first.id))
        assertEquals(0, accepted.changes.size)
        assertEquals(plan.sidebar.items, accepted.sidebar.items)
        assertTrue(accepted.sidebar.removed.isEmpty())
        assertTrue(accepted.beforeUpload.unconfirmedDeletes.isEmpty())
    }

    @Test fun undoAfterLostReceiptUsesANewTabIdentityRegardlessOfServerState() {
        val edited = start.closeTab(first.id)
        val plan = sync(edited, source)
        val restored = Profile.read(plan.stageUpload(edited).encode())
        val reopened = restored.reopen(restored.closed.single())!!
        val id = reopened.sidebar.active!!.id
        assertNotEquals(first.id, id)
        for (committed in listOf(true, false)) {
            val result = if (committed) sync(reopened, plan.sidebar, setOf(first.id)) else sync(reopened, source)
            assertEquals(listOf(id), result.sidebar.normal.filter { it.url == first.url }.map { it.id })
            assertEquals(id, result.changes.upserts.getValue(id).id)
            assertEquals(!committed, first.id in result.changes.deletions)
            assertEquals(1, result.sidebar.space.children.count { it == id })
            assertFalse(first.id in result.sidebar.space.children)
            val finished = result.applyTo(reopened, true, 2_000)
            assertEquals(0, sync(finished, result.sidebar).changes.size)
        }
    }

    @Test fun aReceiptCannotClearSubsequentOfflineWorkOrAnotherAccountsCheckpoint() {
        val edited = start.closeTab(first.id)
        val plan = sync(edited, source)
        val newer = plan.stageUpload(edited).closeTab(second.id)
        val live = newer.copy(sidebar = newer.sidebar.addFolder("Another change"))
        val acknowledged = plan.acknowledge(live, 20)
        assertEquals(setOf(second.id), acknowledged.sidebar.removed)
        assertEquals(20, acknowledged.syncedAt)
        val pending = sync(acknowledged, plan.sidebar)
        assertEquals("Another change", pending.pending().added.single().label)
        assertEquals(setOf(second.id), pending.changes.deletions)
        assertEquals(SyncBlocked.Reason.RACE, assertFailsWith<SyncBlocked> {
            plan.acknowledge(live.copy(checkpoint = null), 20)
        }.reason)
        assertFailsWith<IllegalArgumentException> { plan.stageUpload(edited.copy(preferences = Preferences())) }
    }

    @Test fun repeatedImportsAndConflictingMovesConvergeWithoutDuplicateParentEntries() {
        val places = source.createSpace("Only on desktop", null).addFolder("Work")
        val owner = places.current
        val folder = places.pins().single().item.id
        val firstPass = sync(Profile(), places)
        val repeated = sync(Profile(sidebar = firstPass.sidebar), places)
        assertEquals(firstPass, repeated)
        assertEquals(0, repeated.changes.size)
        val phone = firstPass.sidebar.move(first.id, Shelf.ESSENTIAL).rename(first.id, "Phone title")
        val desktop = places.move(first.id, Shelf.PINNED, owner, folder)
        val synced = sync(start.copy(sidebar = phone, checkpoint = firstPass.beforeUpload), desktop)
        val merged = synced.sidebar.items.getValue(first.id)
        assertEquals(owner, merged.space)
        assertEquals(folder, merged.folder)
        assertEquals("Phone title", merged.label)
        assertTrue(synced.sidebar.essentials.none { it.id == first.id })
        assertEquals(listOf(folder), synced.sidebar.items.values.filter { first.id in it.children }.map { it.id })
        val next = synced.applyTo(start, true, 20)
        assertEquals(0, sync(next, synced.sidebar).changes.size)
    }
}
