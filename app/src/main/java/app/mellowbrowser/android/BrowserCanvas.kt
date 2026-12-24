package app.mellowbrowser.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.*

@Composable
internal fun BrowserCanvas(model: BrowserModel, tab: LiveTab?, full: Boolean) {
    val frame = requireNotNull(LocalViewport.current)
    val prefs = model.prefs
    val right = prefs.rightSide
    val search = model.pageSearch?.takeIf { it.tab === tab }
    var resize by remember(frame.area.width, right, full, frame.fold) { mutableStateOf<Int?>(null) }
    val actual = if (resize != null) prefs.copy(railWidth = requireNotNull(resize)) else prefs
    val group = model.panes.view
    val budget = remember(frame.area.width, frame.openHeight, group?.tabs?.size) { model.pool.budget() }
    val layout = BrowserLayout.measure(frame.area.width, frame.area.height, actual,
        pages = group?.tabs?.size ?: 1, budget = budget, positions = model.panes.positions,
        fold = frame.fold, fullscreen = full, find = search != null,
        openHeight = frame.openHeight, fontScale = LocalDensity.current.fontScale)
    val docked = layout.sidebar != null
    SideEffect { model.docked = docked; model.railVisible = layout.rail != null }
    LaunchedEffect(docked, full) { if (docked || full) model.drawer = false }
    val drawer = !docked && !full && model.drawer
    fun toggle() {
        when {
            docked -> model.configure(prefs.copy(wideSidebar = WideSidebar.RAIL))
            else -> model.drawer = !model.drawer
        }
    }
    val motion = remember(right, docked, full) { SidebarMotion() }
    val visible = motion.openFraction(drawer, prefs.reduceMotion)
    val safe = frame.safe
    val width = prefs.railWidth.coerceIn(BrowserLayout.widths).coerceAtMost((safe.width * .92f).toInt())
    val widthPx = with(LocalDensity.current) { width.dp.toPx() }
    Box(Modifier.fillMaxSize().then(
        if (!docked && !full) Modifier.sidebarEdge(motion, model, false, widthPx) else Modifier,
    )) {
        PanePages(model, tab, layout, group)
        layout.sidebar?.let { SidebarView(model, Modifier.area(it), ::toggle) }
        layout.handle?.let { box ->
            ResizeHandle(box, true, "Resize sidebar", actual.railWidth.coerceIn(BrowserLayout.widths),
                BrowserLayout.widths.first..minOf(BrowserLayout.widths.last, frame.area.width - 320 - BrowserLayout.RESIZE),
                change = { resize = it },
                finish = { model.configure(model.prefs.copy(railWidth = it)); resize = null },
                cancel = { resize = null }, reverse = right)
        }
        layout.rail?.let { box ->
            IconRail(model, Modifier.area(box)) {
                if (prefs.wideSidebar == WideSidebar.OPEN) model.drawer = true
                else model.configure(prefs.copy(wideSidebar = WideSidebar.OPEN))
            }
        }
        layout.toolbar?.let { box ->
            Box(Modifier.area(box)) {
                if (search != null) FindInPage(search) { model.pageSearch = null }
                else MobileBar(model, ::toggle, layout.rail != null)
            }
        }
        if (!docked && !full && (drawer || visible > 0f)) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(.50f * visible))
                .clickable(interactionSource = null, indication = null, onClickLabel = "Hide sidebar") { model.drawer = false })
            val area = safe.copy(x = if (right) safe.right - width else safe.x, width = width)
            SidebarView(model, Modifier.area(area)
                .offset { IntOffset(((1f - visible) * widthPx * if (right) 1 else -1).toInt(), 0) }
                .shadow(22.dp).sidebarEdge(motion, model, true, widthPx), ::toggle)
        }
    }
}

@Composable
internal fun PageContent(model: BrowserModel, tab: LiveTab?, focused: Boolean = true) {
    Box(Modifier.fillMaxSize()) {
        when {
            tab == null -> Welcome(model.privateMode || model.sync.connected, { model.showFinder() }, { model.panel = Panel.Sync })
            tab.failed -> ErrorPage(tab) { model.pool.retry(tab) }
            else -> WebSurface(tab.session, tab, focused && model.prefs.autofill)
        }
        if (tab != null && tab.progress < 100) {
            LinearProgressIndicator({ tab.progress / 100f }, Modifier.fillMaxWidth().height(2.dp))
        }
    }
}
