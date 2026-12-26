package app.mellowbrowser.android

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.*
import kotlin.math.abs
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*

@Composable
internal fun MenuButton(onClick: () -> Unit) {
    // Let the edge and scrolling parents handle movement. A rejected or vertical drag
    // can still end in a clickable's bounds, especially while the drawer is sliding.
    val tap = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            var dragged = false
            do {
                val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                val change = changes.singleOrNull()
                if (change == null || change.id != down.id ||
                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop) dragged = true
                if (dragged) changes.forEach { if (!it.pressed) it.consume() }
            } while (changes.any { it.pressed })
        }
    }
    ActionIcon(Glyph.More, BarAction.MENU.label, tap, onClick = onClick)
}

private fun Modifier.tabSwipes(model: BrowserModel) = pointerInput(model, model.sidebar.current, model.sidebar.active?.id, model.prefs.controls) {
    if (model.prefs.controls.toolbar == SwipeAction.OFF) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var claimed = false
        while (true) {
            val move = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
            if (move.isConsumed || move.id != down.id) break
            val delta = move.position - down.position
            if (!claimed) {
                if (!move.pressed || move.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis ||
                    abs(delta.y) > viewConfiguration.touchSlop) break
                if (abs(delta.x) < viewConfiguration.touchSlop) continue
                claimed = true
            }
            move.consume()
            if (!move.pressed) {
                if (abs(delta.x) >= 48.dp.toPx() && abs(delta.x) > abs(delta.y) * 2) {
                    model.swipe(model.prefs.controls.toolbar, delta.x < 0)
                }
                break
            }
        }
    }
}

@Composable
internal fun MobileBar(model: BrowserModel, toggle: () -> Unit, rail: Boolean = false) {
    val tab = model.pool.active
    val prefs = model.prefs
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth().background(LocalAppearance.current.rail).padding(horizontal = 4.dp)
        .height(56.dp).tabSwipes(model)) {
        val actions = prefs.toolbarForWidth(maxWidth.value.toInt())
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            for (item in actions) key(item) {
                when (item) {
                    BarAction.ADDRESS -> AddressField(tab?.page?.url, tab?.secure == true,
                        { model.showFinder(edit = true) }, { model.panel = Panel.Site }, Modifier.weight(1f),
                        temporary = tab?.temporary != null)
                    BarAction.MENU -> MenuButton { model.panel = Panel.Menu }
                    BarAction.NEW -> ActionIcon(Glyph.Plus, item.label) { model.showFinder() }
                    BarAction.SIDEBAR -> if (!rail) ActionIcon(if (prefs.rightSide) Glyph.RailRight else Glyph.RailLeft,
                        item.label, onClick = toggle)
                    BarAction.BACK -> ActionIcon(Glyph.Back, item.label, enabled = tab?.back == true,
                        hold = { if (tab != null) model.panel = Panel.TabHistory(tab) }) { tab?.session?.goBack() }
                    BarAction.FORWARD -> ActionIcon(Glyph.Forward, item.label, enabled = tab?.forward == true) {
                        tab?.session?.goForward()
                    }
                    BarAction.RELOAD -> {
                        val loading = (tab?.progress ?: 100) < 100
                        ActionIcon(if (loading) Glyph.Close else Glyph.Reload, if (loading) "Stop" else item.label,
                            enabled = tab != null) { tab?.refresh(model.pool) }
                    }
                    BarAction.FIND -> ActionIcon(Glyph.Find, item.label, enabled = tab != null && !tab.failed) { model.findInPage() }
                    BarAction.BOOKMARK -> {
                        val saved = tab != null && model.combinedLibrary.bookmarks.any { it.url == tab.page.url }
                        ActionIcon(Glyph.Bookmark, if (saved) "Remove bookmark" else "Add bookmark",
                            enabled = tab != null, color = if (saved) Peach else Soft) { tab?.let { model.bookmark(it.page) } }
                    }
                    BarAction.EXTENSIONS -> ActionIcon(Glyph.Addon, item.label) { model.panel = Panel.Extensions }
                    BarAction.CLOSED -> ActionIcon(Glyph.Clock, item.label, enabled = model.profile.closed.isNotEmpty()) {
                        model.panel = Panel.Closed
                    }
                    BarAction.SHARE -> ActionIcon(Glyph.Share, item.label, enabled = tab != null) {
                        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab?.page?.url)
                        context.startActivity(Intent.createChooser(intent, null))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ToolbarEditor(model: BrowserModel, close: () -> Unit) {
    val prefs = model.prefs
    val actions = prefs.toolbarItems()
    Sheet("Bottom toolbar", close) {
        Note("Address and Menu stay visible. On small screens, earlier buttons take priority.", Muted)
        for ((i, action) in actions.withIndex()) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OneLine(action.label, Modifier.weight(1f))
                ActionIcon(Glyph.Up, "Move ${action.label} earlier", enabled = i > 0) {
                    model.configure(prefs.shiftAction(action, -1))
                }
                ActionIcon(Glyph.Down, "Move ${action.label} later", enabled = i < actions.lastIndex) {
                    model.configure(prefs.shiftAction(action, 1))
                }
                if (!action.required) ActionIcon(Glyph.Close, "Remove ${action.label} from toolbar") {
                    model.configure(prefs.toggleAction(action))
                } else Spacer(Modifier.size(48.dp))
            }
        }
        Line()
        val hidden = BarAction.entries - actions.toSet()
        if (hidden.isNotEmpty()) Section("Add a button")
        for (action in hidden) {
            Option(action.label, Glyph.Plus) { model.configure(prefs.toggleAction(action)) }
        }
        Line()
        Option("Restore default toolbar", Glyph.Reload) { model.configure(prefs.copy(toolbar = emptyList())) }
    }
}
