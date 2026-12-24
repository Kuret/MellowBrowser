package app.mellowbrowser.core

enum class BarAction(val label: String) {
    BACK("Back"), FORWARD("Forward"), RELOAD("Reload"), ADDRESS("Address"), NEW("New Tab"),
    SIDEBAR("Show sidebar"), MENU("Menu"), FIND("Find in page"), BOOKMARK("Bookmark"),
    EXTENSIONS("Extensions"), CLOSED("Recently closed"), SHARE("Share");

    val required get() = this == ADDRESS || this == MENU
}

fun Preferences.toolbarItems(): List<BarAction> {
    if (toolbar.isEmpty()) return buildList {
        if (!rightSide) add(BarAction.SIDEBAR)
        add(BarAction.BACK)
        add(BarAction.ADDRESS)
        add(BarAction.NEW)
        if (rightSide) add(BarAction.SIDEBAR)
        add(BarAction.MENU)
    }
    return (toolbar + BarAction.entries.filter { it.required }).distinct()
}

fun Preferences.toolbarForWidth(dp: Int): List<BarAction> {
    var optional = ((dp - 112) / 48 - 1).coerceIn(0, 7)
    return toolbarItems().filter { it.required || optional-- > 0 }
}

fun Preferences.toggleAction(item: BarAction): Preferences {
    if (item.required) return this
    val current = toolbarItems()
    if (item in current) return copy(toolbar = current - item)
    val next = current.toMutableList()
    next.add(next.indexOf(BarAction.MENU), item)
    return copy(toolbar = next)
}

fun Preferences.shiftAction(item: BarAction, delta: Int): Preferences {
    val items = toolbarItems().toMutableList()
    val from = items.indexOf(item)
    val to = from + delta
    if (from < 0 || to !in items.indices || delta !in listOf(-1, 1)) return this
    items.add(to, items.removeAt(from))
    return copy(toolbar = items)
}
