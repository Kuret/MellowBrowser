package app.mellowbrowser.core

import kotlinx.serialization.json.*

enum class Placement { BEFORE, AFTER, INSIDE, PINNED, REGULAR }

data class Drop(val source: String, val target: String, val placement: Placement)

/**
 * Drops use stable record IDs. Re-evaluate the whole operation at release, never edit during hover.
 * This is a local preview. Apply drops through Profile.drop to protect shared Zen pins.
 */
fun Sidebar.drop(drop: Drop): Sidebar {
    val (id, target, placement) = drop
    val item = items[id] ?: return this
    val anchor = items[target] ?: return this
    if (item == anchor || item.live || isSplitMember(id) || isSplitMember(target)) return this
    val section = placement == Placement.PINNED || placement == Placement.REGULAR
    if (section && (anchor.kind != "space" || !item.isTab)) return this
    val inside = placement == Placement.INSIDE || section
    fun place(ids: List<String>): List<String>? {
        val result = (ids - id).toMutableList()
        val at = result.indexOf(target)
        if (at < 0 || inside) return null
        result.add(at + if (placement == Placement.AFTER) 1 else 0, id)
        return result
    }
    fun layoutChange(record: ZenRecord) = if (record == layout) this else copy(items = items + (layout.id to record))
    if (item.kind == "space") {
        if (anchor.kind != "space") return this
        val order = place(layout.data["spaces"].strings()) ?: return this
        return layoutChange(layout.patch("spaces" to order.array()))
    }
    if (!item.isTab && item.kind != "folder") return this
    if (anchor.essential) {
        if (!item.isTab || item.container != anchor.container) return this
        val key = item.container ?: "default"
        val next = if (item.essential) this else move(id, Shelf.ESSENTIAL)
        val order = place(next.layout.groups[key].strings()) ?: return this
        val layout = next.layout.patch("essentials" to JsonObject(next.layout.groups + (key to order.array())))
        if (item.essential) return layoutChange(layout)
        return copy(items = next.items + (layout.id to layout))
    }
    val parentId = if (inside) target else anchor.folder ?: anchor.space ?: return this
    val parent = items[parentId] ?: return this
    if (parent.kind !in listOf("space", "folder") || parent.live ||
        (!inside && !anchor.isTab && anchor.kind != "folder")) return this
    if (anchor.regular && (!item.isTab || parent.kind != "space")) return this
    val owner = if (parent.kind == "space") parent.id else parent.space ?: return this
    if (items[owner]?.kind != "space") return this
    val folder = parent.id.takeIf { parent.kind == "folder" }
    val old = items[item.folder ?: item.space]
    if (!item.essential && (old == null || old.live || id !in old.children)) return this
    val next = when {
        item.isTab -> {
            val regular = anchor.regular || placement == Placement.REGULAR ||
                (placement == Placement.INSIDE && folder == null && item.regular)
            val shelf = if (regular) Shelf.TAB else Shelf.PINNED
            if (item.folder == folder && item.space == owner && item.regular == (shelf == Shelf.TAB)) this
            else move(id, shelf, owner, folder)
        }
        old?.id == parentId -> this
        else -> {
            if (old == null) return this
            val descendants = descendantsOf(item) ?: return this
            if (parentId in descendants) return this
            val changed = items.toMutableMap()
            changed[old.id] = old.patch("children" to (old.children - id).array())
            if (owner != item.space) {
                for (member in descendants) {
                    changed[member] = changed.getValue(member).patch("workspaceUuid" to owner.json())
                }
            }
            changed[id] = changed.getValue(id).patch("parentFolderId" to folder.json())
            copy(items = changed)
        }
    }
    val order = if (!inside) place(parent.children) ?: return this else {
        val children = (parent.children - id).toMutableList()
        val firstRegular = children.indexOfFirst { items[it]?.regular == true }
        val append = firstRegular < 0 || (next.items[id]?.regular == true && placement != Placement.REGULAR)
        children.add(if (append) children.size else firstRegular, id)
        children
    }
    val updated = next.items + (parent.id to parent.patch("children" to order.array()))
    if (updated == items) return this
    val selection = selected.filter { (space, tab) ->
        val entry = updated[tab]
        entry != null && (entry.essential || entry.space == space)
    }
    val moved = copy(items = updated, selected = selection, visitedPins = next.visitedPins,
        collapsed = if (folder != null && inside) collapsed - folder else collapsed)
    val follow = active?.id?.takeIf { it == id || updated[it]?.space != items[it]?.space }
    return if (follow == null) moved else moved.select(follow)
}

