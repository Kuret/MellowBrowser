package app.mellowbrowser.core

import kotlinx.serialization.Serializable

@Serializable
data class ArchivedTab(val entry: ClosedTab, val at: Long, val automatic: Boolean)

const val ARCHIVE_LIMIT = 500
val archiveIntervals = listOf(1, 7, 30, 90)

fun Profile.canArchive(id: String): Boolean {
    val tab = sidebar.items[id] ?: return false
    return archived.size < ARCHIVE_LIMIT && tab.regular && tab.folder == null &&
        tab.space != null && id !in temporaryTabs && sidebar.canRemove(id) && Address.web(tab.url) != null &&
        archived.none { it.entry.tab.id == id }
}

fun Profile.archiveTab(id: String, now: Long, automatic: Boolean = false): Profile {
    if (!canArchive(id)) return this
    if (automatic && !eligibleForArchive(id, now)) return this
    val tab = sidebar.items.getValue(id)
    val owner = requireNotNull(tab.space)
    val position = sidebar.items[owner]?.children?.indexOf(id) ?: return this
    val entry = ClosedTab(tab, sidebar.page(tab), owner, position)
    val next = sidebar.remove(id)
    // Keep explicit removals while a two-way upload could be in flight.
    // Automatic cleanup never deletes a Zen record.
    val state = if (checkpoint == null || automatic) next.copy(removed = next.removed - id) else next
    return copy(sidebar = state, idleTabs = idleTabs - id, archived = listOf(ArchivedTab(entry, now, automatic)) + archived)
}

fun Profile.restoreArchived(item: ArchivedTab, destination: String? = null, newIdentity: Boolean = false): Profile? {
    if (item !in archived) return null
    val entry = item.entry
    val restored = copy(closed = closed + entry).reopen(entry, destination, newIdentity) ?: return null
    return restored.copy(closed = closed, archived = archived - item)
}

val Preferences.archiveLocalTabs get() = rememberHistory && !includeRegular && !syncTabs && archiveDays in archiveIntervals

/** A timestamp is recorded only after Gecko confirms that a visited page has no unfinished form. */
fun Profile.withIdleTab(id: String, at: Long?): Profile {
    if (at == null || !preferences.archiveLocalTabs || !canArchive(id)) {
        return if (id in idleTabs) copy(idleTabs = idleTabs - id) else this
    }
    return copy(idleTabs = idleTabs + (id to at))
}

private fun Profile.eligibleForArchive(id: String, now: Long): Boolean {
    if (!preferences.archiveLocalTabs) return false
    val last = idleTabs[id] ?: return false
    if (last <= 0L || now <= last || now - last < preferences.archiveDays * 86_400_000L) return false
    if (id in checkpoint?.records.orEmpty() || id in sidebar.selected.values ||
        layouts.values.any { id in it.tabs }) return false
    return canArchive(id)
}

fun Profile.archiveIdle(now: Long, protected: Set<String>): Profile {
    if (idleTabs.isEmpty()) return this
    if (!preferences.archiveLocalTabs) return copy(idleTabs = emptyMap())
    var current = this
    for (id in idleTabs.keys) {
        if (id !in protected && current.eligibleForArchive(id, now)) current = current.archiveTab(id, now, true)
    }
    val valid = current.idleTabs.filterKeys { current.sidebar.items[it]?.regular == true }
    return if (current.idleTabs.size == valid.size) current else current.copy(idleTabs = valid)
}
