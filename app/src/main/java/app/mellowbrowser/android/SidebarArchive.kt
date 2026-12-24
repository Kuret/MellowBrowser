package app.mellowbrowser.android

import android.content.Context
import app.mellowbrowser.core.Profile
import app.mellowbrowser.core.Sidebar

internal data class Snapshot(val slot: Int, val at: Long)

/** A dedicated pre-import copy plus the last five materially different sidebars. */
internal class SidebarArchive(context: Context, prefix: String = "") {
    private val slots = listOf(Vault(context, "${prefix}before-sync")) +
        (1..5).map { Vault(context, "${prefix}sidebar-$it") }

    fun list(): List<Snapshot> = slots.mapIndexedNotNull { slot, vault ->
        if (vault.exists()) Snapshot(slot, vault.modified) else null
    }.sortedByDescending { it.at }

    fun read(entry: Snapshot): Sidebar {
        val vault = slots[entry.slot]
        check(vault.modified == entry.at)
        // The pre-import copy written by 0.1.0 may contain other profile data.
        return Profile.read(checkNotNull(vault.load())).sidebar.copy(removed = emptySet())
    }

    fun remember(sidebar: Sidebar, beforeImport: Boolean = false) {
        val existing = list().filter { it.slot != 0 }
        val clean = sidebar.copy(removed = emptySet())
        if (!beforeImport && existing.firstOrNull()?.let { runCatching { read(it) }.getOrNull() } == clean) return
        val slot = if (beforeImport) 0 else (1..5).minBy { slots[it].modified }
        slots[slot].save(Profile(sidebar = clean).encode())
    }

    fun clear() = slots.forEach { it.clear() }
}
