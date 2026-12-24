package app.mellowbrowser.android

import android.content.Context
import app.mellowbrowser.core.Address
import app.mellowbrowser.core.Profile
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession

/**
 * Gecko's navigation state never enters the Zen records, backups or Firefox library.
 * Keep a bounded, independently recoverable cache. A bad entry costs at most a URL load.
 */
internal class SessionJournal(context: Context, name: String = "navigation") {
    private val vault = Vault(context, name)
    private data class Entry(val url: String, val container: String?, val state: String)
    private val queue = Channel<Map<String, Entry>>(Channel.CONFLATED)
    private var entries: Map<String, Entry> = emptyMap()
    private var enabled = true
    private var loaded = false

    companion object {
        private const val MAX_ENTRY = 512 * 1024
        private const val MAX_TOTAL = 4 * 1024 * 1024
        private const val MAX_TABS = 64
    }

    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        for (next in queue) {
            runCatching {
                if (next.isEmpty()) vault.clear()
                else {
                    val json = JSONObject()
                    next.forEach { (id, value) ->
                        json.put(id, JSONObject().put("url", value.url).put("container", value.container)
                            .put("state", value.state))
                    }
                    vault.save(json.toString())
                }
            }
            delay(350)
        }
    }

    suspend fun load() {
        if (loaded) return
        val cached = withContext(Dispatchers.IO) {
            runCatching {
                val json = JSONObject(vault.load() ?: "{}")
                json.keys().asSequence().take(MAX_TABS).associateWith { key ->
                    val value = json.getJSONObject(key)
                    Entry(value.getString("url"), value.optString("container").ifBlank { null },
                        value.getString("state"))
                }
            }.getOrDefault(emptyMap())
        }
        if (!loaded) entries = cached
        loaded = true
    }

    fun retain(profile: Profile) {
        enabled = profile.preferences.rememberHistory
        val keep = if (!enabled) emptyMap() else entries.filterKeys { id ->
            profile.sidebar.items[id]?.isTab == true || profile.closed.any { it.tab.id == id } ||
                profile.archived.any { it.entry.tab.id == id }
        }
        if (keep.size != entries.size) update(keep)
    }

    private fun update(next: Map<String, Entry>) {
        entries = next
        queue.trySend(next)
    }

    fun clear() = update(emptyMap())

    fun forget(id: String) {
        if (id in entries) update(entries - id)
    }

    fun capture(tab: LiveTab, state: GeckoSession.SessionState) {
        if (!enabled || !tab.durable || tab.failed) return
        val raw = runCatching {
            if (state.size !in 1..250 || state.currentIndex !in state.indices ||
                Address.web(state[state.currentIndex].uri) != tab.page.url) return
            val encoded = state.toString()
            if (encoded.length > MAX_ENTRY) return
            val original = JSONObject(encoded)
            val history = original.getJSONObject("history")
            // Form fields, POST bodies and page-defined history state may contain secrets.
            if (!safeHistory(history.getJSONArray("entries"))) return
            JSONObject().put("history", history).put("scrolldata", original.optJSONObject("scrolldata")).toString()
        }.getOrNull() ?: return
        val value = Entry(tab.page.url, tab.container, raw)
        if (entries[tab.id] == value) return
        val next = ((entries - tab.id) + (tab.id to value)).toMutableMap()
        var size = next.values.sumOf { it.state.length }
        while (next.size > MAX_TABS || size > MAX_TOTAL) {
            size -= next.remove(next.keys.first())!!.state.length
        }
        update(next)
    }

    private fun safeHistory(items: JSONArray, depth: Int = 0): Boolean {
        if (depth > 20) return false
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            val url = item.getString("url")
            if (url != "about:blank" && Address.web(url) == null) return false
            if (item.keys().asSequence().any { it.startsWith("postdata", ignoreCase = true) }) return false
            for (key in listOf("formdata", "structuredCloneState", "structuredCloneVersion", "structuredCloneState_base64")) {
                item.remove(key)
            }
            val children = item.optJSONArray("children")
            if (children != null && !safeHistory(children, depth + 1)) item.remove("children")
        }
        return true
    }

    fun restore(tab: LiveTab): GeckoSession.SessionState? {
        if (!enabled || !tab.durable) return null
        val entry = entries[tab.id] ?: return null
        if (entry.url != tab.page.url || entry.container != tab.container) {
            forget(tab.id)
            return null
        }
        return runCatching {
            GeckoSession.SessionState.fromString(entry.state)?.takeIf {
                it.currentIndex in it.indices && Address.web(it[it.currentIndex].uri) == tab.page.url
            }
        }.getOrNull().also { if (it == null) forget(tab.id) }
    }

    suspend fun finish() {
        queue.close()
        writer.join()
    }
}
