package app.mellowbrowser.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class ClosedTab(
    val tab: ZenRecord,
    val page: Page,
    val owner: String,
    val index: Int,
    val temporary: Boolean = false,
) {
    fun hasDestination(sidebar: Sidebar): Boolean {
        if (sidebar.items[owner]?.kind != "space") return false
        val folder = tab.folder ?: return true
        val parent = sidebar.items[folder] ?: return false
        return parent.kind == "folder" && !parent.live && parent.space == owner
    }
}

private fun Sidebar.siblings(tab: ZenRecord): List<String> = if (tab.essential) {
    layout.groups[tab.container ?: "default"].strings()
} else items[tab.folder ?: tab.space]?.children.orEmpty()

fun Profile.closeTab(id: String): Profile {
    val tab = sidebar.items[id]?.takeIf { it.isTab && sidebar.canRemove(id) } ?: return this
    val next = sidebar.remove(id)
    val updated = if (checkpoint == null) next.copy(removed = emptySet()) else next
    val remaining = copy(sidebar = updated, temporaryTabs = temporaryTabs - id)
    if (!preferences.rememberHistory || Address.web(tab.url) == null) return remaining
    val entry = ClosedTab(tab, sidebar.page(tab), tab.space ?: sidebar.current,
        sidebar.siblings(tab).indexOf(id), temporary = id in temporaryTabs)
    return remaining.copy(closed = (listOf(entry) + closed.filterNot { it.tab.id == id }).take(24))
}

/** A missing space or folder needs an explicit destination. Never revive a sent tombstone. */
fun Profile.reopen(entry: ClosedTab, destination: String? = null, newIdentity: Boolean = false): Profile? {
    if (entry !in closed || (destination == null && !entry.hasDestination(sidebar))) return null
    val owner = destination ?: entry.owner
    if (sidebar.items[owner]?.kind != "space") return null
    val original = entry.tab
    if (Address.web(original.url) == null) return null
    val id = if (newIdentity || original.id in sidebar.items ||
        (checkpoint != null && (original.id !in sidebar.removed || original.id in checkpoint.unconfirmedDeletes))) newId() else original.id
    val tab = original.copy(id = id).patch(
        "tabId" to id.json(),
        "workspaceUuid" to (if (original.essential) null else owner).json(),
        "folderId" to original.folder.takeIf { destination == null }.json(),
    )
    val children = sidebar.siblings(tab).toMutableList()
    children.remove(id)
    val index = if (destination == null && entry.index >= 0) entry.index.coerceAtMost(children.size) else children.size
    children.add(index, id)
    val parent = if (tab.essential) {
        val groups = sidebar.layout.groups + ((tab.container ?: "default") to children.array())
        sidebar.layout.patch("essentials" to JsonObject(groups))
    } else {
        sidebar.items.getValue(tab.folder ?: owner).patch("children" to children.array())
    }
    val visits = if (tab.pinned && entry.page.url != tab.url) sidebar.visitedPins + (id to entry.page) else sidebar.visitedPins
    val next = sidebar.copy(items = sidebar.items + (id to tab) + (parent.id to parent),
        removed = sidebar.removed - id, visitedPins = visits, current = owner).select(id)
    return copy(sidebar = next, closed = closed - entry,
        temporaryTabs = if (entry.temporary) temporaryTabs + id else temporaryTabs)
}
