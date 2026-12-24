package app.mellowbrowser.android

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*
import kotlin.math.roundToInt

@Composable
internal fun ResizeHandle(
    box: AreaDp, vertical: Boolean, label: String, value: Int, range: IntRange,
    change: (Int) -> Unit, finish: (Int) -> Unit, cancel: () -> Unit, reverse: Boolean = false,
) {
    val density = LocalDensity.current.density
    val current by rememberUpdatedState(value)
    val limits by rememberUpdatedState(range)
    val drag by rememberUpdatedState(change)
    val done by rememberUpdatedState(finish)
    val abort by rememberUpdatedState(cancel)
    var dragging by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val ink = if (dragging || focused) LocalAppearance.current.accent else Muted
    Box(Modifier.area(box).background(if (dragging || focused) Selected else Ink)
        .onFocusChanged { focused = it.isFocused }
        .semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat())
            setProgress { finish(it.roundToInt().coerceIn(range)); true }
        }
        .onKeyEvent {
            if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
            val step = when (it.key) {
                Key.DirectionLeft -> if (vertical) -12 else return@onKeyEvent false
                Key.DirectionRight -> if (vertical) 12 else return@onKeyEvent false
                Key.DirectionUp -> if (!vertical) -12 else return@onKeyEvent false
                Key.DirectionDown -> if (!vertical) 12 else return@onKeyEvent false
                else -> return@onKeyEvent false
            }
            finish((value + if (reverse) -step else step).coerceIn(range))
            true
        }.focusable()
        .pointerInput(vertical, reverse, density) {
            var start = 0
            var delta = 0f
            fun position() = (start + (delta / density).roundToInt()).coerceIn(limits)
            detectDragGestures(
                onDragStart = {
                    dragging = true
                    start = current
                    delta = 0f
                },
                onDragCancel = { dragging = false; abort() },
                onDragEnd = { dragging = false; done(position()) },
            ) { change, amount ->
                change.consume()
                delta += (if (vertical) amount.x else amount.y) * if (reverse) -1 else 1
                drag(position())
            }
        }, Alignment.Center) {
        Box((if (vertical) Modifier.size(3.dp, 38.dp) else Modifier.size(38.dp, 3.dp))
            .background(ink.copy(alpha = if (dragging || focused) 1f else .56f), CircleShape))
    }
}

@Composable
internal fun IconRail(model: BrowserModel, modifier: Modifier, expand: () -> Unit) {
    val sidebar = model.publicSidebar
    val items = remember(sidebar.items, sidebar.current, sidebar.active?.id, model.prefs.separateEssentials) {
        sidebar.visibleEssentials(model.prefs.separateEssentials) +
            sidebar.pins(includeCollapsed = true).map { it.item }.filter { it.isTab } + sidebar.normal
    }
    val list = rememberLazyListState()
    val current = sidebar.active?.id
    LaunchedEffect(sidebar.current, current) {
        val index = items.indexOfFirst { it.id == current }
        if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == index }) list.scrollToItem(index)
    }
    Column(modifier.background(LocalAppearance.current.rail).padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        ActionIcon(if (model.prefs.rightSide) Glyph.RailRight else Glyph.RailLeft, "Show sidebar", onClick = expand)
        LazyColumn(Modifier.weight(1f), state = list) {
            items(items, key = { it.id }) { item ->
                val selected = item.id == current
                Box(Modifier.size(48.dp).clip(SmallCorner)
                    .background(if (selected) LocalAppearance.current.selected else androidx.compose.ui.graphics.Color.Transparent)
                    .combinedClickable(role = Role.Tab, onClick = { model.select(item.id) }, onLongClickLabel = "Tab actions",
                        onLongClick = { model.panel = Panel.Actions(item.id) })
                    .semantics { contentDescription = item.label; this.selected = selected }, Alignment.Center) {
                    SiteMark(item.url, model.profile.icons[Address.host(item.url)].orEmpty(),
                        model.pool.icons[Address.host(item.url)], size = 21.dp)
                    if (selected) Box(Modifier.align(if (model.prefs.rightSide) Alignment.CenterStart else Alignment.CenterEnd)
                        .size(3.dp, 18.dp).background(LocalAppearance.current.accent, CircleShape))
                }
            }
        }
        Box(Modifier.size(48.dp).clip(SmallCorner).clickable(role = Role.Button) { model.drawer = true }
            .semantics { contentDescription = "Switch spaces" }, Alignment.Center) {
            SpaceMark(sidebar.space)
        }
    }
}

@Composable
internal fun WideSidebarChoices(model: BrowserModel) {
    Section("Wide screens")
    val prefs = model.prefs
    fun choose(mode: WideSidebar) {
        model.drawer = false
        model.configure(prefs.copy(wideSidebar = mode))
    }
    ChoiceLine("Keep sidebar open", prefs.wideSidebar == WideSidebar.OPEN) { choose(WideSidebar.OPEN) }
    ChoiceLine("Collapse to icons", prefs.wideSidebar == WideSidebar.RAIL) { choose(WideSidebar.RAIL) }
    ChoiceLine("Swipe in from the edge", prefs.wideSidebar == WideSidebar.HIDDEN) { choose(WideSidebar.HIDDEN) }
}