/**
 * When only pins sync, unpinning must delete the shared ID and leave a new local tab.
 * Reuse the explicit unpin path, then place the replacement without stealing focus.
 */
fun Profile.drop(drop: Drop): Sidebar {
    val result = sidebar.drop(drop)
    val source = drop.source
    if (result === sidebar || !separateOnUnpin(source) || result.items[source]?.regular != true) return result
    val owner = result.items[source]?.space ?: return sidebar
    val opened = moveTab(source, Shelf.TAB, owner)
    if (source in opened.items) return sidebar
    val replacement = opened.active?.id ?: return sidebar
    val placed = opened.drop(drop.copy(source = replacement))
    return placed.copy(current = result.current, collapsed = result.collapsed,
        selected = result.selected.mapValues { (_, id) -> if (id == source) replacement else id })
}

/** Reject malformed/cyclic subtrees and leave live folders and split groups under desktop control. */
private fun Sidebar.descendantsOf(root: ZenRecord): Set<String>? {
    val byFolder = items.values.groupBy { it.folder }
    val pending = ArrayDeque(listOf(root))
    val members = mutableSetOf<String>()
    while (pending.isNotEmpty()) {
        val node = pending.removeFirst()
        if (!members.add(node.id) || node.live || node.space != root.space) return null
        if (node.kind == "folder") {
            val children = byFolder[node.id].orEmpty()
            if (node.children.toSet() != children.map { it.id }.toSet()) return null
            pending.addAll(children)
        } else if (!node.isTab || isSplitMember(node.id)) return null
    }
    return members
}

/** Undo just the edited fields. Navigation, titles and unrelated sync changes may arrive meanwhile. */
class UndoMove(before: Sidebar, after: Sidebar) {
    private val moved = before.items.filter { (id, item) -> item != after.items[id] }
    private val expected = after.items.filterKeys { it in moved }
    private val created = after.items.filterKeys { it !in before.items }
    private val visits = before.visitedPins.filterKeys { it in moved }
    private val originalSelection = before.selected
    private val selection = after.selected
    private val previous = before.current
    private val current = after.current
    private val folders = before.collapsed - after.collapsed

    fun apply(state: Sidebar): Sidebar? {
        val updated = state.items.toMutableMap()
        for ((id, item) in created) {
            if (item.kind != "folder" || updated[id] != item ||
                updated.values.any { it.folder == id && it.id !in moved }) return null
            updated.remove(id)
        }
        var visited = state.visitedPins
        for ((id, was) in moved) {
            val now = updated[id] ?: return null
            val then = expected[id] ?: return null
            if (now.kind != was.kind || now.container != was.container) return null
            val unpinned = was.pinned && then.regular
            val pageFields = if (unpinned) setOf("url", "title") else emptySet()
            val fields = (was.data.keys + then.data.keys).filter { was.data[it] != then.data[it] }
            if (fields.any { it !in pageFields && then.data[it] != now.data[it] }) return null
            val data = now.data.toMutableMap()
            for (field in fields + pageFields) {
                val value = was.data[field]
                if (value == null) data.remove(field) else data[field] = value
            }
            if (unpinned) {
                val visit = if (pageFields.any { then.data[it] != now.data[it] }) {
                    Page(now.url, now.data.text("title").orEmpty())
                } else visits[id]
                if (visit != null) visited = visited + (id to visit)
            } else if (was.regular && then.pinned) {
                visited[id]?.let { page ->
                    data["url"] = page.url.json()
                    data["title"] = page.title.json()
                }
                visited = visited - id
            }
            updated[id] = now.copy(data = JsonObject(data))
        }
        val selected = if (state.selected == selection) originalSelection else state.selected
        return state.copy(items = updated, visitedPins = visited, collapsed = state.collapsed + folders,
            current = if (state.current == current && previous in updated) previous else state.current,
            selected = selected.filter { (space, id) ->
                updated[id]?.let { it.essential || it.space == space } == true && space in updated
            })
    }
}
