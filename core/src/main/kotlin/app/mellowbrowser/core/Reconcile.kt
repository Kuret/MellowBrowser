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
    val unconfirmedDeletes: Set<String> = emptySet(),
)

enum class SyncMode { DOWNLOAD, TWO_WAY, PAUSED }

class SyncBlocked(
    val reason: Reason,
    val incoming: List<ZenRecord> = emptyList(),
    val outgoing: List<ZenRecord> = emptyList(),
) : Exception(reason.name) {
    enum class Reason { SETUP, VERSION, RESET, DELETIONS, PARENT, DAMAGED, RACE, BACKOFF, AUTH, NETWORK, STORAGE }
}

data class Changes(val upserts: Records = emptyMap(), val deletions: Set<String> = emptySet()) {
    val size get() = upserts.size + deletions.size
}

data class Plan(
    val sidebar: Sidebar,
    val beforeUpload: Checkpoint,
    val changes: Changes,
) {
    fun outgoing(mode: SyncMode, preview: Boolean = false): Changes =
        if (mode == SyncMode.TWO_WAY && !preview) changes else Changes()

    fun pending() = PendingSidebar(
        added = (changes.upserts - beforeUpload.records.keys).values.toList(),
        edited = changes.upserts.filterKeys { it in beforeUpload.records }.values.toList(),
        removed = changes.deletions.mapNotNull(beforeUpload.records::get),
    )

    /** Never acknowledge edits held back in download-only mode. */
    fun applyTo(profile: Profile, uploaded: Boolean, now: Long): Profile = profile.copy(
        sidebar = if (uploaded) sidebar.copy(removed = sidebar.removed - changes.deletions) else sidebar,
        checkpoint = if (uploaded) confirmed(now) else beforeUpload,
        syncedAt = now,
        retryAfter = 0,
    )

    // An interrupted POST may already have reached the server. Always fetch a complete
    // snapshot on retry, and don't reuse the identity of a possibly deleted tab.
    private fun staged() = beforeUpload.copy(modified = null, unconfirmedDeletes = changes.deletions)

    fun stageUpload(profile: Profile): Profile {
        require(changes.size > 0 && profile.preferences.syncMode == SyncMode.TWO_WAY)
        return profile.copy(sidebar = sidebar, checkpoint = staged(), retryAfter = 0)
    }

    /** Keep any new edits made while the server was processing the previous ones. */
    fun acknowledge(live: Profile, now: Long): Profile {
        if (live.checkpoint != staged()) throw SyncBlocked(SyncBlocked.Reason.RACE)
        return live.copy(
            sidebar = live.sidebar.copy(removed = live.sidebar.removed - changes.deletions),
            checkpoint = confirmed(now), syncedAt = now,
        )
    }

    /** Advance only after the server acknowledges every change. */
    fun confirmed(now: Long): Checkpoint = if (changes.size == 0) beforeUpload else beforeUpload.copy(
        records = beforeUpload.records + changes.upserts - changes.deletions,
        modified = null, // Fetch a fresh snapshot after writing, including other clients' changes.
        heldDeletes = beforeUpload.heldDeletes + changes.deletions.associateWith { now },
    )
}

data class PendingSidebar(
    val added: List<ZenRecord>,
    val edited: List<ZenRecord>,
    val removed: List<ZenRecord>,
)

object Reconcile {
    private const val HOLD_MS = 10 * 60 * 1000L
    private val writable = setOf("tab", "folder", "space", "layout", "split")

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
        val conflicts = local.splitConflicts(old, server, includeRegular)
        val deletedHere = local.removed.filterTo(linkedSetOf()) { id ->
            val original = old[id]
            id !in conflicts && original != null && id !in local.items && original == server[id] &&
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
            throw SyncBlocked(SyncBlocked.Reason.DELETIONS,
                incoming = removedRemotely.mapNotNull(old::get),
                outgoing = deletedHere.mapNotNull(old::get))
        }

