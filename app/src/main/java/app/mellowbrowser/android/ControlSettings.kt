package app.mellowbrowser.android

import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import app.mellowbrowser.core.*

internal fun KeyEvent.controlKey(): String? {
    if (!isCtrlPressed || isAltPressed || isMetaPressed || isFunctionPressed) return null
    val key = when (keyCode) {
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 'A' + (keyCode - KeyEvent.KEYCODE_A)
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (keyCode - KeyEvent.KEYCODE_0)
        else -> return null
    }
    return if (isShiftPressed) "Shift+$key" else key.toString()
}

internal fun BrowserModel.swipe(action: SwipeAction, left: Boolean) {
    navigate(action, left != prefs.controls.reverse)
}

private fun BrowserModel.navigate(action: SwipeAction, next: Boolean) {
    when (action) {
        SwipeAction.TABS -> sidebar.adjacentTab(next, prefs.separateEssentials)?.let(::select)
        SwipeAction.SPACES -> {
            val spaces = sidebar.spaces
            val index = spaces.indexOfFirst { it.id == sidebar.current }
            spaces.getOrNull(index + if (next) 1 else -1)?.let { select(it.id) }
        }
        SwipeAction.HISTORY -> pool.active?.let {
            if (next && it.forward) it.session.goForward() else if (!next && it.back) it.session.goBack()
        }
        SwipeAction.OFF -> Unit
    }
}

internal fun BrowserModel.shortcut(command: Shortcut) {
    when (command) {
        Shortcut.PRIVATE_TAB -> privateTabs(newTab = true)
        Shortcut.NEW_TAB -> showFinder()
        Shortcut.REOPEN -> reopen()
        Shortcut.FIND -> findInPage()
        Shortcut.ADDRESS -> showFinder(edit = true)
        Shortcut.CLOSE -> sidebar.active?.let { pageClosed(it.id) }
        Shortcut.RELOAD -> pool.active?.refresh(pool)
        Shortcut.SIDEBAR -> when {
            docked -> configure(prefs.copy(wideSidebar = WideSidebar.RAIL))
            railVisible && prefs.wideSidebar == WideSidebar.RAIL -> configure(prefs.copy(wideSidebar = WideSidebar.OPEN))
            else -> drawer = !drawer
        }
        Shortcut.MENU -> panel = Panel.Menu
        Shortcut.NEXT_TAB, Shortcut.PREVIOUS_TAB -> navigate(SwipeAction.TABS, command == Shortcut.NEXT_TAB)
        Shortcut.NEXT_SPACE, Shortcut.PREVIOUS_SPACE -> navigate(SwipeAction.SPACES, command == Shortcut.NEXT_SPACE)
    }
}

internal val Shortcut.title get() = when (this) {
    Shortcut.PRIVATE_TAB -> "New private tab"
    Shortcut.NEW_TAB -> "New Tab"
    Shortcut.REOPEN -> "Reopen closed tab"
    Shortcut.FIND -> "Find in page"
    Shortcut.ADDRESS -> "Edit address"
    Shortcut.CLOSE -> "Close tab"
    Shortcut.RELOAD -> "Reload"
    Shortcut.SIDEBAR -> "Toggle sidebar"
    Shortcut.MENU -> "Open menu"
    Shortcut.NEXT_TAB -> "Next tab"
    Shortcut.PREVIOUS_TAB -> "Previous tab"
    Shortcut.NEXT_SPACE -> "Next space"
    Shortcut.PREVIOUS_SPACE -> "Previous space"
}

internal val Controls.edgeLabel get() = if (!edge) "Off" else edgeSide.title

internal val SidebarEdge.title get() = when (this) {
    SidebarEdge.EITHER -> "Either edge"
    SidebarEdge.LEFT -> "Left edge"
    SidebarEdge.RIGHT -> "Right edge"
}

internal val SwipeAction.title get() = when (this) {
    SwipeAction.SPACES -> "Switch spaces"
    SwipeAction.TABS -> "Switch tabs"
    SwipeAction.HISTORY -> "Go back or forward"
    SwipeAction.OFF -> "Off"
}

@Composable
internal fun ControlSettings(model: BrowserModel, close: () -> Unit) {
    val controls = model.prefs.controls
    var toolbar by remember { mutableStateOf<Boolean?>(null) }
    var editing by remember { mutableStateOf<Shortcut?>(null) }
    fun save(next: Controls) { model.configure(model.prefs.copy(controls = next)) }
    val command = editing
    val bar = toolbar
    if (command != null) {
        val binding = controls.binding(command)
        var letter by remember(command) { mutableStateOf(binding.takeLast(1)) }
        var shift by remember(command) { mutableStateOf(binding.startsWith("Shift+")) }
        val shortcut = if (shift && letter.isNotEmpty()) "Shift+$letter" else letter
        val conflict = controls.conflict(command, shortcut)
        val valid = Controls.validKey(shortcut)
        Sheet(command.title, { editing = null }, nested = true) {
            Column(Modifier.onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val key = native.controlKey() ?: return@onPreviewKeyEvent false
                if (native.action == KeyEvent.ACTION_DOWN) {
                    letter = key.takeLast(1)
                    shift = native.isShiftPressed
                }
                true
            }) {
                Note("Press a Ctrl shortcut or enter a letter or number. Mellow leaves common editing shortcuts available.", Muted)
                Entry("Letter or number", letter, limit = 1, focus = true) {
                    if (it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' }) letter = it.uppercase()
                }
                SwitchOption("Include Shift", shift) { shift = it }
                if (conflict != null) Note("Ctrl+$shortcut is assigned to “${conflict.title}”.", Danger)
                else if (letter.isNotEmpty() && !valid) Note("This shortcut is reserved for editing.", Danger)
                Primary(if (valid) "Use Ctrl+$shortcut" else "Save shortcut", valid && conflict == null) {
                    controls.assign(command, shortcut)?.let(::save)
                    editing = null
                }
                Option("Remove shortcut", enabled = binding.isNotEmpty()) {
                    controls.assign(command, "")?.let(::save)
                    editing = null
                }
            }
        }
    } else if (bar != null) {
        Sheet(if (bar) "Toolbar swipe" else "Sidebar swipe", { toolbar = null }, nested = true) {
            for (action in SwipeAction.entries) {
                ChoiceLine(action.title, action == if (bar) controls.toolbar else controls.sidebar) {
                    save(if (bar) controls.copy(toolbar = action) else controls.copy(sidebar = action))
                    toolbar = null
                }
            }
        }
    } else Sheet("Gestures and keyboard", close) {
        Section("Horizontal swipes")
        Option("Bottom toolbar", hint = controls.toolbar.title) { toolbar = true }
        Option("Sidebar", hint = controls.sidebar.title) { toolbar = false }
        SwitchOption("Reverse swipe direction", controls.reverse) { save(controls.copy(reverse = it)) }
        SwitchOption("Swipe from the edge", controls.edge, "Open or close the sidebar on smaller screens.") {
            save(controls.copy(edge = it))
        }
        Section("Keyboard shortcuts")
        for (item in Shortcut.entries) {
            val key = controls.binding(item)
            Option(item.title, hint = if (key.isEmpty()) "Unassigned" else "Ctrl+$key") { editing = item }
        }
        Line()
        Option("Restore default gestures and shortcuts", enabled = controls != Controls()) { save(Controls()) }
    }
}
