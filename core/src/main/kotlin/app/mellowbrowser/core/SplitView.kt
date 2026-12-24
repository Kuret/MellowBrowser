package app.mellowbrowser.core

/** A local view over stable tab IDs. No desktop split record is edited here. */
data class SplitView(val tabs: List<String>, val focus: String) {
    init { require(focus in tabs && tabs.distinct().size == tabs.size) }

    fun visible(capacity: Int): List<String> {
        val n = capacity.coerceIn(1, tabs.size)
        val start = (tabs.indexOf(focus) - n + 1).coerceAtLeast(0)
        return tabs.subList(start, start + n)
    }

    fun beside(id: String, reference: String = focus, before: Boolean = false): SplitView {
        if (reference !in tabs || id in tabs) return this
        val index = tabs.indexOf(reference) + if (before) 0 else 1
        return SplitView(tabs.toMutableList().apply { add(index, id) }, id)
    }

    fun swap(source: String, target: String): SplitView {
        val a = tabs.indexOf(source)
        val b = tabs.indexOf(target)
        if (a < 0 || b < 0 || a == b) return this
        val next = tabs.toMutableList()
        next[a] = target
        next[b] = source
        return copy(tabs = next)
    }

    fun without(id: String): SplitView {
        if (tabs.size == 1 || id !in tabs) return this
        val rest = tabs - id
        return SplitView(rest, if (focus == id) rest[tabs.indexOf(id).coerceAtMost(rest.lastIndex)] else focus)
    }
}

fun Sidebar.canDisplay(id: String): Boolean {
    val tab = items[id] ?: return false
    return tab.isTab && (tab.essential || tab.space == current) && Address.web(page(tab).url) != null
}

fun Sidebar.splitView(local: List<String>? = null, useDesktop: Boolean = true): SplitView? {
    val selected = active?.id ?: return null
    val ids = local?.takeIf { selected in it } ?: if (useDesktop) {
        items.values.asSequence().filter { it.kind == "split" }
            .map { it.data["tabs"].strings() }.firstOrNull { selected in it }
    } else null
    val group = ids?.distinct()?.filter(::canDisplay).orEmpty()
    return SplitView(group.takeIf { selected in it } ?: listOf(selected), selected)
}
