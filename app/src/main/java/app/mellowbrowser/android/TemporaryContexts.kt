package app.mellowbrowser.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import app.mellowbrowser.core.*
import java.util.UUID

/** An opaque Gecko storage partition. Never written to the profile, journal or Sync. */
internal data class TemporaryContext(val id: String, val privateFallback: Boolean = false)

/** Keep only random partition IDs on disk so startup can retire orphaned Gecko data. */
internal class TemporaryContexts(context: Context, private val clear: (String) -> Unit) {
    private val ledger = context.getSharedPreferences("temporary-contexts", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    init {
        val safe = Regex("temporary-[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")
        ledger.all.keys.filter(safe::matches).forEach { retire(TemporaryContext(it)) }
    }

    @android.annotation.SuppressLint("UseKtx") // Need commit's result before creating the GeckoSession.
    fun issue(): TemporaryContext {
        val id = "temporary-" + UUID.randomUUID()
        // The orphan marker must predate the first request. If disk is full, stay entirely in PB.
        val recorded = runCatching { ledger.edit().putBoolean(id, true).commit() }.getOrDefault(false)
        return TemporaryContext(id, privateFallback = !recorded)
    }

    fun retire(context: TemporaryContext) {
        clear(context.id)
        // Gecko dispatches the clear asynchronously. Retry after a crash during shutdown.
        main.postDelayed({ ledger.edit { remove(context.id) } }, 60_000L)
    }
}

/** References belong to sidebar tabs, not live GeckoSessions that memory pressure can unload. */
internal class TabContainers(
    private val issue: () -> TemporaryContext,
    private val retire: (TemporaryContext) -> Unit,
) {
    private val active = mutableMapOf<String, TemporaryContext>()
    private val persistent = mutableMapOf<String, String>()
    private var forced = emptySet<String>()
    private var rules = ContainerRules()

    fun configure(profile: Profile) {
        rules = profile.preferences.containers
        forced = profile.temporaryTabs
    }

    // A one-time persistent choice never follows a redirect to a different host.
    fun keepForVisit(id: String, url: String) {
        Address.domain(url)?.let { persistent[id] = it }
    }

    fun navigated(id: String, url: String) {
        if (id in persistent && persistent[id] != Address.domain(url)) persistent.remove(id)
    }

    fun wantsTemporary(id: String, url: String) = id in forced ||
        (rules.temporary(url) && persistent[id] != Address.domain(url))

    fun acquire(id: String, url: String, opener: String? = null): TemporaryContext? {
        if (opener != null && persistent[opener] != null && persistent[opener] == Address.domain(url)) {
            keepForVisit(id, url)
        }
        navigated(id, url)
        if (!wantsTemporary(id, url)) {
            release(id)
            return null
        }
        return active.getOrPut(id) { opener?.let(active::get) ?: issue() }
    }

    private fun release(id: String) {
        val last = active.remove(id) ?: return
        if (last !in active.values) retire(last)
    }

    fun retain(sidebar: Sidebar) {
        active.keys.filter { sidebar.items[it]?.isTab != true }.forEach(::release)
        persistent.keys.removeAll { sidebar.items[it]?.isTab != true }
    }

    fun close() {
        persistent.clear()
        active.values.distinct().forEach(retire)
        active.clear()
    }
}
