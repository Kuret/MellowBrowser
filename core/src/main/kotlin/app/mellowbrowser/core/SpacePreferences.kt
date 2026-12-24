package app.mellowbrowser.core

import kotlinx.serialization.Serializable

/** A null entry inherits the current global value, including any later change. */
@Serializable
data class SpacePreferences(
    val engine: String? = null,
    val suggestions: Boolean? = null,
    val protect: Boolean? = null,
    val rejectCookies: Boolean? = null,
    val desktop: Boolean? = null,
    val glance: Boolean? = null,
)

fun Preferences.forSpace(id: String): Preferences {
    val overrides = spaces[id] ?: return this
    val selected = overrides.engine?.takeIf { key -> engines.any { it.shortcut == key } }
    return copy(
        engineKey = selected ?: engineKey,
        suggestKey = when (overrides.suggestions) {
            false -> null
            true -> FOLLOW_ENGINE
            null -> suggestKey
        },
        protect = overrides.protect ?: protect,
        rejectCookies = overrides.rejectCookies ?: rejectCookies,
        desktop = overrides.desktop ?: desktop,
        glance = glance.copy(crossSite = overrides.glance ?: glance.crossSite),
    )
}

fun Preferences.withSpace(id: String, rules: SpacePreferences?) =
    copy(spaces = if (rules == null || rules == SpacePreferences()) spaces - id else spaces + (id to rules))

fun Preferences.renameSpaceEngine(old: String?, new: String?): Map<String, SpacePreferences> {
    if (old == null || old == new) return spaces
    return spaces.mapValues { (_, options) -> if (options.engine == old) options.copy(engine = new) else options }
        .filterValues { it != SpacePreferences() }
}

fun Profile.tabPreferences(id: String): Preferences {
    val tab = sidebar.items[id] ?: return preferences
    val space = if (tab.essential) sidebar.current else tab.space ?: return preferences
    return preferences.forSpace(space)
}
