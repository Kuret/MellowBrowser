package app.mellowbrowser.core

import kotlinx.serialization.Serializable

@Serializable
data class Track(val key: DividerKey, val ratio: Float)

/** Stored in the encrypted profile only. A resized desktop split need not override membership. */
@Serializable
data class SpaceLayout(
    val tabs: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val tracks: List<Track> = emptyList(),
) {
    val positions get() = tracks.associate { it.key to it.ratio }

    fun resize(key: DividerKey, ratio: Float): SpaceLayout {
        if (!ratio.isFinite() || ratio !in 0f..1f) return this
        return copy(tracks = (tracks.filterNot { it.key == key } + Track(key, ratio)).takeLast(48))
    }

    fun retain(sidebar: Sidebar): SpaceLayout {
        val members = tabs.distinct().filter(sidebar::canDisplay)
        return copy(
            tabs = members.takeIf { it.size > 1 }.orEmpty(),
            hidden = hidden.filterTo(mutableSetOf()) { sidebar.canDisplay(it) && sidebar.isSplitMember(it) },
            tracks = tracks.filter { it.ratio in 0f..1f }.takeLast(48),
        )
    }

    fun view(sidebar: Sidebar) = sidebar.splitView(tabs, sidebar.active?.id !in hidden)
}

val Profile.layout get() = layouts[sidebar.current] ?: SpaceLayout()

fun Profile.saveLayout(layout: SpaceLayout): Profile {
    val next = layout.retain(sidebar)
    return copy(layouts = if (next == SpaceLayout()) layouts - sidebar.current else layouts + (sidebar.current to next))
}

fun Profile.retainLayouts(): Profile {
    if (layouts.isEmpty()) return this
    val updated = buildMap {
        for ((key, layout) in layouts) {
            if (sidebar.items[key]?.kind != "space") continue
            val kept = layout.retain(sidebar.switch(key))
            if (kept != SpaceLayout()) put(key, kept)
        }
    }
    return if (updated == layouts) this else copy(layouts = updated)
}
