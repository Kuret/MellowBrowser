package app.mellowbrowser.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

enum class Shelf { ESSENTIAL, PINNED, TAB }

data class Row(val item: ZenRecord, val depth: Int)

@Serializable
data class Page(val url: String, val title: String = "") {
    val label get() = title.ifBlank { Address.host(url) }
}

/**
 * Workspace selection, browsing away from a pin and folder expansion live here,
 * outside the records we can send to Zen. Empty spaces have no active tab.
 */
@Serializable
data class Sidebar(
    val items: Records,
    val current: String,
    val selected: Map<String, String> = emptyMap(),
    val collapsed: Set<String> = emptySet(),
    val visitedPins: Map<String, Page> = emptyMap(),
    val removed: Set<String> = emptySet(),
) {
    companion object {
        fun fresh(): Sidebar {
            val home = ZenRecord.space("Home", "🏠")
            return Sidebar(mapOf(home.id to home, "layout" to ZenRecord.layout(listOf(home.id))), home.id)
        }
    }

    val layout get() = items.getValue(ZenRecord.LAYOUT)
    val space get() = items.getValue(current)
    val spaces: List<ZenRecord> get() = ordered(layout.data["spaces"].strings(), items.values.filter { it.kind == "space" })
    val active: ZenRecord? get() = selected[current]?.let(items::get)?.takeIf {
        it.isTab && (it.essential || it.space == current) && Address.web(it.url) != null
    }
    val essentials: List<ZenRecord> get() {
        val groups = layout.groups
        val ids = groups["default"].strings() + (groups - "default").values.flatMap { it.strings() }
        return ordered(ids, items.values.filter { it.essential })
    }

    /** Keep an explicitly opened search result reachable even if its container has no space. */
    fun visibleEssentials(separate: Boolean): List<ZenRecord> {
        if (!separate) return essentials
        val shown = active?.id
        val container = space.container
        return essentials.filter { it.container == container || it.id == shown }
    }
    val normal: List<ZenRecord> get() = ordered(space.children, items.values.filter {
        it.space == current && it.regular && it.folder == null
    })

    fun page(tab: ZenRecord): Page = visitedPins[tab.id] ?: Page(tab.url, tab.label)

    private fun ordered(order: List<String>, entries: Collection<ZenRecord>): List<ZenRecord> {
        val remaining = entries.associateByTo(linkedMapOf()) { it.id }
        return buildList {
            for (id in order) {
                val split = items[id]?.takeIf { it.kind == "split" }
                if (split != null) {
                    for (member in split.data["tabs"].strings()) remaining.remove(member)?.let(::add)
                } else remaining.remove(id)?.let(::add)
            }
            addAll(remaining.values)
        }
    }

    fun pins(includeCollapsed: Boolean = false): List<Row> {
        val eligible = items.values.filter {
            it.space == current && (it.kind == "folder" || (it.isTab && !it.essential && (it.pinned || it.folder != null)))
        }
        val byParent = eligible.groupBy { it.folder?.takeIf { id -> items[id]?.kind == "folder" } }
        val result = mutableListOf<Row>()
        val seen = mutableSetOf<String>()
        val stack = ArrayDeque<Row>()
        fun enqueue(parent: ZenRecord, depth: Int) {
            val children = byParent[if (parent.kind == "space") null else parent.id].orEmpty()
            for (child in ordered(parent.children, children).asReversed()) stack.addLast(Row(child, depth))
        }
        enqueue(space, 0)
        while (stack.isNotEmpty()) {
            val row = stack.removeLast()
            if (!seen.add(row.item.id)) continue
            result.add(row)
            if (row.item.kind == "folder" && (includeCollapsed || row.item.id !in collapsed)) {
                enqueue(row.item, row.depth + 1)
            }
        }
        return result
    }

    fun switch(id: String) = if (items[id]?.kind == "space") copy(current = id) else this

    fun select(id: String): Sidebar {
        val item = items[id]?.takeIf { it.isTab && Address.web(it.url) != null } ?: return this
        val owner = if (item.essential) current else item.space ?: return this
        if (items[owner]?.kind != "space") return this
        val ancestors = mutableSetOf<String>()
        var parent = item.folder
        while (parent != null && ancestors.add(parent)) parent = items[parent]?.folder
        return copy(current = owner, selected = selected + (owner to id), collapsed = collapsed - ancestors)
    }

    fun open(url: String, owner: String = current, container: String? = items[owner]?.container): Sidebar {
        if (items[owner]?.kind != "space" || Address.web(url) == null) return this
        val tab = ZenRecord.tab(url, owner, container)
        return insert(tab, owner).select(tab.id)
    }

    fun createSpace(name: String, icon: String?, container: String? = null): Sidebar {
        if (name.isBlank()) return this
        val entry = ZenRecord.space(name.trim(), icon?.ifBlank { null }, container)
        val newLayout = layout.patch("spaces" to (layout.data["spaces"].strings() + entry.id).array())
        return copy(items = items + (entry.id to entry) + (layout.id to newLayout), current = entry.id)
    }

    fun editSpace(id: String, name: String, icon: String?, container: String?): Sidebar {
        val original = items[id]?.takeIf { it.kind == "space" && name.isNotBlank() } ?: return this
        return put(original.patch(
            "name" to name.trim().json(), "icon" to icon?.ifBlank { null }.json(),
            "containerGuid" to container.json(),
        ))
    }

    fun addFolder(name: String, parent: String? = null): Sidebar {
        if (name.isBlank() || (parent != null && !validFolder(parent, current))) return this
        val entry = ZenRecord.folder(name.trim(), current, parent)
        return insert(entry, parent ?: current).copy(collapsed = collapsed - listOfNotNull(parent).toSet())
    }

    fun rename(id: String, name: String): Sidebar {
        val item = items[id] ?: return this
        return when {
            item.kind == "folder" && name.isNotBlank() -> put(item.patch("name" to name.trim().json()))
            item.isTab -> put(item.patch("staticLabel" to name.trim().ifBlank { null }.json()))
            else -> this
        }
    }

    fun collapse(id: String) = copy(collapsed = if (id in collapsed) collapsed - id else collapsed + id)

    fun navigate(id: String, url: String, title: String): Sidebar {
        val item = items[id]?.takeIf { it.isTab } ?: return this
        val safe = Address.web(url) ?: return this
        val label = title.take(1024)
        return when {
            item.pinned -> copy(visitedPins = visitedPins + (id to Page(safe, label)))
            else -> put(item.patch("url" to safe.json(), "title" to label.json()))
        }
    }

    fun resetPin(id: String) = copy(visitedPins = visitedPins - id)

    fun isSplitMember(id: String) = items.values.any { it.kind == "split" && id in it.data["tabs"].strings() }

    /** Moving a tab between spaces never silently switches its cookie jar. */
    fun move(id: String, shelf: Shelf, owner: String = current, folder: String? = null): Sidebar {
        val original = items[id]?.takeIf { it.isTab } ?: return this
        if (items[owner]?.kind != "space" || isSplitMember(id)) return this
        if (folder != null && (!validFolder(folder, owner) || shelf != Shelf.PINNED)) return this
        val essential = shelf == Shelf.ESSENTIAL
        val target = if (essential) null else owner
        val page = page(original)
        var tab = original.patch(
            "essential" to JsonPrimitive(essential),
            "pinned" to JsonPrimitive(shelf != Shelf.TAB),
            "workspaceUuid" to target.json(),
            "folderId" to folder.json(),
        )
        if (shelf == Shelf.TAB) tab = tab.patch("url" to page.url.json(), "title" to page.title.json())
        val detached = detach(original)
        val moved = if (essential) {
            val key = tab.container ?: "default"
            val groups = detached.layout.groups
            val order = (groups[key].strings() + tab.id).distinct()
            detached.put(tab).put(detached.layout.patch(
                "essentials" to JsonObject(groups + (key to order.array())),
            ))
        } else detached.insert(tab, folder ?: owner)
        return moved.copy(
            visitedPins = if (tab.pinned) visitedPins else visitedPins - id,
            selected = selected.filterValues { it != id },
            collapsed = if (folder != null) collapsed - folder else collapsed,
        ).select(tab.id)
    }

    fun reorder(id: String, delta: Int): Sidebar {
        val item = items[id] ?: return this
        if (isSplitMember(id)) return this
        val owner = when {
            item.kind == "space" || item.essential -> layout
            else -> items[item.folder ?: item.space] ?: return this
        }
        val key = item.container ?: "default"
        val ids = when {
            item.kind == "space" -> layout.data["spaces"].strings()
            item.essential -> layout.groups[key].strings()
            else -> owner.children
        }.toMutableList()
        val index = ids.indexOf(id)
        if (index < 0 || delta !in listOf(-1, 1)) return this
        var next = index + delta
        while (next in ids.indices && items[ids[next]]?.regular != item.regular) next += delta
        if (next !in ids.indices) return this
        ids.add(next, ids.removeAt(index))
        return when {
            item.kind == "space" -> put(layout.patch("spaces" to ids.array()))
            item.essential -> put(layout.patch("essentials" to JsonObject(layout.groups + (key to ids.array()))))
            else -> put(owner.patch("children" to ids.array()))
        }
    }

    fun canRemove(id: String): Boolean {
        val item = items[id] ?: return false
        return when (item.kind) {
            "space" -> spaces.size > 1 && item.children.isEmpty() && items.values.none { it.space == id }
            "folder" -> !item.live && item.children.isEmpty() && items.values.none { it.folder == id }
            "tab" -> !isSplitMember(id)
            else -> false
        }
    }

    /** Only explicit actions enter the deletion ledger. Never infer deletion from a missing row. */
    fun remove(id: String): Sidebar {
        if (!canRemove(id)) return this
        val item = items.getValue(id)
        val detached = detach(item)
        val next = detached.copy(
            items = detached.items - id,
            current = if (id == current) spaces.first { it.id != id }.id else current,
            selected = (selected - id).filterValues { it != id },
            visitedPins = visitedPins - id,
            collapsed = collapsed - id,
            removed = removed + id,
        )
        if (active?.id != id) return next
        val recent = next.normal.lastOrNull() ?: next.pins().lastOrNull { it.item.isTab }?.item
        return recent?.let { next.select(it.id) } ?: next
    }

    private fun validFolder(id: String, space: String) =
        items[id]?.let { it.kind == "folder" && it.space == space && !it.live } == true

    private fun put(record: ZenRecord) = copy(items = items + (record.id to record))

    private fun insert(item: ZenRecord, parent: String): Sidebar {
        val owner = items.getValue(parent)
        val ids = owner.children.toMutableList()
        val index = if (owner.kind == "space" && !item.regular) {
            ids.indexOfFirst { items[it]?.regular == true }.takeIf { it >= 0 }
        } else null
        ids.add(index ?: ids.size, item.id)
        return put(item).put(owner.patch("children" to ids.distinct().array()))
    }

    private fun detach(item: ZenRecord): Sidebar {
        if (item.kind == "space") return put(layout.patch("spaces" to (layout.data["spaces"].strings() - item.id).array()))
        if (item.essential) {
            val groups = layout.groups.mapValues { (_, ids) -> (ids.strings() - item.id).array() }
            return put(layout.patch("essentials" to JsonObject(groups)))
        }
        val parent = items[item.folder ?: item.space] ?: return this
        return put(parent.patch("children" to (parent.children - item.id).array()))
    }
}
