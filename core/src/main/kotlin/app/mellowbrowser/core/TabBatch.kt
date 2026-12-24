package app.mellowbrowser.core

const val BATCH_LIMIT = 24

/** A bulk move can turn a local tab into a pin. It never implicitly removes a pin. */
data class TabTarget(
    val space: String,
    val folder: String? = null,
    val newFolder: String? = null,
    val pin: Boolean = false,
)

fun Sidebar.batchCandidates(): List<ZenRecord> {
    val split = items.values.filter { it.kind == "split" }.flatMap { it.data["tabs"].strings() }.toSet()
    return (pins(includeCollapsed = true).map { it.item } + normal).filter {
        it.isTab && it.space == current && !it.essential && it.id !in split &&
            items[it.folder]?.live != true && Address.web(it.url) != null
    }
}

data class TabBatch internal constructor(
    val selected: List<ZenRecord>,
    val pages: List<Page>,
    val target: TabTarget?,
    val space: ZenRecord?,
    val folder: ZenRecord?,
    val synced: Int,
    val mode: SyncMode,
    val history: Boolean,
    internal val checkpoint: Checkpoint?,
) {
    val ids get() = selected.mapTo(linkedSetOf()) { it.id }

    /** Repeat all checks against the current profile just before the single write. */
    fun applyTo(profile: Profile): Profile? {
        if (profile.reviewTabs(ids, target) != this) return null
        if (target == null) return selected.fold(profile) { state, tab -> state.closeTab(tab.id) }
        var state = profile.sidebar
        var parent = target.folder
        if (target.newFolder != null) {
            val created = state.switch(target.space).addFolder(target.newFolder)
            parent = (created.items.keys - state.items.keys).singleOrNull() ?: return null
            state = created
        }
        for (tab in selected) {
            val shelf = if (tab.pinned || target.pin || parent != null) Shelf.PINNED else Shelf.TAB
            val next = state.move(tab.id, shelf, target.space, parent)
            if (next === state) return null
            state = next
        }
        return profile.copy(sidebar = state)
    }
}

fun Profile.reviewTabs(ids: Set<String>, target: TabTarget?): TabBatch? {
    if (ids.size !in 1..BATCH_LIMIT) return null
    val selected = sidebar.batchCandidates().filter { it.id in ids }
    if (selected.size != ids.size) return null
    val space = target?.let { sidebar.items[it.space]?.takeIf { it.kind == "space" } ?: return null }
    val folder = target?.folder?.let { id ->
        sidebar.items[id]?.takeIf { it.kind == "folder" && !it.live && it.space == target.space } ?: return null
    }
    if (target?.newFolder != null && (folder != null || target.newFolder.isBlank() || target.newFolder.length > 150)) return null
    val publish = target != null && (target.pin || target.folder != null || target.newFolder != null)
    val shared = if (checkpoint == null) 0 else selected.count {
        it.pinned || preferences.includeRegular || it.id in checkpoint.records || publish
    }
    return TabBatch(selected, selected.map(sidebar::page), target, space, folder, shared,
        preferences.syncMode, preferences.rememberHistory, checkpoint)
}
