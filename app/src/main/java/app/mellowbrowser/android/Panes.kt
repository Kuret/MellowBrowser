package app.mellowbrowser.android

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mellowbrowser.core.*

internal class Panes(private val model: BrowserModel) {
    private val layout get() = model.profile.layout
    private var resize by mutableStateOf<Pair<String, Track>?>(null)
    val positions get(): Map<DividerKey, Float> {
        val track = resize?.takeIf { it.first == model.sidebar.current }?.second ?: return layout.positions
        return layout.positions + (track.key to track.ratio)
    }
    fun resize(key: DividerKey, ratio: Float) { resize = model.sidebar.current to Track(key, ratio) }
    fun finish(key: DividerKey, ratio: Float) {
        model.layout(layout.resize(key, ratio))
        resize = null
    }
    fun cancel() { resize = null }
    fun resetDividers() = model.layout(layout.copy(tracks = emptyList()))

    val bounds = mutableMapOf<String, Rect>()
    var capacity by mutableIntStateOf(1)
    var target by mutableStateOf<String?>(null)
    var dragging by mutableStateOf<String?>(null)
    val view get() = layout.view(model.sidebar)
    val canAdd get() = view?.let { it.tabs.size < capacity } == true

    private fun set(group: SplitView) {
        if (group.tabs.any { !model.sidebar.canDisplay(it) }) return
        model.layout(layout.copy(tabs = group.tabs))
        model.select(group.focus)
    }

    fun add(id: String) {
        val group = view ?: return
        if (canAdd && model.sidebar.canDisplay(id)) set(group.beside(id))
    }

    fun single() {
        val group = view ?: return
        model.layout(layout.copy(tabs = emptyList(), hidden = layout.hidden + group.tabs))
        model.dismiss()
    }

    fun desktop() {
        model.layout(SpaceLayout())
        model.dismiss()
    }

    fun share(view: SplitView) {
        if (model.privateMode || model.recovering || view != this.view) return
        val before = model.sidebar
        val next = before.shareSplit(view.tabs, model.prefs.includeRegular)
        if (next === before) return
        model.change(next, false)
        model.layout(layout.copy(tabs = emptyList(), hidden = layout.hidden - view.tabs.toSet()))
        model.dismiss()
    }

    fun separate(split: ZenRecord) {
        model.panel = Panel.Confirm("Remove this split from Zen? All its tabs will stay open.", "Remove split") {
            val current = model.sidebar
            if (model.privateMode || model.recovering || current.items[split.id] != split) {
                model.notice("The split changed. Try again.")
            } else {
                val next = current.dissolveSplit(split.id, model.prefs.includeRegular)
                if (next !== current) {
                    model.change(next, false)
                    if (layout.tabs.any(split.members::contains)) model.layout(layout.copy(tabs = emptyList()))
                }
            }
            model.dismiss()
        }
    }

    fun remove(id: String) {
        val group = view ?: return
        if (id !in group.tabs) return
        val next = group.without(id)
        model.layout(layout.copy(hidden = layout.hidden + group.tabs, tabs = next.tabs))
        model.select(next.focus)
    }

    fun swap(source: String, destination: String) {
        val group = view ?: return
        set(group.swap(source, destination))
    }

    fun hover(id: String?, point: Offset?) {
        dragging = id
        target = point?.let { here -> bounds.entries.firstOrNull { it.value.contains(here) }?.key }
    }

    fun drop(id: String, point: Offset) {
        val group = view ?: return
        val entry = bounds.entries.firstOrNull { it.key in group.tabs && it.value.contains(point) } ?: return
        val reference = entry.key
        if (id == reference) return
        if (id in group.tabs) {
            swap(id, reference)
            return
        }
        if (!canAdd) return
        val before = point.x < entry.value.center.x
        val preview = model.glances.current
        val new = if (preview?.id == id) {
            model.glances.promote(preview, model.sidebar.current) ?: return
        } else id.takeIf(model.sidebar::canDisplay) ?: return
        set(group.beside(new, reference, before))
    }

    fun promote(preview: LiveTab) {
        val group = view ?: return
        if (!canAdd) return
        val id = model.glances.promote(preview, model.sidebar.current) ?: return
        set(group.beside(id))
    }

    fun reset() {
        cancel()
        bounds.clear()
        hover(null, null)
    }
}

@Composable
internal fun Modifier.dragPane(panes: Panes, id: String, onSwipeDown: (() -> Unit)? = null): Modifier {
    val dismiss by rememberUpdatedState(onSwipeDown)
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(panes, id, onSwipeDown != null) {
        var point = Offset.Zero
        var travel = Offset.Zero
        fun movingDown() = dismiss != null && travel.y > kotlin.math.abs(travel.x) * 1.35f
        detectDragGestures(
            onDragStart = { travel = Offset.Zero; point = origin + it; panes.hover(id, point) },
            onDragCancel = { panes.hover(null, null) },
            onDragEnd = {
                panes.hover(null, null)
                if (movingDown()) {
                    if (travel.y > 68.dp.toPx()) dismiss?.invoke()
                } else panes.drop(id, point)
            },
        ) { change, delta ->
            travel += delta
            change.consume()
            point = origin + change.position
            if (movingDown()) panes.hover(null, null) else panes.hover(id, point)
        }
    }
}

