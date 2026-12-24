package app.mellowbrowser.core

import kotlinx.serialization.json.*

val ZenRecord.members get() = if (kind == "split") data["tabs"].strings() else emptyList()

fun Sidebar.zenSplit(id: String): ZenRecord? =
    items.values.singleOrNull { it.kind == "split" && id in it.members }

private fun Records.supportsSplit(split: ZenRecord, includeRegular: Boolean): Boolean {
    val ids = split.members
    if (ids.size !in 2..4 || ids.distinct().size != ids.size) return false
    val space = this[split.space]?.takeIf { it.kind == "space" } ?: return false
    val owner = split.folder?.let {
        this[it]?.takeIf { parent -> parent.kind == "folder" && !parent.live && parent.space == space.id }
            ?: return false
    } ?: space
    if (owner.children.count { it == split.id } != 1 || owner.children.any { it in ids }) return false
    val pinned = split.data["pinned"]?.let { (it as? JsonPrimitive)?.booleanOrNull } ?: return false
    if (!pinned && !includeRegular) return false
    return ids.all { id ->
        val tab = this[id] ?: return false
        tab.isTab && !tab.essential && tab.pinned == pinned && tab.space == space.id && tab.folder == split.folder &&
            Address.web(tab.url) != null && values.none { it.kind == "split" && it.id != split.id && id in it.members }
    }
}

/**
 * Change the synced group only on an explicit action. Zen places the split ID in children
 * instead of the member IDs. Its grid type and our local divider sizes are independent.
 */
fun Sidebar.shareSplit(ids: List<String>, includeRegular: Boolean): Sidebar {
    if (ids.size !in 2..4 || ids.distinct().size != ids.size || !ids.all(::canDisplay)) return this
    val first = items.getValue(ids.first())
    if (first.space != current || first.essential || (first.regular && !includeRegular)) return this
    val owner = items[first.folder ?: current] ?: return this
    val touches = items.values.filter { it.kind == "split" && it.members.any(ids::contains) }
    if (touches.size > 1) return this
    val original = touches.singleOrNull()
    if (original != null && !items.supportsSplit(original, includeRegular)) return this
    val split = original?.patch("tabs" to ids.array()) ?: newId().let { id ->
        ZenRecord(id, "split", buildJsonObject {
            put("splitId", id)
            put("gridType", "grid")
            put("pinned", first.pinned)
            put("tabs", ids.array())
            put("workspaceUuid", current)
            put("folderId", first.folder.json())
        })
    }
    if (split == original) return this
    val members = original?.members.orEmpty()
    val detached = members - ids.toSet()
    val next = mutableListOf<String>()
    for (child in owner.children) {
        when {
            child == original?.id -> { next += split.id; next += detached }
            child in ids -> if (original == null && child == first.id) next += split.id
            else -> next += child
        }
    }
    if (split.id !in next || (ids - members.toSet()).any { it !in owner.children }) return this
    val updated = items + (owner.id to owner.patch("children" to next.array())) + (split.id to split)
    return if (updated.supportsSplit(split, includeRegular)) copy(items = updated) else this
}

fun Sidebar.dissolveSplit(id: String, includeRegular: Boolean): Sidebar {
    val split = items[id] ?: return this
    if (split.space != current || !items.supportsSplit(split, includeRegular)) return this
    val parent = items.getValue(split.folder ?: current)
    val ids = parent.children.flatMap { if (it == id) split.members else listOf(it) }
    return copy(items = (items - id) + (parent.id to parent.patch("children" to ids.array())), removed = removed + id)
}

/**
 * A split edit affects the group and the ordering of its members. If both clients regroup
 * or one moves a member, retain the desktop placement as a unit. Independent URL/title edits
 * on unaffected tabs and changes to other folders can still sync.
 */
internal fun Sidebar.splitConflicts(old: Records, server: Records, includeRegular: Boolean): Set<String> {
    val splits = (old.values + items.values + server.values).filter { it.kind == "split" }
        .mapTo(mutableSetOf()) { it.id }
    if (splits.isEmpty()) return emptySet()
    val remoteMembers = server.values.filter { it.kind == "split" }
        .flatMap { split -> split.members.map { it to split.id } }.toMap()
    val beforeMembers = old.values.filter { it.kind == "split" }
        .flatMap { split -> split.members.map { it to split.id } }.toMap()
    fun ZenRecord?.place() = this?.let { listOf(kind, space, folder, essential, pinned, container) }
    val rejected = mutableSetOf<String>()
    for (id in splits) {
        val before = old[id]
        val local = items[id]
        val remote = server[id]
        val changedHere = before != local && (local != null || id in removed)
        val changedThere = before != remote
        if (!changedHere && !changedThere) continue
        val tabs = (before?.members.orEmpty() + local?.members.orEmpty() + remote?.members.orEmpty()).toSet()
        val conflicted = when {
            changedThere && local != remote -> true
            !changedHere -> false
            local != null && !items.supportsSplit(local, includeRegular) -> throw SyncBlocked(SyncBlocked.Reason.PARENT)
            before != null && !old.supportsSplit(before, includeRegular) -> throw SyncBlocked(SyncBlocked.Reason.PARENT)
            else -> {
                val group = local ?: before ?: continue
                val parent = group.folder ?: group.space
                (old[parent] != null && server[parent]?.kind != old[parent]?.kind) ||
                    server[parent]?.live == true ||
                    tabs.any { old[it].place() != server[it].place() || beforeMembers[it] != remoteMembers[it] }
            }
        }
        if (conflicted) {
            rejected.add(id)
            rejected.addAll(tabs)
        }
    }
    return rejected
}

internal fun Records.verifySplitWrites(writes: Records, includeRegular: Boolean) {
    for (split in writes.values.filter { it.kind == "split" }) {
        if (!supportsSplit(split, includeRegular)) throw SyncBlocked(SyncBlocked.Reason.PARENT)
    }
}
