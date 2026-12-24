package app.mellowbrowser.android

import android.content.Context
import androidx.compose.runtime.*
import app.mellowbrowser.core.*
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import mozilla.appservices.fxaclient.FxaException
import org.mozilla.geckoview.GeckoRuntime

/** All UI transitions and profile replacements are serialized on the main thread. */
internal class SyncCoordinator(
    context: Context,
    private val scope: CoroutineScope,
    private val runtime: GeckoRuntime,
    val library: FirefoxLibrary,
    private val read: () -> Profile,
    private val save: (Profile) -> Unit,
) {
    private val account = MozillaAccount(context)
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
    private val archive = SidebarArchive(context)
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
        suspended = value
        if (value) { queued?.cancel(); timer?.cancel(); delivery.reset() }
        else if (foreground) schedule(resumed = true)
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
        if (!paused) sync() else timer?.cancel()
    }

    fun restore(entry: Snapshot) {
        if (busy) return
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
                val live = read()
                save(live.copy(sidebar = saved, checkpoint = null, syncedAt = 0,
                    preferences = live.preferences.copy(syncMode = if (connected) SyncMode.PAUSED else SyncMode.DOWNLOAD)))
                pending = null
                blocked = null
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
                signingIn = AccountPage(runtime, url, ::receivedCode) {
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

    private fun schedule(resumed: Boolean = false) {
        timer?.cancel()
        timer = null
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
        scope.launch {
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
                        if (!review && !fresh && foreground && canDeliver) delivery.refresh(automatic = true)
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
                snapshots = archive.list()
                busy = false
                schedule()
            }
        }
    }

    private suspend fun synchronize(refresh: Boolean, review: Boolean, fresh: Boolean): SyncCredentials {
        val prior = if (fresh) null else read().checkpoint
        val (client, remote, credentials) = withContext(Dispatchers.IO) {
            val credentials = account.credentials(refresh)
            val client = Storage.connect(Https, credentials)
            Triple(client, client.download(prior), credentials)
        }
        val state = read()
        val plan = withContext(Dispatchers.Default) {
            Reconcile.plan(state.sidebar, prior, remote, credentials.keyId, state.preferences.includeRegular)
        }
        val outgoing = plan.outgoing(state.preferences.syncMode, preview = review || prior == null)
        withContext(Dispatchers.IO) {
            if (prior == null) {
                archive.remember(state.sidebar, beforeImport = true)
            } else if (plan.sidebar.items != state.sidebar.items || outgoing.size > 0) {
                if (plan.changes.deletions.isNotEmpty()) {
                    val last = Reconcile.plan(state.sidebar, null, RemoteSidebar(prior.engine,
                        prior.records, emptySet(), "0"), prior.account, prior.includeRegular)
                    archive.remember(last.sidebar)
                }
                archive.remember(state.sidebar)
            }
        }
        // Never overwrite an edit made while merging a large desktop collection.
        if (read().sidebar != state.sidebar) throw SyncBlocked(SyncBlocked.Reason.RACE)
        if (suspended) throw CancellationException()
        val now = System.currentTimeMillis()
        val local = read()
        val prefs = if (prior == null) local.preferences.copy(syncMode = SyncMode.DOWNLOAD) else local.preferences
        save(plan.applyTo(local.copy(preferences = prefs), false, now))
        if (review) {
            reviewed = plan.sidebar
            pending = plan.pending()
        }
        if (outgoing.size > 0) {
            withContext(Dispatchers.IO) { client.upload(outgoing) }
            val live = read()
            save(live.copy(
                sidebar = live.sidebar.copy(removed = live.sidebar.removed - plan.changes.deletions),
                checkpoint = plan.confirmed(now),
            ))
        }
        return credentials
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
        is FxaException -> SyncBlocked.Reason.AUTH
        is IOException -> SyncBlocked.Reason.NETWORK
        else -> SyncBlocked.Reason.DAMAGED
    }

    fun close() {
        foreground = false
        cancelLogin()
        timer?.cancel()
        queued?.cancel()
        CoroutineScope(Dispatchers.IO).launch { account.close() }
    }
}
