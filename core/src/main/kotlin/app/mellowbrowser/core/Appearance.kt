package app.mellowbrowser.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

enum class Tint(val label: String, val stops: List<Int> = emptyList()) {
    DESKTOP("Use Zen theme"), NEUTRAL("Neutral"),
    DUSK("Dusk", listOf(0x996EED, 0xEA7C96)),
    FOREST("Forest", listOf(0x81B97D, 0x009E9C)),
    EMBER("Ember", listOf(0xF99E58, 0xC25741)),
    TIDE("Tide", listOf(0x4CBCDC, 0x4D61F4)),
}

/** Read the colors, leaving the desktop algorithm, position, texture and any new fields untouched. */
data class SpaceColors(val rgb: List<Int> = emptyList(), val opacity: Float = .5f) {
    companion object {
        private val hex = Regex("#([0-9a-f]{6}|[0-9a-f]{3})", RegexOption.IGNORE_CASE)
        private val rgbFunction = Regex("""rgba?\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*(?:,\s*(?:0?\.\d+|1(?:\.0*)?))?\)""", RegexOption.IGNORE_CASE)

        internal fun parse(c: JsonElement?): Int? {
            val channels = when (c) {
                is JsonArray -> c.takeIf { it.size == 3 }?.strings()
                is JsonPrimitive -> {
                    val text = c.content.takeIf { it.length <= 64 }?.trim() ?: return null
                    hex.matchEntire(text)?.let {
                        val value = text.drop(1)
                        return (if (value.length == 3) value.map { "$it$it" }.joinToString("") else value).toInt(16)
                    }
                    rgbFunction.matchEntire(text)?.groupValues?.drop(1)
                }
                else -> null
            }
            if (channels?.size != 3) return null
            return channels.fold(0) { result, channel ->
                val byte = channel.toIntOrNull()?.takeIf { it in 0..255 } ?: return null
                (result shl 8) or byte
            }
        }

        fun from(space: ZenRecord, tint: Tint = Tint.DESKTOP): SpaceColors {
            if (tint != Tint.DESKTOP) return SpaceColors(tint.stops)
            val theme = space.data["theme"] as? JsonObject ?: return SpaceColors()
            val stops = (theme["gradientColors"] ?: theme["colors"]) as? JsonArray ?: return SpaceColors()
            val opacity = theme.text("opacity")?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: .5f
            val colors = stops.take(8).sortedByDescending { (it as? JsonObject)?.flag("isPrimary") == true }
                .mapNotNull { parse(if (it is JsonObject) it["c"] else it) }
            return SpaceColors(colors, opacity)
        }
    }
}

/** Only these local layout values can be shared. No code, URLs, external resources or profile fields. */
@Serializable
data class MellowMod(
    val version: Int = 1,
    val tileHeight: Int = 48,
    val tabSize: Int = 14,
    val controlsLeft: Boolean = false,
) {
    init {
        require(version == 1 && tileHeight in 48..72 && tabSize in 14..20)
    }

    fun share() = format.encodeToString(this)

    companion object {
        private val format = Json { encodeDefaults = true }
        val presets = listOf(
            "Classic" to MellowMod(),
            "Large Essentials" to MellowMod(tileHeight = 66),
            "Larger text" to MellowMod(tabSize = 17),
            "Left-handed Glance" to MellowMod(controlsLeft = true),
        )

        fun parse(input: String): MellowMod? {
            if (input.length !in 2..512 || input.count { it == '{' } != 1 || '[' in input) return null
            return runCatching {
                val data = format.parseToJsonElement(input).jsonObject
                require(data["version"] == JsonPrimitive(1))
                require(data.values.all { it is JsonPrimitive && !it.isString })
                format.decodeFromJsonElement<MellowMod>(data)
            }.getOrNull()
        }
    }
}
