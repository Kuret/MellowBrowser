package app.mellowbrowser.android

import android.content.Context
import androidx.compose.runtime.*
import app.mellowbrowser.core.*
import java.io.IOException
import kotlinx.coroutines.*
import mozilla.appservices.fxaclient.FxaException
import org.mozilla.geckoview.GeckoRuntime

/** All UI transitions and profile replacements are serialized on the main thread. */
internal class SyncCoordinator(
    context: Context,
    private val scope: CoroutineScope,
    private val runtime: GeckoRuntime,
    private val backup: Vault,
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
    var hasBackup by mutableStateOf(backup.exists())
        private set
    private var timer: Job? = null
    private var queued: Job? = null
    private var foreground = false

    fun begin() {
        if (connected || busy) return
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
        timer?.cancel()
        if (!value) {
            queued?.cancel()
            return
        }
        timer = scope.launch {
            while (isActive) {
                if (connected && read().checkpoint != null && System.currentTimeMillis() - read().syncedAt > 60_000) {
                    sync()
                }
                delay(5 * 60_000L)
            }
        }
    }

    fun edited() {
        if (!connected || !foreground || read().checkpoint == null) return
        queued?.cancel()
        queued = scope.launch {
            delay(10_000)
            while (busy) delay(1000)
            sync()
        }
    }

    fun sync() {
        if (busy || !connected) return
        if (read().retryAfter > System.currentTimeMillis()) {
            problem = SyncBlocked.Reason.BACKOFF
            return
        }
        busy = true
        problem = null
        scope.launch {
            var refreshed = false
            var retried = false
            try {
                while (true) {
                    try {
                        val credentials = synchronize(refreshed)
                        if (read().preferences.firefoxEngines().isNotEmpty()) {
                            val device = withContext(Dispatchers.IO) { account.deviceId() }
                            library.synchronize(credentials, device, read())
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
            } finally {
                busy = false
            }
        }
    }

    private suspend fun synchronize(refresh: Boolean): SyncCredentials {
        val prior = read().checkpoint
        val (client, remote, credentials) = withContext(Dispatchers.IO) {
            val credentials = account.credentials(refresh)
            val client = Storage.connect(Https, credentials)
            Triple(client, client.download(prior), credentials)
        }
        val state = read()
        val plan = withContext(Dispatchers.Default) {
            Reconcile.plan(state.sidebar, prior, remote, credentials.keyId, state.preferences.includeRegular)
        }
        if (prior == null) {
            withContext(Dispatchers.IO) { backup.save(state.encode()) }
            hasBackup = true
        }
        // Never overwrite an edit made while merging a large desktop collection.
        if (read().sidebar != state.sidebar) throw SyncBlocked(SyncBlocked.Reason.RACE)
        save(read().copy(sidebar = plan.sidebar, checkpoint = plan.beforeUpload))
        withContext(Dispatchers.IO) { client.upload(plan.changes) }
        val now = System.currentTimeMillis()
        val live = read()
        val remaining = live.sidebar.removed - plan.changes.deletions
        save(live.copy(
            sidebar = live.sidebar.copy(removed = remaining),
            checkpoint = plan.confirmed(now),
            syncedAt = now,
            retryAfter = 0,
        ))
        return credentials
    }

    fun disconnect(restore: Boolean = false) {
        if (busy) return
        busy = true
        disconnecting = true
        queued?.cancel()
        scope.launch {
            try {
                val previous = if (restore) withContext(Dispatchers.IO) { Profile.read(checkNotNull(backup.load())) } else null
                library.disconnect()
                withContext(Dispatchers.IO) { account.disconnect() }
                connected = false
                val local = read()
                save(local.copy(
                    sidebar = previous?.sidebar ?: local.sidebar.copy(removed = emptySet()),
                    checkpoint = null, syncedAt = 0, retryAfter = 0,
                    preferences = local.preferences.copy(
                        includeRegular = false, syncBookmarks = false, syncHistory = false, syncTabs = false,
                    ),
                ))
                if (previous != null) {
                    backup.clear()
                    hasBackup = false
                }
                problem = null
            } catch (e: Exception) {
                problem = failure(e)
            } finally {
                busy = false
                disconnecting = false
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
        cancelLogin()
        timer?.cancel()
        queued?.cancel()
        CoroutineScope(Dispatchers.IO).launch { account.close() }
    }
}
