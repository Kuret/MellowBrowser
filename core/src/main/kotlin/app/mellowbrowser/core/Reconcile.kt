package app.mellowbrowser.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** A complete, authenticated server view, after joining every page. */
data class RemoteSidebar(
    val engine: String,
    val records: Records,
    val deleted: Set<String>,
    val modified: String,
)

@Serializable
data class Checkpoint(
    val engine: String,
    val account: String,
    val records: Records,
    val includeRegular: Boolean,
    val modified: String?,
    val heldDeletes: Map<String, Long> = emptyMap(),
)

class SyncBlocked(val reason: Reason) : Exception(reason.name) {
    enum class Reason { SETUP, VERSION, RESET, DELETIONS, DAMAGED, RACE, BACKOFF, AUTH, NETWORK }
}

data class Changes(val upserts: Records = emptyMap(), val deletions: Set<String> = emptySet()) {
    val size get() = upserts.size + deletions.size
}

data class Plan(
    val sidebar: Sidebar,
    val beforeUpload: Checkpoint,
    val changes: Changes,
) {
    /** Advance only after the server acknowledges every change. */
    fun confirmed(now: Long): Checkpoint = if (changes.size == 0) beforeUpload else beforeUpload.copy(
        records = beforeUpload.records + changes.upserts - changes.deletions,
        modified = null, // Fetch a fresh snapshot after writing, including other clients' changes.
        heldDeletes = beforeUpload.heldDeletes + changes.deletions.associateWith { now },
    )
}

object Reconcile {
    private const val HOLD_MS = 10 * 60 * 1000L
    private val writable = setOf("tab", "folder", "space", "layout")

    fun plan(
        local: Sidebar,
        previous: Checkpoint?,
        remote: RemoteSidebar,
        account: String,
        includeRegular: Boolean,
        now: Long = System.currentTimeMillis(),
    ): Plan {
        if (previous != null && (previous.engine != remote.engine || previous.account != account ||
                previous.includeRegular != includeRegular)) throw SyncBlocked(SyncBlocked.Reason.RESET)
        verifyLayout(remote.records)
        val holds = previous?.heldDeletes.orEmpty().filterValues { now - it in 0 until HOLD_MS }
        val server = remote.records - holds.keys
        val base = Checkpoint(remote.engine, account, server, includeRegular, remote.modified, holds)
        // The very first sync imports the existing sidebar. A placeholder Home
        // or a stale phone from a previous login must never seed the server.
        if (previous == null) {
            val imported = server.filterValues { includeRegular || !it.regular }
            val fresh = Sidebar(imported, "").normalized()
            return Plan(fresh.copy(collapsed = imported.values.filter { it.kind == "folder" }.map { it.id }.toSet()),
                base, Changes())
        }

        val old = previous.records
        val removedRemotely = old.keys - server.keys
        val deletedHere = local.removed.filterTo(linkedSetOf()) { id ->
            val original = old[id]
            original != null && id !in local.items && original == server[id] &&
                original.kind in writable && id != ZenRecord.LAYOUT &&
                (includeRegular || !original.regular) && !original.live
        }
        // A newly arrived member must not be stranded by an old folder/space removal.
        deletedHere.removeAll { id ->
            server[id]?.kind in listOf("space", "folder") && server.values.any {
                it.id !in deletedHere && (it.folder == id || it.space == id) &&
                    (local.items[it.id]?.let { localItem -> localItem.space == id || localItem.folder == id } ?: true)
            }
        }
        if (unsafeLoss(removedRemotely.size, old.size) || unsafeLoss(deletedHere.size, old.size)) {
            throw SyncBlocked(SyncBlocked.Reason.DELETIONS)
        }

        val merged = server.toMutableMap()
        val excluded = if (includeRegular) emptySet() else local.items.values
            .filter { it.regular && it.id !in server }.mapTo(hashSetOf()) { it.id }
        val blocked = remote.deleted + removedRemotely + holds.keys + deletedHere
        val granted = local.items.values.filter { item ->
            item.kind in writable && item.id !in blocked && (includeRegular || !item.regular) &&
                (!item.isTab || Address.web(item.url) != null)
        }
        val writes = linkedMapOf<String, ZenRecord>()
        for (candidate in granted) {
            val id = candidate.id
            val was = old[id]
            val incoming = server[id]
            if (candidate == was || candidate == incoming) continue
            if (was != null && (was.kind != candidate.kind || incoming?.kind != candidate.kind)) continue
            if (was == null && incoming != null) continue
            val sanitized = candidate.withoutReferences(excluded + blocked)
            val edit = if (was == null) sanitized else mergeFields(was, sanitized, incoming!!)
            if (edit == incoming) continue
            if (edit.kind == "layout" && edit.data["spaces"].strings().isEmpty()) {
                throw SyncBlocked(SyncBlocked.Reason.DELETIONS)
            }
            merged[id] = edit
            writes[id] = edit
        }
        merged.keys.removeAll(deletedHere)
        verifyLayout(merged)
        // Local-only normal tabs are excluded from both the records and the
        // ordered child references we send. They keep working on the phone.
        if (!includeRegular) {
            merged.entries.removeAll { it.value.regular }
            local.items.values.filter { it.regular }.forEach { tab ->
                val owner = merged[tab.space] ?: return@forEach
                merged[tab.id] = tab
                if (tab.id !in owner.children) {
                    merged[owner.id] = owner.patch("children" to (owner.children + tab.id).array())
                }
            }
        }
        val visited = local.visitedPins.filter { (id, _) -> merged[id]?.url == local.items[id]?.url }
        val updated = local.copy(items = merged, removed = deletedHere, visitedPins = visited).normalized()
        return Plan(updated, base, Changes(writes, deletedHere))
    }

