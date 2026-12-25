package app.mellowbrowser.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.*

@Composable
internal fun BrowserCanvas(model: BrowserModel, tab: LiveTab?, full: Boolean) {
    val frame = requireNotNull(LocalViewport.current)
    val prefs = model.prefs
    val right = prefs.rightSide
    val exploring = touchExplorationEnabled()
    val search = model.pageSearch?.takeIf { it.tab === tab }
    var resize by remember(frame.area.width, right, full, frame.fold) { mutableStateOf<Int?>(null) }
    val actual = if (resize != null || exploring && prefs.hideBottomToolbar) {
        prefs.copy(railWidth = resize ?: prefs.railWidth, hideBottomToolbar = prefs.hideBottomToolbar && !exploring)
    } else prefs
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
    val motion = remember(right, docked, full, frame.fold) { SidebarMotion(right) }
    val fromRight = model.drawerOnRight ?: motion.right
    SideEffect { if (drawer) motion.right = fromRight }
    val visible = motion.openFraction(drawer, prefs.reduceMotion)
    val left = frame.drawer(false, prefs.railWidth)
    val end = frame.drawer(true, prefs.railWidth)
    val density = LocalDensity.current
    val leftPx = with(density) { left.width.dp.toPx() }
    val rightPx = with(density) { end.width.dp.toPx() }
    val edges = !full && !exploring && prefs.controls.edge && search == null &&
        WindowInsets.ime.getBottom(density) == 0 && model.panel == null && model.finder == null &&
        model.glances.current == null && model.addons.popup == null && model.addons.prompt == null &&
        model.links.pending == null && model.file == null && model.pool.prompts.current == null &&
        model.pool.permissions.request == null && model.locks.pending == null
    if (edges && !drawer) SidebarBack(model, motion)
    Box(Modifier.fillMaxSize().then(
        if (edges && !drawer) Modifier.sidebarEdge(motion, model, leftPx, rightPx) else Modifier,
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
            val area = if (fromRight) end else left
            val offset = if (fromRight) rightPx else -leftPx
            SidebarView(model, Modifier.area(area)
                .absoluteOffset { IntOffset(((1f - visible) * offset).toInt(), 0) }
                .shadow(22.dp).then(if (edges && drawer) {
                    Modifier.sidebarEdge(motion, model, leftPx, rightPx, fromRight)
                } else Modifier), ::toggle, fromRight)
        } else if (docked && visible > 0f) {
            // Moving a docked sidebar should not resize a running page until release.
            Box(Modifier.align(if (fromRight) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft)
                .width((8 + visible * 40).dp).height(72.dp).background(Selected, SmallCorner), Alignment.Center) {
                Symbol(if (fromRight) Glyph.RailRight else Glyph.RailLeft, Peach)
            }
        }
    }
}

@Composable
private fun touchExplorationEnabled(): Boolean {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java) ?: return false
    var enabled by remember(manager) { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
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
