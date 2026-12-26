package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.*
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import mozilla.appservices.fxaclient.FxaException

/** All UI transitions and profile replacements are serialized on the main thread. */
internal class SyncCoordinator(
    private val app: MellowBrowser,
    private val account: SyncAccount = MozillaAccount(app),
    private val store: ProfileStore = app.store,
    private val archive: SidebarArchive = SidebarArchive(app),
    private val scheduleBackground: (Boolean) -> Unit = app.background::sync,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val profile = SyncProfile(store)
    val library = app.library
    private fun read() = profile.regular.value
    private fun save(value: Profile) = profile.save(value)
    private suspend fun awaitSaved() = store.awaitSaved()
    var connected by mutableStateOf(account.connected())
        private set
    var disconnecting by mutableStateOf(false)
        private set
    var signingIn by mutableStateOf<AccountPage?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<SyncBlocked.Reason?>(null)
        private set
    private val exchange = SidebarExchange(::read, ::save, ::awaitSaved, archive::remember)
    @Volatile private var interruptions = 0L
    var snapshots by mutableStateOf(archive.list())
        private set
    var pending by mutableStateOf<PendingSidebar?>(null)
        private set
    var blocked by mutableStateOf<SyncBlocked?>(null)
        private set
    private var reviewed: Sidebar? = null
    var suspended by mutableStateOf(false)
        private set
    private val paused get() = suspended || read().preferences.syncMode == SyncMode.PAUSED
    val canDeliver get() = connected && !disconnecting && !paused && read().retryAfter <= System.currentTimeMillis()
    val delivery = TabDelivery(account, scope) { canDeliver }

    fun suspendSync(value: Boolean) {
        if (value && !suspended) interruptions++
        suspended = value
        if (value) { queued?.cancel(); timer?.cancel(); delivery.reset() }
        else if (foreground) schedule(resumed = true)
    }

    fun setBackground(enabled: Boolean) {
        if (busy || suspended || !profile.loaded) return
        val state = read()
        save(state.copy(preferences = state.preferences.copy(backgroundSync = enabled)))
        updateSchedule()
    }

    fun setMode(mode: SyncMode) {
        if (busy || suspended || !connected) return
        val state = read()
        if (mode == SyncMode.PAUSED) delivery.reset()
        if (mode == SyncMode.TWO_WAY && (pending == null || state.sidebar != reviewed || state.checkpoint == null)) {
            problem = SyncBlocked.Reason.RACE
            return
        }
        queued?.cancel()
        pending = null
        reviewed = null
        save(state.copy(preferences = state.preferences.copy(syncMode = mode)))
        if (!paused) sync() else schedule()
    }

    suspend fun startupBackup(entry: Snapshot): Profile = withContext(Dispatchers.IO) {
        archive.recover(entry, connected)
    }

    fun restore(entry: Snapshot) {
        if (busy || suspended) return
        busy = true
        queued?.cancel()
        scope.launch {
            try {
                val state = read()
                val saved = withContext(Dispatchers.IO) {
                    val previous = archive.read(entry)
                    archive.remember(state.sidebar)
                    previous
                }
                if (state.sidebar != read().sidebar) throw SyncBlocked(SyncBlocked.Reason.RACE)
                if (suspended) throw CancellationException()
                delivery.reset()
                pending = null
                reviewed = null
                blocked = null
                save(read().restoreSidebar(saved, connected))
                awaitSaved()
                problem = null
            } catch (e: Exception) {
                problem = failure(e)
            } finally {
                snapshots = archive.list()
                busy = false
                schedule()
            }
        }
    }

    fun clearCopies() {
        if (busy) return
        busy = true
        scope.launch {
            try { withContext(Dispatchers.IO) { archive.clear() } }
            finally {
                snapshots = archive.list()
                busy = false
                schedule()
            }
        }
    }
    private var timer: Job? = null
    private var queued: Job? = null
    private var foreground = false

    fun begin() {
        if (connected || busy || suspended) return
        busy = true
        problem = null
        scope.launch {
            try {
                val url = withContext(Dispatchers.IO) { account.begin() }
                signingIn = AccountPage(app.runtime, url, ::receivedCode) {
                    cancelLogin()
                    problem = SyncBlocked.Reason.AUTH
                }.also { it.start() }
            } catch (e: Exception) {
                cancelLogin()
                problem = failure(e)
            }
        }
    }

    fun cancelLogin() {
        signingIn?.close()
        signingIn = null
        busy = false
    }

    private fun receivedCode(code: String, state: String) {
        signingIn?.close()
        signingIn = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { account.finish(code, state) }
                connected = true
            } catch (e: Exception) {
                problem = failure(e)
            } finally {
                busy = false
            }
            if (connected) sync()
        }
    }

    fun setForeground(value: Boolean) {
        foreground = value
        if (!value) queued?.cancel()
        schedule(resumed = value)
    }

    private fun updateSchedule() {
        if (!suspended && profile.loaded) scheduleBackground(read().backgroundSyncEnabled(connected))
    }

    private fun schedule(resumed: Boolean = false) {
        timer?.cancel()
        timer = null
        updateSchedule()
        if (busy) return
        val wait = read().nextSyncDelay(System.currentTimeMillis(), connected && !disconnecting,
            foreground, suspended, resumed) ?: return
        timer = scope.launch {
            delay(wait)
            snapshotFlow { busy }.first { !it }
            if (foreground && connected && !paused && read().checkpoint != null) sync()
        }
    }

    fun edited() {
        pending = null
        reviewed = null
        if (!connected || !foreground || paused || read().checkpoint == null) return
        queued?.cancel()
        queued = scope.launch {
            delay(10_000)
            snapshotFlow { busy }.first { !it }
            if (foreground && connected && !paused && read().checkpoint != null) sync()
        }
    }

    fun sync() = start()

    fun review() = start(review = true)

    fun freshImport() = start(fresh = true)

    private fun start(review: Boolean = false, fresh: Boolean = false) {
        scope.launch { runSync(review, fresh, background = false) }
    }

    suspend fun inBackground() {
        if (!connected) {
            scheduleBackground(false)
            return
        }
        fun unavailable() = foreground || suspended || busy || app.recoveryRequested || pending != null || store.failed
        if (unavailable()) return
        profile.open()
        if (unavailable()) return
        if (!read().backgroundSyncEnabled(connected)) {
            updateSchedule()
            return
        }
        if (!read().backgroundSyncDue(System.currentTimeMillis())) return
        runSync(review = false, fresh = false, background = true)
    }

    private suspend fun runSync(review: Boolean, fresh: Boolean, background: Boolean) {
        if (busy || !connected || suspended || (paused && !fresh)) return
        if (review || fresh) queued?.cancel()
        pending = null
        reviewed = null
        blocked = null
        if (read().retryAfter > System.currentTimeMillis()) {
            problem = SyncBlocked.Reason.BACKOFF
            schedule()
            return
        }
        timer?.cancel()
        busy = true
        problem = null
        var refreshed = false
        var retried = false
        try {
            while (true) {
                try {
                    val credentials = synchronize(refreshed, review, fresh)
                    if (!paused && !review && !fresh && read().preferences.firefoxEngines().isNotEmpty()) {
                        val device = withContext(Dispatchers.IO) { account.deviceId() }
                        if (!paused) library.synchronize(credentials, device, read())
                    }
                    if (!review && !fresh && canDeliver) {
                        if (background) coroutineScope { delivery.refresh(automatic = true, owner = this) }
                        else if (foreground) delivery.refresh(automatic = true)
                    }
                    break
                } catch (e: SyncBlocked) {
                    when {
                        e.reason == SyncBlocked.Reason.AUTH && !refreshed -> refreshed = true
                        e.reason == SyncBlocked.Reason.RACE && !retried -> retried = true
                        else -> throw e
                    }
                }
            }
        } catch (e: Backoff) {
            save(read().copy(retryAfter = System.currentTimeMillis() + e.seconds.coerceAtMost(604_800L) * 1000))
            problem = SyncBlocked.Reason.BACKOFF
        } catch (e: Exception) {
            problem = failure(e)
            if (e is SyncBlocked && e.reason in setOf(SyncBlocked.Reason.DELETIONS, SyncBlocked.Reason.RESET)) {
                blocked = e
                queued?.cancel()
                save(read().copy(preferences = read().preferences.copy(syncMode = SyncMode.PAUSED)))
            }
        } finally {
            try {
                if (background) awaitSaved()
            } finally {
                snapshots = archive.list()
                busy = false
                schedule()
            }
        }
    }

    private suspend fun synchronize(refresh: Boolean, review: Boolean, fresh: Boolean): SyncCredentials {
        val turn = interruptions
        if (suspended) throw CancellationException()
        val prior = if (fresh) null else read().checkpoint
        val batch = withContext(Dispatchers.IO) { account.download(prior, refresh) }
        val plan = exchange.apply(prior, batch.remote, batch.credentials.keyId, review, {
            if (turn != interruptions) throw CancellationException()
        }, batch.upload)
        if (review) {
            reviewed = plan.sidebar
            pending = plan.pending()
        }
        return batch.credentials
    }

    fun disconnect() {
        if (busy) return
        busy = true
        disconnecting = true
        timer?.cancel()
        delivery.reset()
        queued?.cancel()
        scope.launch {
            try {
                library.disconnect()
                withContext(Dispatchers.IO) { account.disconnect() }
                connected = false
                val local = read()
                save(local.copy(
                    sidebar = local.sidebar.copy(removed = emptySet()),
                    checkpoint = null, syncedAt = 0, retryAfter = 0,
                    preferences = local.preferences.copy(
                        syncMode = SyncMode.DOWNLOAD, includeRegular = false, syncBookmarks = false, syncHistory = false, syncTabs = false,
                    ),
                ))
                pending = null
                blocked = null
                problem = null
            } catch (e: Exception) {
                problem = failure(e)
            } finally {
                busy = false
                disconnecting = false
                schedule()
            }
        }
    }

    private fun failure(e: Exception) = when (e) {
        is CancellationException -> throw e
        is SyncBlocked -> e.reason
        is ProfileWriteFailure -> SyncBlocked.Reason.STORAGE
        is FxaException -> SyncBlocked.Reason.AUTH
        is IOException -> SyncBlocked.Reason.NETWORK
        else -> SyncBlocked.Reason.DAMAGED
    }

    fun close() {
        interruptions++
        foreground = false
        cancelLogin()
        timer?.cancel()
        queued?.cancel()
        scope.cancel()
        CoroutineScope(Dispatchers.IO).launch { account.close() }
    }
}