        val merged = server.toMutableMap()
        val excluded = if (includeRegular) emptySet() else local.items.values
            .filter { it.regular && it.id !in server }.mapTo(hashSetOf()) { it.id }
        val blocked = remote.deleted + removedRemotely + holds.keys + deletedHere
        val granted = local.items.values.filter { item ->
            item.kind in writable && item.id !in blocked && item.id !in conflicts && (includeRegular || !item.regular) &&
                (!item.isTab || Address.web(item.url) != null)
        }
        // A remote edit can veto a requested removal or move. Keep the
        // corresponding parent lists in step with the winning record, too.
        val protected = (local.removed - deletedHere).filterTo(conflicts.toMutableSet()) { it in server }
        for (item in granted) {
            val was = old[item.id] ?: continue
            val incoming = server[item.id] ?: continue
            if (incoming.location() != was.location() && incoming.location() != item.location()) {
                protected.add(item.id)
            }
        }
        val omit = excluded + blocked
        val writes = linkedMapOf<String, ZenRecord>()
        for (candidate in granted) {
            val id = candidate.id
            val was = old[id]
            val incoming = server[id]
            if (candidate == was || candidate == incoming) continue
            if (was != null && (was.kind != candidate.kind || incoming?.kind != candidate.kind)) continue
            if (was == null && incoming != null) continue
            val sanitized = candidate.withoutReferences(omit)
            val edits = if (was == null) sanitized else mergeFields(was, sanitized, incoming!!)
            val edit = if (protected.isEmpty()) edits else edits.keepOrderFor(protected, incoming)
            if (edit == incoming) continue
            if (edit.kind == "layout" && edit.data["spaces"].strings().isEmpty()) {
                throw SyncBlocked(SyncBlocked.Reason.DELETIONS)
            }
            merged[id] = edit
            writes[id] = edit
        }
        merged.keys.removeAll(deletedHere)
        verifyLayout(merged)
        merged.verifySplitWrites(writes, includeRegular)
        // Do not upload a child into a folder or space that was deleted on
        // another device between the edit and this sync.
        for (item in writes.values) {
            if (item.kind != "folder" && !item.isTab || item.essential) continue
            if (merged[item.space]?.kind != "space") throw SyncBlocked(SyncBlocked.Reason.PARENT)
            val folder = item.folder ?: continue
            if (merged[folder]?.kind != "folder" || merged[folder]?.space != item.space) {
                throw SyncBlocked(SyncBlocked.Reason.PARENT)
            }
        }
        // Local-only normal tabs are excluded from both the records and the
        // ordered child references we send. They keep working on the phone.
        if (!includeRegular) {
            merged.entries.removeAll { it.value.regular }
            val fallback = merged.getValue("layout").data["spaces"].strings().first { merged[it]?.kind == "space" }
            val localChildren = mutableMapOf<String, MutableList<String>>()
            for (tab in local.items.values) {
                if (!tab.regular || tab.id in merged) continue
                val owner = tab.space?.takeIf { merged[it]?.kind == "space" } ?: fallback
                merged[tab.id] = if (owner == tab.space) tab else tab.patch(
                    "workspaceUuid" to owner.json(), "folderId" to JsonNull,
                )
                localChildren.getOrPut(owner, ::mutableListOf).add(tab.id)
            }
            for ((id, tabs) in localChildren) {
                val space = merged.getValue(id)
                val visible = local.items[id]?.children.orEmpty().filter(tabs.toHashSet()::contains)
                val ordered = (space.children + visible + tabs).distinct()
                if (ordered != space.children) merged[id] = space.patch("children" to ordered.array())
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

    private fun unsafeLoss(count: Int, total: Int) = count > 25 || (count >= 5 && count * 5 > total)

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

    private fun ZenRecord.location() = listOf(kind, space, folder, essential, pinned, container)

    private fun ZenRecord.keepOrderFor(ids: Set<String>, incoming: ZenRecord?): ZenRecord {
        fun protect(current: List<String>, prior: List<String>): JsonArray {
            val result = (current - ids).toMutableList()
            var index = 0
            for (id in prior) {
                if (id in ids) result.add(index++, id)
                else {
                    val anchor = result.indexOf(id)
                    if (anchor >= 0) index = anchor + 1
                }
            }
            return result.array()
        }
        return when (kind) {
            "space", "folder" -> patch("children" to protect(children, incoming?.children.orEmpty()))
            "layout" -> {
                val original = incoming?.groups.orEmpty()
                val keys = groups.keys + original.keys
                patch(
                    "spaces" to protect(data["spaces"].strings(), incoming?.data?.get("spaces").strings()),
                    "essentials" to JsonObject(keys.associateWith { key ->
                        protect(groups[key].strings(), original[key].strings())
                    }.filter { (key, value) -> value.isNotEmpty() || key in original }),
                )
            }
            else -> this
        }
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
        val location = setOf("workspaceUuid", "folderId", "parentFolderId", "essential", "pinned", "containerGuid")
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