    private fun verifyLayout(items: Records) {
        val layout = items["layout"] ?: throw SyncBlocked(SyncBlocked.Reason.SETUP)
        val spaces = layout.data["spaces"].strings()
        if (spaces.isEmpty() || spaces.none { items[it]?.kind == "space" }) {
            throw SyncBlocked(SyncBlocked.Reason.DAMAGED)
        }
    }

    private fun unsafeLoss(count: Int, total: Int) = count >= 5 && count * 5 > total

    private fun Sidebar.normalized(): Sidebar {
        val chosen = if (items[current]?.kind == "space") current else spaces.first().id
        return copy(
            current = chosen,
            selected = selected.filter { (key, value) ->
                val tab = items[value]
                items[key]?.kind == "space" && tab != null && tab.isTab && (tab.essential || tab.space == key)
            },
            collapsed = collapsed.intersect(items.keys),
            visitedPins = visitedPins.filterKeys { items[it]?.pinned == true },
        )
    }

    private fun ZenRecord.withoutReferences(ids: Set<String>): ZenRecord {
        if (ids.isEmpty()) return this
        return when (kind) {
            "layout" -> patch(
                "spaces" to (data["spaces"].strings() - ids).array(),
                "essentials" to JsonObject(groups.mapValues { (_, v) -> (v.strings() - ids).array() }),
            )
            "folder", "space" -> if (children.any(ids::contains)) patch("children" to (children - ids).array()) else this
            else -> this
        }
    }

    /**
     * Resolve only properties the phone edited. A concurrent desktop edit to
     * the same field wins. Lists preserve simultaneous additions at both ends.
     */
    private fun mergeFields(base: ZenRecord, local: ZenRecord, remote: ZenRecord): ZenRecord {
        if (base == remote) return local
        val fields = remote.data.toMutableMap()
        val location = setOf("workspaceUuid", "folderId", "parentFolderId", "essential", "pinned")
        val moved = location.any { remote.data[it] != base.data[it] }
        for ((key, value) in local.data) {
            val before = base.data[key]
            val after = remote.data[key]
            if (value == before || (moved && key in location)) continue
            when {
                after == before -> fields[key] = value
                key == "children" || key == "spaces" -> fields[key] = mergeIds(before, value, after)
                key == "essentials" -> {
                    val groups = remote.groups.toMutableMap()
                    for ((group, ids) in local.groups) {
                        if (ids != base.groups[group]) groups[group] = mergeIds(base.groups[group], ids, groups[group])
                    }
                    fields[key] = JsonObject(groups)
                }
            }
        }
        return remote.copy(data = JsonObject(fields))
    }

    private fun mergeIds(base: JsonElement?, phone: JsonElement, desktop: JsonElement?): JsonArray {
        val original = base.strings()
        val local = phone.strings()
        val remote = desktop.strings()
        if (original == remote) return local.array()
        val result = (remote - (original - local).toSet()).toMutableList()
        for ((index, id) in local.withIndex()) {
            if (id in original || id in result) continue
            val left = local.subList(0, index).lastOrNull(result::contains)
            result.add(if (left != null) result.indexOf(left) + 1 else 0, id)
        }
        return result.array()
    }
}