@Composable
internal fun SplitSheet(model: BrowserModel, close: () -> Unit) {
    val state = model.sidebar
    val panes = model.panes
    val view = panes.view ?: return LaunchedEffect(Unit) { close() }
    val candidates = (state.visibleEssentials(model.prefs.separateEssentials) +
        state.pins(true).map { it.item } + state.normal)
        .filter { state.canDisplay(it.id) && it.id !in view.tabs }
    Sheet("Split view", close) {
        if (view.tabs.size > 1) {
            Option("Show one page", Glyph.Out, "Keep the other tabs open.") { panes.single() }
            for ((i, id) in view.tabs.withIndex()) {
                Option(state.items.getValue(id).label, leading = { SiteMark(state.page(state.items.getValue(id)).url) },
                    trailing = {
                        Row {
                            if (i > 0) ActionIcon(Glyph.Up, "Move pane earlier") { panes.swap(id, view.tabs[i - 1]) }
                            if (i < view.tabs.lastIndex) ActionIcon(Glyph.Down, "Move pane later") { panes.swap(id, view.tabs[i + 1]) }
                            ActionIcon(Glyph.Close, "Remove pane") { panes.remove(id) }
                        }
                    }) { model.select(id) }
            }
            Option("Reset dividers", Glyph.Reload, enabled = panes.positions.isNotEmpty()) { panes.resetDividers(); close() }
            Line()
        }
        if (!model.privateMode && !model.recovering) {
            val includeRegular = model.prefs.includeRegular
            val split = state.zenSplit(view.focus)
            val share = remember(state.items, includeRegular, view) { state.shareSplit(view.tabs, includeRegular) !== state }
            if (share) {
                Option("Save split to Zen", Glyph.Sync, "Sync these tabs and their order when two-way sync is on.") {
                    panes.share(view)
                }
            } else if (view.tabs.size > 1 && view.tabs != split?.members) {
                val hint = if (!includeRegular && view.tabs.any { state.items[it]?.regular == true })
                    "Regular tabs stay on this device unless you include them in Zen Sync."
                else "Zen supports two to four pins or regular tabs in the same space or folder. Keep Essentials and other splits separate."
                Note(hint, Muted)
            }
            if (split != null && state.dissolveSplit(split.id, includeRegular) !== state) {
                Option("Remove split from Zen", Glyph.Out, "Keep all tabs open.") { panes.separate(split) }
            }
        }
        if (state.isSplitMember(view.focus)) {
            Option("Use desktop split", Glyph.Grid, "Show the saved group and reset local dividers.") { panes.desktop() }
        }
        when {
            !panes.canAdd -> Note("There’s no room for another page at this window size.", Muted)
            candidates.isEmpty() -> Note("Open another tab in this space to use split view.", Muted)
            else -> {
                Section("Add a page")
                for (item in candidates) {
                    val url = state.page(item).url
                    Option(item.label, hint = Address.host(url), leading = { SiteMark(url) }) { panes.add(item.id) }
                }
            }
        }
    }
}

@Composable
internal fun PanePages(model: BrowserModel, active: LiveTab?, layout: BrowserLayout, group: SplitView?) {
    val panes = model.panes
    val pool = model.pool
    val ids = group?.takeIf { it.focus == active?.id }?.visible(layout.grid.cells.size) ?: listOfNotNull(active?.id)
    SideEffect { panes.capacity = layout.capacity }
    LaunchedEffect(ids, active) {
        if (active?.id == model.sidebar.active?.id && active === pool.active && !model.recovering) {
            pool.display(model.sidebar, ids)
        }
    }
    if (ids.isEmpty()) Box(Modifier.area(layout.grid.cells.first())) { PageContent(model, null) }
    val all = pool.visibleTabs
    for ((i, id) in ids.withIndex()) key(id) {
        val tab = all[id]
        val focused = id == active?.id
        val split = ids.size > 1
        val targeted = panes.target == id
        val color = if (targeted || focused) LocalAppearance.current.accent else Muted
        DisposableEffect(id) { onDispose { panes.bounds.remove(id) } }
        Box(Modifier.area(layout.grid.cells[i]).onGloballyPositioned { panes.bounds[id] = it.boundsInRoot() }
            .then(if (split) Modifier.border(1.dp, if (focused) color.copy(.38f) else Hairline) else Modifier)
            .pointerInput(id, focused) {
                if (!focused) awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (panes.view?.tabs?.contains(id) == true) model.select(id)
                }
            }) {
            Column(Modifier.fillMaxSize().padding(if (split) 1.dp else 0.dp)) {
                if (split) {
                    Row(Modifier.fillMaxWidth().background(if (focused) LocalAppearance.current.selected else Paper)
                        .height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).fillMaxHeight().dragPane(panes, id).clickable { model.select(id) }
                            .semantics { contentDescription = "Pane ${i + 1}"; selected = focused }
                            .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Symbol(Glyph.Grip, color, 17.dp)
                            Spacer(Modifier.width(8.dp))
                            OneLine(Address.host(tab?.page?.url.orEmpty()), Modifier.weight(1f), color, 13.sp)
                        }
                        ActionIcon(Glyph.Grid, "Manage split") { model.panel = Panel.Split }
                        ActionIcon(Glyph.Close, "Remove pane ${i + 1}") { panes.remove(id) }
                    }
                }
                Box(Modifier.weight(1f)) {
                    if (tab != null) PageContent(model, tab, focused)
                }
            }
            if (targeted) Box(Modifier.matchParentSize().background(color.copy(.12f)).border(3.dp, color))
        }
    }
    for (divider in layout.grid.dividers) {
        val handle = divider.key
        key(model.sidebar.current, handle, divider.length, if (handle.vertical) divider.bounds.y else divider.bounds.x) {
            ResizeHandle(divider.bounds, handle.vertical, if (handle.vertical) "Resize columns" else "Resize rows",
                divider.position, divider.range, change = { panes.resize(handle, it.toFloat() / divider.length) },
                finish = { panes.finish(handle, it.toFloat() / divider.length) }, cancel = panes::cancel)
        }
    }
}
