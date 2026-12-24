package app.mellowbrowser.core

import kotlinx.serialization.json.*

/** Zen's theme picker treats custom stops as CSS colors in the order they were selected. */
data class ZenTheme(val stops: List<Int>, val opacity: Float) {
    init {
        require(stops.size <= 3 && stops.all { it in 0..0xFFFFFF } && opacity in 0f..1f)
    }

    fun applyTo(space: ZenRecord): ZenRecord {
        require(space.kind == "space")
        val original = space.data["theme"] as? JsonObject ?: JsonObject(emptyMap())
        val prior = original["gradientColors"] as? JsonArray
        val primary = prior?.indexOfFirst { (it as? JsonObject)?.flag("isPrimary") == true }
            ?.takeIf { it in stops.indices } ?: 0
        val theme = buildJsonObject {
            put("type", "gradient")
            put("texture", 0)
            put("textureType", "grain")
            original.forEach { (key, value) -> put(key, value) }
            put("opacity", opacity)
            putJsonArray("gradientColors") {
                stops.forEachIndexed { index, color ->
                    val old = prior?.getOrNull(index) as? JsonObject
                    val unchanged = old != null && SpaceColors.parse(old["c"]) == color
                    addJsonObject {
                        old?.forEach { (key, value) -> put(key, value) }
                        if (!unchanged) {
                            put("c", hex(color))
                            put("isCustom", true)
                        }
                        put("isPrimary", index == primary)
                    }
                }
            }
        }
        return space.patch("theme" to theme)
    }

    companion object {
        private val hex = Regex("#?[a-fA-F0-9]{6}")
        fun hex(color: Int) = "#" + color.toString(16).padStart(6, '0').uppercase()
        fun parse(value: String) = value.trim().takeIf(hex::matches)?.removePrefix("#")?.toInt(16)
        fun from(space: ZenRecord): ZenTheme? {
            if (space.kind != "space") return null
            val raw = space.data["theme"]
            if (raw == null || raw == JsonNull) return ZenTheme(emptyList(), .5f)
            if (raw !is JsonObject || raw.text("type")?.let { it != "gradient" } == true) return null
            val colors = (raw["gradientColors"] ?: raw["colors"]) as? JsonArray ?: return null
            if (colors.size > 3) return null
            val stops = colors.map {
                SpaceColors.parse(if (it is JsonObject) it["c"] else it) ?: return null
            }
            return ZenTheme(stops, SpaceColors.from(space).opacity)
        }
    }
}

fun Sidebar.applyTheme(id: String, before: ZenTheme, after: ZenTheme): Sidebar {
    val space = items[id] ?: return this
    if (before == after || ZenTheme.from(space) != before) return this
    return copy(items = items + (id to after.applyTo(space)))
}
