package app.mellowbrowser.core

import kotlinx.serialization.Serializable

@Serializable
enum class SwipeAction { TABS, SPACES, HISTORY, OFF }

@Serializable
enum class Shortcut(val default: String) {
    NEW_TAB("T"), PRIVATE_TAB("Shift+P"), REOPEN("Shift+T"), ADDRESS("L"),
    FIND("F"), CLOSE("W"), RELOAD("R"), SIDEBAR("S"), MENU("M"),
    NEXT_TAB(""), PREVIOUS_TAB(""), NEXT_SPACE(""), PREVIOUS_SPACE(""),
}

@Serializable
data class Controls(
    val toolbar: SwipeAction = SwipeAction.TABS,
    val sidebar: SwipeAction = SwipeAction.SPACES,
    val reverse: Boolean = false,
    val edge: Boolean = true,
    val shortcuts: Map<Shortcut, String> = emptyMap(),
) {
    fun binding(command: Shortcut) = shortcuts[command] ?: command.default

    fun command(key: String) = if (validKey(key)) Shortcut.entries.singleOrNull { binding(it) == key } else null

    fun conflict(command: Shortcut, key: String) = if (key.isEmpty()) null else
        Shortcut.entries.firstOrNull { it != command && binding(it) == key }

    fun assign(command: Shortcut, key: String): Controls? {
        if (key.isNotEmpty() && !validKey(key) || conflict(command, key) != null) return null
        return copy(shortcuts = if (key == command.default) shortcuts - command else shortcuts + (command to key))
    }

    fun valid() = Shortcut.entries.all {
        val key = binding(it)
        key.isEmpty() || validKey(key) && conflict(it, key) == null
    }

    companion object {
        // Leave standard editing operations to Android and the web page.
        fun validKey(key: String) = key !in setOf("A", "C", "V", "X", "Y", "Z", "Shift+Z", "Shift+V") &&
            key.removePrefix("Shift+").singleOrNull()?.let { it in 'A'..'Z' || it in '0'..'9' } == true
    }
}
