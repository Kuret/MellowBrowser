package app.mellowbrowser.core

import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

typealias Records = Map<String, ZenRecord>

internal fun newId() = UUID.randomUUID().toString()
internal fun String?.json() = this?.let(::JsonPrimitive) ?: JsonNull
internal fun Iterable<String>.array() = JsonArray(map(::JsonPrimitive))
internal fun JsonElement?.strings(): List<String> =
    (this as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
internal fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.flag(name: String) = (get(name) as? JsonPrimitive)?.booleanOrNull == true

/**
 * Keep Zen's v3 data intact. Editing one property of a workspace must not
 * re-encode or discard desktop-only fields, live folders or split metadata.
 */
@Serializable
data class ZenRecord(
    val id: String,
    val kind: String,
    val data: JsonObject,
    val extra: JsonObject = JsonObject(emptyMap()),
) {
    val isTab get() = kind == "tab"
    val essential get() = isTab && data.flag("essential")
    val pinned get() = isTab && (essential || data["pinned"] != JsonPrimitive(false))
    val regular get() = isTab && !pinned
    val space get() = data.text("workspaceUuid")
    val folder get() = data.text(if (kind == "folder") "parentFolderId" else "folderId")
    val container get() = data.text("containerGuid")
    val url get() = data.text("url").orEmpty()
    val icon get() = data.text("icon").orEmpty()
    val label: String get() = if (isTab) {
        data.text("staticLabel")?.takeIf(String::isNotBlank)
            ?: data.text("title")?.takeIf(String::isNotBlank)
            ?: Address.host(url).ifBlank { url }
    } else data.text("name").orEmpty()
    val children get() = data["children"].strings()
    val groups get() = data["essentials"] as? JsonObject ?: JsonObject(emptyMap())
    val live get() = data["live"]?.let { it != JsonNull } == true

    fun patch(vararg fields: Pair<String, JsonElement>) =
        copy(data = JsonObject(data + fields.toMap()))

    fun wire() = buildJsonObject {
        extra.forEach { (k, v) -> put(k, v) }
        put("id", id)
        put("kind", kind)
        put("data", data)
    }

    companion object {
        const val LAYOUT = "layout"
        fun decode(raw: JsonObject): ZenRecord {
            val id = requireNotNull(raw.text("id"))
            val kind = requireNotNull(raw.text("kind"))
            val data = requireNotNull(raw["data"] as? JsonObject)
            require(id.isNotBlank() && kind.isNotBlank() && !raw.flag("deleted"))
            val key = when (kind) {
                "space" -> "uuid"
                "folder" -> "folderId"
                "tab" -> "tabId"
                "container" -> "guid"
                "split" -> "splitId"
                else -> null
            }
            require(key == null || data.text(key) == id)
            require((id == LAYOUT) == (kind == LAYOUT))
            return ZenRecord(id, kind, data, JsonObject(raw - setOf("id", "kind", "data", "deleted")))
        }

        fun layout(ids: List<String>) = ZenRecord(LAYOUT, LAYOUT, buildJsonObject {
            put("spaces", ids.array())
            putJsonObject("essentials") {}
        })

        fun space(name: String, icon: String?, container: String? = null, id: String = "{${newId()}}") =
            ZenRecord(id, "space", buildJsonObject {
                put("uuid", id)
                put("name", name)
                put("icon", icon.json())
                put("containerGuid", container.json())
                put("theme", JsonNull)
                putJsonArray("children") {}
            })

        fun folder(name: String, space: String, parent: String?, id: String = newId()) =
            ZenRecord(id, "folder", buildJsonObject {
                put("folderId", id)
                put("name", name)
                put("icon", JsonNull)
                put("workspaceUuid", space)
                put("parentFolderId", parent.json())
                put("live", JsonNull)
                putJsonArray("children") {}
            })

        fun tab(url: String, space: String, container: String?, id: String = newId()) =
            ZenRecord(id, "tab", buildJsonObject {
                put("tabId", id)
                put("url", requireNotNull(Address.web(url)))
                put("title", "")
                put("icon", "")
                put("workspaceUuid", space)
                put("containerGuid", container.json())
                put("essential", false)
                put("pinned", false)
                put("folderId", JsonNull)
                put("staticLabel", JsonNull)
                put("hasStaticIcon", false)
                put("defaultContainer", container != null)
            })
    }
}
