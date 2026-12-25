package app.mellowbrowser.core

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** A deliberately separate allowlist. Adding fields to Preferences never expands an export. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class SettingsFile private constructor(
    val version: Int,
    val rightSide: Boolean,
    val reduceMotion: Boolean,
    val readerSize: Int,
    val toolbar: List<BarAction>,
    val railWidth: Int,
    val wideSidebar: WideSidebar,
    val appearance: MellowMod,
    val controls: Controls,
    val glance: GlanceOptions,
    val askForSpace: Boolean,
    val glanceFirst: Boolean,
    val desktop: Boolean,
    val separateEssentials: Boolean,
    val engine: SearchEngine?,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val hideBottomToolbar: Boolean = false,
) {
    init {
        require(version == 1 && readerSize in 15..32 && railWidth in BrowserLayout.widths && controls.valid())
        require(toolbar.distinct() == toolbar)
        require(toolbar.isEmpty() || BarAction.entries.filter { it.required }.all { it in toolbar })
    }

    fun encode(): String = format.encodeToString(this)

    fun applyTo(current: Preferences) = current.copy(
        rightSide = rightSide, reduceMotion = reduceMotion, readerSize = readerSize, toolbar = toolbar,
        railWidth = railWidth, wideSidebar = wideSidebar, hideBottomToolbar = hideBottomToolbar,
        mod = appearance, controls = controls, glance = glance,
        askForSpace = askForSpace, glanceFirst = glanceFirst, desktop = desktop, separateEssentials = separateEssentials,
        search = engine ?: current.search, engineKey = if (engine != null) engine.engine.shortcut else current.engineKey,
    )

    companion object {
        const val LIMIT = 8_192
        private val format = Json { encodeDefaults = true; prettyPrint = true }

        fun from(p: Preferences) = SettingsFile(
            1, p.rightSide, p.reduceMotion, p.readerSize, p.toolbar, p.railWidth, p.wideSidebar,
            p.mod, p.controls, p.glance, p.askForSpace, p.glanceFirst, p.desktop, p.separateEssentials,
            SearchEngine.entries.firstOrNull { it.engine == p.defaultEngine }, p.hideBottomToolbar,
        )

        fun parse(input: String): SettingsFile? {
            // The schema has no free text or nested arrays. Reject deeply nested and duplicate fields.
            if (input.length !in 2..LIMIT || input.count { it == '{' } > 6 || input.count { it == '[' } > 1) return null
            return runCatching {
                val json = format.parseToJsonElement(input)
                val decoded = format.decodeFromJsonElement<SettingsFile>(json)
                require(json == format.encodeToJsonElement(decoded))
                require(input.count { it == ':' } == decoded.encode().count { it == ':' })
                decoded
            }.getOrNull()
        }
    }
}
