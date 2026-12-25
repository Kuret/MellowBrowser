package app.mellowbrowser.android

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.*
import app.mellowbrowser.core.Drop
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.Address
import app.mellowbrowser.core.SwipeAction
import app.mellowbrowser.core.Sidebar
import app.mellowbrowser.core.shortcutOrder
import app.mellowbrowser.core.ZenRecord
import org.mozilla.geckoview.WebExtension

@Composable
internal fun SidebarView(model: BrowserModel, modifier: Modifier, toggle: () -> Unit, right: Boolean = model.prefs.rightSide) {
    val tab = model.pool.active
    val current = model.sidebar.active
    SidebarContent(
        sidebar = model.publicSidebar, modifier = modifier, icons = model.pool.icons,
        select = model::select, close = model::remove, commit = model::drop, reset = model::resetPin, actions = { model.panel = Panel.Actions(it) },
        newTab = { model.showFinder() }, newSpace = { model.panel = Panel.Space() },
        separateEssentials = model.prefs.separateEssentials, positions = model.sidebarPositions,
        outside = model.panes::drop, hover = model.panes::hover,
        swipeSpaces = model.prefs.controls.sidebar == SwipeAction.SPACES,
        reverse = model.prefs.controls.reverse, reduceMotion = model.prefs.reduceMotion, locked = model::locked,
        onSwipe = when (model.prefs.controls.sidebar) {
            SwipeAction.OFF, SwipeAction.SPACES -> null
            else -> { left -> model.swipe(model.prefs.controls.sidebar, left) }
        },
        header = {
            RailToolbar(
                right = right, back = tab?.back == true, forward = tab?.forward == true,
                hasTab = tab != null, loading = (tab?.progress ?: 100) < 100,
                menu = { model.panel = Panel.Menu }, toggle = toggle, goBack = { tab?.session?.goBack() },
                goForward = { tab?.session?.goForward() }, reload = { tab?.refresh(model.pool) },
                history = { if (tab != null) model.panel = Panel.TabHistory(tab) }, docked = model.docked,
            )
            AddressField(
                page = tab?.page?.url, secure = tab?.secure == true, temporary = tab?.temporary != null,
                edit = { model.showFinder(edit = true) },
                details = { model.panel = if (current != null) Panel.Site else Panel.Menu },
            )
            if (!model.privateMode && !model.restricted) ExtensionStrip(model) { model.drawer = false }
        },
    )
}

internal fun LiveTab.refresh(pool: SessionPool) {
    when {
        failed -> pool.retry(this)
        progress < 100 -> session.stop()
        else -> session.reload()
    }
}

@Composable
internal fun RailToolbar(
    right: Boolean, back: Boolean, forward: Boolean, hasTab: Boolean, loading: Boolean,
    menu: () -> Unit, toggle: () -> Unit, goBack: () -> Unit, goForward: () -> Unit, reload: () -> Unit,
    history: (() -> Unit)? = null, docked: Boolean = false,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        Row(Modifier.horizontalScroll(rememberScrollState()).widthIn(min = width),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            ActionIcon(Glyph.More, "Menu", onClick = menu)
            ActionIcon(if (right) Glyph.RailRight else Glyph.RailLeft,
                if (docked) "Collapse sidebar" else "Hide sidebar", onClick = toggle)
            ActionIcon(Glyph.Back, "Back", enabled = back, hold = history, onClick = goBack)
            ActionIcon(Glyph.Forward, "Forward", enabled = forward, onClick = goForward)
            ActionIcon(if (loading) Glyph.Close else Glyph.Reload, if (loading) "Stop" else "Reload",
                enabled = hasTab, onClick = reload)
        }
    }
}

