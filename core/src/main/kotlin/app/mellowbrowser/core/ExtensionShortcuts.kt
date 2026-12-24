package app.mellowbrowser.core

/** Null follows the installed list. An explicit empty list really hides every button. */
fun Preferences.shortcutOrder(available: List<String>) =
    extensionShortcuts?.distinct()?.filter { it in available } ?: available.distinct()

fun Preferences.shortcut(available: List<String>, id: String, show: Boolean): Preferences {
    if (id !in available) return this
    val current = extensionShortcuts ?: available
    val next = if (show) current + id else current - id
    return copy(extensionShortcuts = next.distinct())
}

fun Preferences.moveShortcut(available: List<String>, id: String, step: Int): Preferences {
    val shown = shortcutOrder(available)
    val index = shown.indexOf(id)
    if (index < 0 || step !in listOf(-1, 1)) return this
    val other = shown.getOrNull(index + step) ?: return this
    val next = (extensionShortcuts ?: shown).distinct().map { when (it) {
        id -> other
        other -> id
        else -> it
    } }
    return copy(extensionShortcuts = next)
}
