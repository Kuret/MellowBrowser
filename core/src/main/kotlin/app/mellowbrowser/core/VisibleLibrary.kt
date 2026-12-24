package app.mellowbrowser.core

/** Build Finder input without exposing a mutable copy of a partial sync tree to the editor. */
fun Profile.publicSearch(locked: Set<String>): Profile {
    if (locked.isEmpty()) return this
    val items = sidebar.items.filterValues { !it.essential && it.id !in locked && it.space !in locked }
    val safe = sidebar.copy(
        items = items, selected = sidebar.selected.filter { it.key in items && it.value in items },
        visitedPins = sidebar.visitedPins.filterKeys { it in items },
        collapsed = sidebar.collapsed.intersect(items.keys), removed = emptySet(),
    )
    return Profile(sidebar = safe, preferences = preferences)
}