@Composable
internal fun AddressField(
    page: String?, secure: Boolean, edit: () -> Unit, details: () -> Unit, modifier: Modifier = Modifier,
    temporary: Boolean = false,
) {
    Row(modifier.fillMaxWidth().height(48.dp).clip(SmallCorner).background(Selected),
        verticalAlignment = Alignment.CenterVertically) {
        if (page != null) ActionIcon(if (secure) Glyph.Locked else Glyph.Globe,
            "Site settings", onClick = details)
        Box(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClick = edit)
            .padding(start = if (page == null) 12.dp else 0.dp, end = 10.dp)
            .semantics { contentDescription = "Address" }, contentAlignment = Alignment.CenterStart) {
            if (page == null) OneLine("Search or enter address", color = Muted)
            else Text(Address.host(page), color = Bright, fontSize = 14.sp, maxLines = 1,
                overflow = TextOverflow.StartEllipsis)
        }
        if (temporary) Box(Modifier.padding(end = 9.dp)) {
            Symbol(Glyph.Clock, Peach, 16.dp, "Temporary container")
        }
    }
}

@Composable
private fun ExtensionStrip(model: BrowserModel, onOpen: () -> Unit) {
    val addons = model.addons
    val enabled = addons.actions()
    val active = model.prefs.shortcutOrder(enabled.keys.toList()).mapNotNull(enabled::get)
    if (active.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        for (extension in active) key(extension.id) {
            val action = addons.buttons.getValue(extension.id)
            DisposableEffect(extension.id) { onDispose { addons.anchors.remove(extension.id) } }
            Box(Modifier.size(48.dp).onGloballyPositioned {
                addons.anchors[extension.id] = it.boundsInWindow()
            }.clip(SmallCorner).background(Tile)
                .clickable(role = Role.Button, onClickLabel = extension.metaData.name) { onOpen(); action.click() },
                Alignment.Center) {
                ExtensionMark(extension, action)
            }
        }
    }
}

@Composable
internal fun ExtensionMark(item: WebExtension, action: WebExtension.Action? = null) {
    val image = action?.icon ?: item.metaData.icon
    var bitmap by remember(image) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(image) { image.getBitmap(64).accept({ bitmap = it }, {}) }
    val icon = bitmap
    if (icon != null) Image(icon.asImageBitmap(), item.metaData.name, Modifier.size(19.dp))
    else Symbol(Glyph.Addon, label = item.metaData.name)
}

@Composable
internal fun SidebarContent(
    sidebar: Sidebar,
    modifier: Modifier,
    icons: Map<String, Bitmap>,
    select: (String) -> Unit,
    close: (String) -> Unit,
    actions: (String) -> Unit,
    newTab: () -> Unit,
    newSpace: () -> Unit,
    separateEssentials: Boolean = true,
    positions: SidebarPositions = remember { SidebarPositions() },
    commit: (Drop) -> Unit = {},
    reset: (String) -> Unit = {},
    outside: (String, Offset) -> Unit = { _, _ -> },
    hover: (String?, Offset?) -> Unit = { _, _ -> },
    swipeSpaces: Boolean = true,
    reverse: Boolean = false,
    reduceMotion: Boolean = false,
    locked: (String) -> Boolean = { false },
    onSwipe: ((Boolean) -> Unit)? = null,
    header: @Composable () -> Unit,
) {
    val active = sidebar.active?.id
    val spaces = remember(sidebar.items) { sidebar.spaces }
    val current = sidebar.current
    val restored = remember(current) { positions.saved[current] }
    val list = key(current) { rememberLazyListState(restored?.index ?: 0, restored?.offset ?: 0) }
    val latestActive = key(current) { rememberUpdatedState(active) }
    DisposableEffect(current, list) {
        onDispose { positions.saved[current] = SidebarPositions.Saved(
            list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, latestActive.value) }
    }
    SideEffect { positions.saved.keys.retainAll(spaces.map { it.id }.toSet()) }
    val strip = rememberLazyListState()
    val motion = if (swipeSpaces && spaces.size > 1) {
        rememberSpaceMotion(current, spaces, reverse, reduceMotion, locked, select)
    } else null
    GestureSidebar(sidebar, modifier, list, strip, motion, onSwipe, actions, commit, outside, hover) { gestures ->
        header()
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()
            .onGloballyPositioned { gestures.listBounds = it.boundsInRoot() }) {
            key(current) {
                SpaceList(sidebar, Modifier.spaceOffset(motion), list, restored, gestures,
                    separateEssentials, icons, select, close, actions, newTab, reset)
            }
            val neighbor = motion?.neighbor
            if (neighbor != null) key(neighbor) {
                // A peek must never change the active Gecko session, steal focus or register drag targets.
                val preview = remember(sidebar, neighbor) { sidebar.switch(neighbor) }
                val saved = remember(neighbor) { positions.saved[neighbor] }
                val previewList = rememberLazyListState(saved?.index ?: 0, saved?.offset ?: 0)
                val page = Modifier.spaceOffset(motion, incoming = true)
                    .clearAndSetSemantics { hideFromAccessibility() }
                if (locked(neighbor)) {
                    Box(page.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Symbol(Glyph.Locked, Muted, 24.dp)
                    }
                } else {
                    SpaceList(preview, page, previewList, saved, null,
                        separateEssentials, icons, {}, {}, {}, {}, {})
                }
            }
        }
        HorizontalDivider(color = Hairline)
        LaunchedEffect(sidebar.current, spaces) {
            val index = spaces.indexOfFirst { it.id == sidebar.current }
            if (index >= 0 && strip.layoutInfo.visibleItemsInfo.none { it.index == index }) strip.scrollToItem(index)
        }
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f, fill = false).onGloballyPositioned { gestures.stripBounds = it.boundsInRoot() },
                state = strip, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                items(spaces, key = { it.id }) { space ->
                    val picked = space.id == sidebar.current
                    Box(Modifier.size(48.dp).clip(SmallCorner).background(if (picked) LocalAppearance.current.selected else Color.Transparent)
                        .dragTarget(gestures, space.id, Area.SPACE) { actions(space.id) }
                        .clickable(role = Role.Tab) { select(space.id) }
                        .semantics { selected = picked; contentDescription = space.label },
                        contentAlignment = Alignment.Center) { SpaceMark(space) }
                }
            }
            ActionIcon(Glyph.Plus, "New space", color = Muted, onClick = newSpace)
        }
    }
}

