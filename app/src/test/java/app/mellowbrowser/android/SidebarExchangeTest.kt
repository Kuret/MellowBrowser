package app.mellowbrowser.android

import app.mellowbrowser.core.*
import java.io.IOException
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SidebarExchangeTest {
    private val source = Sidebar.fresh().open("https://example.org/")
    private val remote = RemoteSidebar("v3", source.items, emptySet(), "1")
    private val original = Reconcile.plan(Sidebar.fresh(), null, remote, "account", true)
    private var state = Profile(
        sidebar = original.sidebar.addFolder("Local"),
        preferences = Preferences(syncMode = SyncMode.TWO_WAY, includeRegular = true),
        checkpoint = original.beforeUpload,
    )
    private var disk = state
    private var writes = 0
    private val backups = mutableListOf<Sidebar>()

    private fun exchange(
        flush: suspend () -> Unit = { disk = state },
        backup: (Sidebar, Boolean) -> Unit = { sidebar, _ -> backups += sidebar },
    ) = SidebarExchange({ state }, { state = it }, flush, backup)

    private suspend fun sync(
        exchange: SidebarExchange = exchange(), review: Boolean = false, fresh: Boolean = false,
        checkActive: () -> Unit = {}, write: (Changes, () -> Unit) -> Unit = { _, guard -> guard() },
    ) = exchange.apply(if (fresh) null else state.checkpoint, remote, "account", review, checkActive) { changes, guard ->
        write(changes, guard)
        writes++
    }

    @Test fun uploadWaitsForLocalStorageAndKeepsLaterChanges() = runBlocking {
        state = state.closeTab(source.active!!.id)
        val edited = state
        val plan = sync { outgoing, guard ->
            guard()
            assertEquals(2, backups.size)
            assertTrue(source.active!!.id in backups.first().items)
            assertEquals(edited.sidebar, backups.last())
            assertEquals(state, disk)
            assertEquals(outgoing.deletions, disk.checkpoint!!.unconfirmedDeletes)
            assertNull(disk.checkpoint!!.modified)
            state = state.copy(sidebar = state.sidebar.addFolder("While uploading"))
        }
        assertEquals(1, writes)
        assertEquals(state, disk)
        assertEquals("While uploading", state.sidebar.pins().last().item.label)
        assertEquals(plan.confirmed(state.syncedAt), state.checkpoint)
        assertTrue(state.sidebar.removed.isEmpty())
    }

    @Test fun neitherBackupFailureNorLocalWriteFailureCanPublishChanges() = runBlocking {
        val edited = state
        try {
            sync(exchange(backup = { _, _ -> throw IOException("Backup unavailable") }))
            fail("Missing backup")
        } catch (_: IOException) {}
        assertEquals(edited, state)
        try {
            sync(exchange(flush = { throw ProfileWriteFailure() }))
            fail("Unconfirmed profile")
        } catch (_: ProfileWriteFailure) {}
        assertEquals(edited.sidebar, state.sidebar)
        assertEquals(0, writes)
    }

    @Test fun anEditDuringBackupOrSaveInvalidatesTheOutgoingPlan() = runBlocking {
        for (duringBackup in listOf(true, false)) {
            val label = "Changed $duringBackup"
            fun edit() { state = state.copy(sidebar = state.sidebar.addFolder(label)) }
            val session = exchange(flush = { if (!duringBackup) edit() }, backup = { _, _ -> if (duringBackup) edit() })
            try {
                sync(session)
                fail("Stale plan")
            } catch (e: SyncBlocked) {
                assertEquals(SyncBlocked.Reason.RACE, e.reason)
            }
            assertEquals(label, state.sidebar.pins().last().item.label)
            assertEquals(0, writes)
        }
    }

    @Test fun enteringRecoveryBeforeTheLastBatchStopsTheCommit() = runBlocking {
        var interrupted = false
        try {
            sync(checkActive = { if (interrupted) throw CancellationException() }) { _, guard ->
                guard()
                interrupted = true
                guard()
            }
            fail("Upload continued while suspended")
        } catch (_: CancellationException) {}
        assertEquals(0, writes)
        assertEquals(source.items, disk.checkpoint!!.records)
        assertEquals("Local", disk.sidebar.pins().single().item.label)
    }

    @Test fun reviewAndRepeatedFreshImportsCannotUploadEvenFromTwoWayMode() = runBlocking {
        assertEquals("Local", sync(review = true).pending().added.single().label)
        val previous = state.sidebar
        sync(fresh = true)
        assertEquals(previous, backups.last())
        assertEquals(SyncMode.DOWNLOAD, state.preferences.syncMode)
        assertEquals(source.items, state.sidebar.items)
        val once = state.sidebar
        sync(fresh = true)
        assertEquals(once, state.sidebar)
        assertEquals(state, disk)
        assertEquals(0, writes)
    }
}
