package app.mellowbrowser.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mellowbrowser.core.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackgroundSyncTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
    private val desktop = Sidebar.fresh().addFolder("Shared")
    private val remote = RemoteSidebar("v3", desktop.items, emptySet(), "1")
    private val initial = Reconcile.plan(Sidebar.fresh(), null, remote, "account", true)
    private val local = Profile(
        sidebar = initial.sidebar.addFolder("Phone"), checkpoint = initial.beforeUpload,
        preferences = Preferences(includeRegular = true, syncMode = SyncMode.TWO_WAY),
    )
    private val sent = ReceivedTab("Desktop", Page("https://example.org/article"))

    private inner class Account : SyncAccount {
        var online = true
        var downloads = 0
        var polls = 0
        var beforeRead: () -> Unit = {}
        var response = remote.copy(records = desktop.addFolder("Desktop").items, modified = "2")
        val uploads = mutableListOf<Changes>()
        override fun connected() = online
        override fun begin() = error("Unexpected sign-in")
        override fun finish(code: String, state: String) = error("Unexpected sign-in")
        override fun download(prior: Checkpoint?, refresh: Boolean): SidebarDownload {
            downloads++
            check(prior != null)
            beforeRead()
            return SidebarDownload(response, SyncCredentials("", "account", "", "")) { changes, guard ->
                guard()
                uploads.add(changes)
            }
        }
        override fun deviceId() = error("Firefox engines are disabled")
        override fun recipients() = error("Unexpected device lookup")
        override fun inbox() = Inbox("local")
        override fun poll() = inbox().add(listOf(sent)).also { polls++ }
        override fun remove(item: ReceivedTab) = error("Unexpected removal")
        override fun send(target: Recipient, page: Page) = error("Unexpected send")
        override fun disconnect() { online = false }
        override fun close() = Unit
    }

    private val account = Account()
    private val scheduled = mutableListOf<Boolean>()
    private val vault = Vault(app, "background-sync-test")
    private val archive = SidebarArchive(app, "background-test-")

    private fun exercise(
        profile: Profile = local, test: suspend (SyncCoordinator) -> Unit,
    ) = runBlocking {
        try {
            vault.save(profile.encode())
            ProfileStore({ Profile.read(checkNotNull(vault.load())) }) { vault.save(it.encode()) }.use { store ->
                withContext(Dispatchers.Main) {
                    val sync = SyncCoordinator(app, account, store, archive) { scheduled += it }
                    try { withTimeout(20_000) { test(sync) } }
                    finally {
                        sync.close()
                        store.awaitSaved()
                    }
                }
            }
        } finally {
            vault.clear()
            archive.clear()
        }
    }

    private suspend fun saved() = withContext(Dispatchers.IO) { Profile.read(checkNotNull(vault.load())) }

    @Test fun coldSyncMergesBothDevicesAndWaitsForTheInboxAndEncryptedSave() = exercise { sync ->
        sync.inBackground()
        val disk = saved()
        assertTrue(disk.syncedAt > 0)
        assertEquals(sync.profile.regular.value, disk)
        assertEquals(setOf("Shared", "Desktop", "Phone"), disk.sidebar.pins().map { it.item.label }.toSet())
        assertTrue(account.uploads.single().upserts.values.any { it.label == "Phone" })
        assertEquals(listOf(sent), sync.delivery.received)
        assertTrue(disk.sidebar.items.values.none { it.url == sent.page.url })
        assertFalse(sync.delivery.busy || sync.busy)
        assertTrue(sync.snapshots.isNotEmpty())
        assertEquals(true, scheduled.last())
        sync.inBackground()
        assertEquals(1, account.downloads)
        assertEquals(1, account.polls)
    }

    @Test fun downloadsOnlyNeverPublishesPhoneEdits() = exercise(
        local.copy(preferences = local.preferences.copy(syncMode = SyncMode.DOWNLOAD)),
    ) { sync ->
        sync.inBackground()
        assertTrue(account.uploads.isEmpty())
        assertTrue(saved().sidebar.items.values.any { it.label == "Desktop" })
        sync.setBackground(false)
        assertEquals(false, scheduled.last())
        sync.setBackground(true)
        assertEquals(true, scheduled.last())
        sync.setMode(SyncMode.PAUSED)
        assertEquals(false, scheduled.last())
        sync.inBackground()
        assertEquals(1, account.downloads)
    }

    @Test fun workerCannotStartAnImportOrUploadFromAPausedProfile() {
        for (profile in listOf(
            local.copy(checkpoint = null),
            local.copy(preferences = local.preferences.copy(syncMode = SyncMode.PAUSED)),
            local.copy(preferences = local.preferences.copy(backgroundSync = false)),
        )) exercise(profile) { sync ->
            sync.inBackground()
            assertEquals(0, account.downloads)
            assertEquals(false, scheduled.last())
            assertEquals(profile, saved())
        }
    }

    @Test fun backoffSurvivesProcessRestart() {
        account.beforeRead = { throw Backoff(3600) }
        lateinit var backedOff: Profile
        exercise { sync ->
            sync.inBackground()
            assertEquals(SyncBlocked.Reason.BACKOFF, sync.problem)
            backedOff = saved()
            assertTrue(backedOff.retryAfter > System.currentTimeMillis())
        }
        exercise(backedOff) { sync ->
            sync.inBackground()
            assertEquals(1, account.downloads)
            assertEquals(0, account.polls)
        }
    }

    @Test fun resetPausesTheScheduleAndPreservesLocalChanges() = exercise { sync ->
        account.response = remote.copy(engine = "new")
        sync.inBackground()
        assertEquals(SyncBlocked.Reason.RESET, sync.problem)
        val state = saved()
        assertEquals(SyncMode.PAUSED, state.preferences.syncMode)
        assertEquals(local.sidebar, state.sidebar)
        assertEquals(false, scheduled.last())
        assertTrue(account.uploads.isEmpty())
    }

    @Test fun foregroundAndRecoveryHavePriorityOverAScheduledRun() = exercise(local.copy(
        syncedAt = System.currentTimeMillis(),
    )) { sync ->
        sync.profile.open()
        sync.setForeground(true)
        sync.profile.regular.value = local
        sync.inBackground()
        sync.setForeground(false)
        val initial = app.recoveryRequested
        try {
            app.recoveryRequested = true
            sync.inBackground()
        } finally { app.recoveryRequested = initial }
        assertEquals(0, account.downloads)
        assertEquals(0, account.polls)
    }

    @Test fun signedOutWorkerDoesNotReadTheProfile() {
        account.online = false
        exercise { sync ->
            sync.inBackground()
            assertFalse(sync.profile.loaded)
            assertEquals(false, scheduled.last())
            assertEquals(0, account.downloads)
        }
    }

    @Test fun disablingBackgroundSyncKeepsTwoWaySyncAvailableInTheWindow() = exercise { sync ->
        sync.profile.open()
        sync.setBackground(false)
        assertEquals(false, scheduled.last())
        sync.inBackground()
        assertEquals(0, account.downloads)
        sync.setForeground(true)
        while (sync.profile.regular.value.syncedAt == 0L || sync.busy) delay(10)
        assertEquals(1, account.downloads)
        assertTrue(account.uploads.single().upserts.values.any { it.label == "Phone" })
        assertFalse(saved().preferences.backgroundSync)
        assertEquals(false, scheduled.last())
        sync.setBackground(true)
        assertEquals(true, scheduled.last())
        sync.setMode(SyncMode.PAUSED)
        assertEquals(false, scheduled.last())
        sync.setForeground(false)
        sync.inBackground()
        assertEquals(1, account.downloads)
    }

    @Test fun reopeningInFlightKeepsEditsAndDoesNotTriggerAnotherExchange() = exercise { sync ->
        val resume = CountDownLatch(1)
        val downloading = CompletableDeferred<Unit>()
        account.beforeRead = {
            downloading.complete(Unit)
            check(resume.await(10, TimeUnit.SECONDS))
        }
        coroutineScope {
            val worker = launch { sync.inBackground() }
            downloading.await()
            try {
                val latest = sync.profile.open().profile
                sync.profile.regular.value = latest.copy(sidebar = latest.sidebar.addFolder("During download"))
                sync.setForeground(true)
                sync.sync()
                sync.inBackground()
                assertTrue(sync.busy)
            } finally { resume.countDown() }
            worker.join()
        }
        yield()
        assertFalse(sync.busy)
        assertTrue(saved().sidebar.items.values.any { it.label == "During download" })
        assertEquals(1, account.downloads)
    }

    @Test fun suspensionDuringDownloadPreventsWritesEvenAfterAQuickReturn() = exercise { sync ->
        sync.suspendSync(true)
        sync.inBackground()
        assertEquals(0, account.downloads)
        sync.suspendSync(false)
        val resume = CountDownLatch(1)
        val downloading = CompletableDeferred<Unit>()
        account.beforeRead = {
            downloading.complete(Unit)
            check(resume.await(10, TimeUnit.SECONDS))
        }
        coroutineScope {
            val worker = launch { sync.inBackground() }
            downloading.await()
            sync.suspendSync(true)
            sync.suspendSync(false)
            resume.countDown()
            worker.join()
        }
        assertEquals(local, saved())
        assertTrue(account.uploads.isEmpty())
        assertFalse(sync.busy)
    }
}