@Composable
private fun SpaceList(
    sidebar: Sidebar, modifier: Modifier, list: LazyListState, restored: SidebarPositions.Saved?,
    gestures: SidebarGestures?, separateEssentials: Boolean, icons: Map<String, Bitmap>,
    select: (String) -> Unit, close: (String) -> Unit, actions: (String) -> Unit,
    newTab: () -> Unit, reset: (String) -> Unit,
) {
    val current = sidebar.current
    val appearance = LocalAppearance.current
    val active = sidebar.active?.id
    val top = remember(sidebar.items, sidebar.current, active, separateEssentials) {
        sidebar.visibleEssentials(separateEssentials).chunked(3)
    }
    val pins = remember(sidebar.items, sidebar.current, sidebar.collapsed) { sidebar.pins() }
    val tabs = remember(sidebar.items, sidebar.current) { sidebar.normal }
    var initial by remember(current) { mutableStateOf(true) }
    LaunchedEffect(current, active, separateEssentials) {
        val resume = initial && restored != null && restored.active == active
        initial = false
        if (resume) return@LaunchedEffect
        val e = top.indexOfFirst { row -> row.any { it.id == active } }
        val n = tabs.indexOfFirst { it.id == active }
        val p = pins.indexOfFirst { it.item.id == active }
        val index = when {
            e >= 0 -> e
            n >= 0 -> top.size + pins.size + 2 + n
            p >= 0 -> top.size + 1 + p
            else -> 0
        }
        val layout = list.layoutInfo
        if (layout.visibleItemsInfo.none { it.index == index && it.offset >= 0 &&
                it.offset + it.size <= layout.viewportEndOffset }) {
            list.scrollToItem(index.coerceAtLeast(0))
        }
    }
    fun canReset(item: ZenRecord) = item.pinned && sidebar.page(item).url != item.url
    LazyColumn(modifier.fillMaxSize(), state = list, userScrollEnabled = gestures != null,
        contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp)) {
        items(top) { entries ->
            Row(Modifier.fillMaxWidth().padding(bottom = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                for (tab in entries) {
                    val picked = tab.id == active
                    val background = if (picked) appearance.selected else Tile
                    Box(Modifier.weight(1f).height(appearance.mod.tileHeight.dp).clip(SmallCorner).background(background)
                        .then(if (picked) Modifier.border(1.dp, Hairline, SmallCorner) else Modifier)
                        .dragTarget(gestures, tab.id, Area.TILE) { actions(tab.id) }
                        .clickable(role = Role.Tab) { select(tab.id) }
                        .semantics {
                            contentDescription = tab.label
                            selected = picked
                            if (canReset(tab)) customActions = listOf(CustomAccessibilityAction("Return to pinned page") {
                                reset(tab.id)
                                true
                            })
                        },
                        contentAlignment = Alignment.Center) {
                        SiteMark(tab.url, tab.icon, icons[Address.host(tab.url)], (appearance.mod.tileHeight * .42f).dp)
                    }
                }
                repeat(3 - entries.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(SmallCorner)
                .dragTarget(gestures, current, Area.HEADER)
                .clickable(role = Role.Button) { actions(sidebar.current) }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SpaceMark(sidebar.space)
                OneLine(sidebar.space.label, Modifier.weight(1f), Muted, 14.sp, FontWeight.Medium)
            }
        }
        items(pins, key = { "pin-" + it.item.id }) { row ->
            val item = row.item
            val isFolder = item.kind == "folder"
            val expanded = item.id !in sidebar.collapsed
            val picked = item.id == active
            RailRow(
                title = item.label, picked = picked, strong = isFolder, depth = row.depth,
                state = if (item.live) "Live Folder" else if (isFolder) (if (expanded) "Expanded" else "Collapsed") else null,
                click = { select(item.id) }, modifier = Modifier.dragTarget(gestures, item.id, Area.ROW) { actions(item.id) },
                reset = if (canReset(item)) ({ reset(item.id) }) else null,
            ) {
                if (item.live) Symbol(Glyph.Sync, Soft, 20.dp)
                else if (isFolder) Symbol(if (expanded) Glyph.OpenFolder else Glyph.Folder, Soft, 20.dp)
                else SiteMark(item.url, item.icon, icons[Address.host(item.url)])
            }
        }
        item {
            Column(Modifier.fillMaxWidth().dragTarget(gestures, current, Area.REGULAR)) {
                HorizontalDivider(Modifier.padding(start = 3.dp, end = 3.dp, top = 10.dp, bottom = 8.dp), color = Hairline)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(SmallCorner)
                    .clickable(role = Role.Button, onClick = newTab).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Symbol(Glyph.Plus, Muted)
                    OneLine("New Tab", color = Muted)
                }
            }
        }
        items(tabs, key = { "tab-" + it.id }) { item ->
            RailRow(
                title = item.label, picked = item.id == active, click = { select(item.id) },
                modifier = Modifier.dragTarget(gestures, item.id, Area.ROW) { actions(item.id) },
                remove = if (item.id == active && sidebar.canRemove(item.id)) ({ close(item.id) }) else null,
            ) { SiteMark(item.url, item.icon, icons[Address.host(item.url)]) }
        }
    }
}

