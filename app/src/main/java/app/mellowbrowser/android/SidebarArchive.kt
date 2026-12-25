package app.mellowbrowser.android

import android.content.Context
import app.mellowbrowser.core.Profile
import app.mellowbrowser.core.Sidebar
import app.mellowbrowser.core.SyncMode

internal data class Snapshot(val slot: Int, val at: Long)

/** A dedicated pre-import copy plus the last five materially different sidebars. */
internal class SidebarArchive(context: Context, prefix: String = "") {
    private val slots = listOf(Vault(context, "${prefix}before-sync")) +
        (1..5).map { Vault(context, "${prefix}sidebar-$it") }

    // A selection can still be on screen when the user clears and refills the archive.
    private var clearedThrough = 0L

    @Synchronized
    fun list(): List<Snapshot> = slots.mapIndexedNotNull { slot, vault ->
        if (vault.exists()) Snapshot(slot, vault.modified) else null
    }.sortedByDescending { it.at }

    @Synchronized
    fun read(entry: Snapshot): Sidebar {
        val vault = slots[entry.slot]
        check(vault.modified == entry.at)
        // The pre-import copy written by 0.1.0 may contain other profile data.
        return Profile.read(checkNotNull(vault.load())).sidebar.copy(removed = emptySet())
    }

    fun recover(entry: Snapshot, connected: Boolean): Profile {
        val saved = read(entry)
        return Profile().restoreSidebar(saved.copy(selected = emptyMap(), visitedPins = emptyMap()), connected)
    }

    @Synchronized
    fun remember(sidebar: Sidebar, beforeImport: Boolean = false) {
        val existing = list()
        val clean = sidebar.copy(removed = emptySet())
        if (beforeImport) {
            existing.firstOrNull { it.slot == 0 }?.let {
                val previous = read(it)
                if (previous == clean) return
                remember(previous)
            }
        } else if (existing.firstOrNull { it.slot != 0 }?.let { runCatching { read(it) }.getOrNull() } == clean) return
        val slot = if (beforeImport) 0 else (1..5).minBy { slots[it].modified }
        try {
            val latest = maxOf(clearedThrough, slots.maxOf { it.modified })
            slots[slot].saveAfter(Profile(sidebar = clean).encode(), latest)
        } catch (_: Exception) {
            throw ProfileWriteFailure()
        }
    }

    @Synchronized
    fun clear() {
        clearedThrough = maxOf(clearedThrough, slots.maxOf { it.modified })
        slots.forEach { it.clear() }
    }
}

internal fun Profile.restoreSidebar(saved: Sidebar, connected: Boolean) = copy(
    sidebar = saved.copy(removed = emptySet()),
    checkpoint = null, syncedAt = 0,
    preferences = preferences.copy(syncMode = if (connected) SyncMode.PAUSED else SyncMode.DOWNLOAD),
)
