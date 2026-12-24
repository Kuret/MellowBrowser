package app.mellowbrowser.core

/** A gesture takes one step in sidebar order, including tabs in collapsed folders. */
fun Sidebar.adjacentTab(forward: Boolean, separate: Boolean): String? {
    val tabs = (visibleEssentials(separate) + pins(includeCollapsed = true).map { it.item } + normal)
        .asSequence().filter { canDisplay(it.id) }.map { it.id }.distinct().toList()
    if (tabs.isEmpty()) return null
    val current = active?.id
    val index = tabs.indexOf(current)
    if (index < 0) return if (forward) tabs.first() else tabs.last()
    if (tabs.size == 1) return null
    return tabs[(index + if (forward) 1 else tabs.lastIndex) % tabs.size]
}