@Composable
private fun RailRow(
    title: String, picked: Boolean, strong: Boolean = false, depth: Int = 0, state: String? = null,
    click: () -> Unit, modifier: Modifier, reset: (() -> Unit)? = null, remove: (() -> Unit)? = null, icon: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(SmallCorner)
        .background(if (picked) LocalAppearance.current.selected else Color.Transparent)
        .then(modifier).clickable(role = if (strong) Role.Button else Role.Tab, onClick = click)
        .semantics { selected = picked; if (state != null) stateDescription = state }
        .heightIn(min = 48.dp).padding(start = (10 + 16 * depth.coerceAtMost(
            if (LocalDensity.current.fontScale > 1.25f) 2 else 4)).dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp), Alignment.Center) { icon() }
        OneLine(title, Modifier.padding(start = 10.dp, end = 3.dp).weight(1f),
            size = LocalAppearance.current.mod.tabSize.sp, color = if (picked) Bright else Soft, weight = if (strong) FontWeight.Medium else FontWeight.Normal)
        if (reset != null) ActionIcon(Glyph.Reload, "Return to pinned page", color = LocalAppearance.current.accent,
            onClick = reset)
        if (remove != null) ActionIcon(Glyph.Close, "Close tab", color = Muted,
            onClick = remove)
    }
}
