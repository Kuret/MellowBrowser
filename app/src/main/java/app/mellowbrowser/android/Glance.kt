package app.mellowbrowser.android

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.*

internal class Glances(private val model: BrowserModel) {
    private val queue = ArrayDeque<String>()
    private var parkedRegularLinks = emptyList<String>()
    private var returnToSource = false
    val current get() = model.pool.preview
    var pending by mutableIntStateOf(0)
        private set

    fun show(url: String, external: Boolean = false) {
        val safe = Address.web(url) ?: return
        if (!model.ready || model.recovering) return
        if (model.shielded) return model.locks.request { show(safe, external) }
        if (current != null) {
            if (queue.size >= 24) {
                model.notice("Close a preview before opening more links.")
                return
            }
            queue.addLast(safe)
            pending = queue.size
            return
        }
        model.dismiss()
        returnToSource = external
        model.pool.preview(safe)
    }

    /** True when closing the last external preview should return to the source app. */
    fun close(expected: LiveTab): Boolean {
        if (current !== expected) return false
        val next = queue.removeFirstOrNull()
        pending = queue.size
        if (next == null) model.pool.closePreview() else model.pool.preview(next)
        return next == null && returnToSource && model.prefs.glance.returnToSource
    }

    fun openPrivate(expected: LiveTab) {
        if (current !== expected || model.privateMode || model.shielded) return
        val url = Address.web(expected.page.url) ?: return
        // Switching windows closes the isolated preview. Only its current address crosses over.
        model.privateTabs(url = url)
    }

    /** Keep unopened links in the regular window. Never replay a private link on return. */
    fun windowChanged() {
        val waiting = if (model.privateMode) queue.toList() else parkedRegularLinks
        clear()
        if (model.privateMode) parkedRegularLinks = waiting
        else if (!model.shielded) waiting.forEach { show(it) }
    }

    fun clear() {
        parkedRegularLinks = emptyList()
        queue.clear()
        pending = 0
        returnToSource = false
        model.pool.closePreview()
    }

    /** Never transfer a preview's Gecko session or cookies to another container. */
    fun promote(expected: LiveTab, owner: String, folder: String? = null, action: GlanceAction = GlanceAction.TAB): String? {
        if (current !== expected) return null
        if (model.locked(owner)) {
            model.locks.request { promote(expected, owner, folder, action) }
            return null
        }
        val before = model.sidebar
        if (before.items[owner]?.kind != "space") return null
        if (folder != null && before.items[folder]?.let {
            it.kind == "folder" && !it.live && it.space == owner
        } != true) return null
        val url = Address.web(expected.page.url) ?: return null
        val opened = before.open(url, owner)
        val id = opened.active?.id ?: return null
        val next = if (folder != null || action == GlanceAction.PIN) opened.move(id, Shelf.PINNED, owner, folder) else opened
        if (next.items[id]?.folder != folder) return null
        returnToSource = false
        close(expected)
        model.openInSidebar(next, StorageOnce.DEFAULT, action == GlanceAction.BACKGROUND)
        return id
    }
}

@Composable
internal fun GlanceCard(model: BrowserModel, tab: LiveTab) {
    val activity = LocalActivity.current
    val glances = model.glances
    val options = model.prefs.glance
    val keyboard = LocalSoftwareKeyboardController.current
    val ime = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var travel by remember(tab) { mutableFloatStateOf(0f) }
    var choose by remember(tab) { mutableStateOf(false) }
    var folderSpace by remember(tab) { mutableStateOf<String?>(null) }
    fun close() {
        keyboard?.hide()
        if (glances.close(tab)) activity?.moveTaskToBack(true)
    }
    fun back() {
        when {
            ime -> keyboard?.hide()
            folderSpace != null -> folderSpace = null
            choose -> choose = false
            tab.back -> tab.session.goBack()
            else -> close()
        }
    }
    BackHandler { back() }
    val split = model.panes.canAdd
    val dragging = model.panes.dragging == tab.id
    BoxWithConstraints(Modifier.fillMaxSize().imePadding().alpha(if (dragging) .28f else 1f), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(.58f))
            .clickable(interactionSource = null, indication = null, onClickLabel = if (options.tapOutside) "Dismiss preview" else null) {
                if (options.tapOutside) close() else keyboard?.hide()
            })
        val side = if (maxWidth < 480.dp) 12.dp else 32.dp
        Surface(Modifier.padding(horizontal = side).widthIn(max = 720.dp).fillMaxWidth()
            .offset { IntOffset(0, if (model.prefs.reduceMotion) 0 else travel.toInt()) }
            .fillMaxHeight(if (maxHeight > 500.dp) .86f else .94f),
            shape = RoundedCornerShape(20.dp), color = LocalAppearance.current.surface,
            border = BorderStroke(1.dp, Hairline), shadowElevation = 18.dp) {
            Column {
                val left = model.prefs.mod.controlsLeft
                Row(Modifier.fillMaxWidth().padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (left) ActionIcon(Glyph.Close, "Close Glance", onClick = ::close)
                    if (tab.back || choose) ActionIcon(Glyph.Back, "Back", onClick = ::back)
                    if (split) Symbol(Glyph.Grip, Soft, 18.dp)
                    val dismissDown = options.swipeDown && !choose
                    Column(Modifier.weight(1f).then(if (split && !choose) Modifier.dragPane(
                        model.panes, tab.id, if (dismissDown) ::close else null,
                    ) else Modifier)
                        .pointerInput(tab, split, dismissDown) {
                            if (split || !dismissDown) return@pointerInput
                            detectVerticalDragGestures(
                                onDragCancel = { travel = 0f },
                                onDragEnd = {
                                    if (travel > 68.dp.toPx()) close()
                                    travel = 0f
                                },
                            ) { _, dy -> travel = (travel + dy).coerceIn(0f, 130.dp.toPx()) }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)) {
                        OneLine(if (glances.pending > 0) "Glance · ${glances.pending} more" else "Glance",
                            color = LocalAppearance.current.accent, size = 12.sp)
                        Text(Address.host(tab.page.url), color = Bright, fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.StartEllipsis)
                    }
                    if (split && !choose) ActionIcon(Glyph.Grid, "Add preview to split view") { model.panes.promote(tab) }
                    if (!choose) ActionIcon(if (tab.secure) Glyph.Locked else Glyph.Globe,
                        "View link and destinations", color = Muted) { choose = true }
                    if (!left) ActionIcon(Glyph.Close, "Close Glance", onClick = ::close)
                }
                HorizontalDivider(color = Hairline)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (choose) {
                        val state = model.publicSidebar
                        val chosen = state.items[folderSpace]?.takeIf { it.kind == "space" }
                        LazyColumn(contentPadding = PaddingValues(8.dp)) {
                            item {
                                Note(tab.page.url, Bright)
                                Note("Open a new tab in a space or pin it in a folder. The page will reload in that space’s container.", Muted)
                                Line()
                            }
                            if (chosen == null) {
                                items(state.spaces, key = { it.id }) { space ->
                                    Option(space.label, leading = { SpaceMark(space) }, trailing = {
                                        ActionIcon(Glyph.Folder, "Folders in ${space.label}") { folderSpace = space.id }
                                    }) { glances.promote(tab, space.id) }
                                }
                            } else {
                                val folders = state.switch(chosen.id).pins(true).filter {
                                    it.item.kind == "folder" && !it.item.live
                                }
                                item {
                                    Option("Open in ${chosen.label}", Glyph.Plus) { glances.promote(tab, chosen.id) }
                                    Section(if (folders.isEmpty()) "No folders in this space" else "Pin to folder")
                                }
                                items(folders, key = { it.item.id }) { folder ->
                                    Box(Modifier.padding(start = (14 * folder.depth.coerceAtMost(5)).dp)) {
                                        Option(folder.item.label, Glyph.Folder) {
                                            glances.promote(tab, chosen.id, folder.item.id)
                                        }
                                    }
                                }
                            }
                        }
                    } else if (tab.failed) {
                        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                            Note("Couldn’t load the preview.")
                            Primary("Try again") { model.pool.retry(tab) }
                        }
                    } else {
                        RefreshablePage(tab, autofill = false, reduceMotion = model.prefs.reduceMotion)
                        if (tab.progress < 100) LinearProgressIndicator({ tab.progress / 100f }, Modifier.fillMaxWidth())
                    }
                }
                if (!choose) {
                    GlanceActions(options.action,
                        promote = {
                            keyboard?.hide()
                            glances.promote(tab, model.sidebar.current, action = options.action)
                        },
                        choose = { keyboard?.hide(); choose = true },
                        openPrivate = if (model.privateMode) null else ({
                            keyboard?.hide()
                            glances.openPrivate(tab)
                        }),
                    )
                }
            }
        }
    }
}

@Composable
internal fun GlanceActions(
    action: GlanceAction, promote: () -> Unit, choose: () -> Unit, openPrivate: (() -> Unit)?,
) {
    val label = when (action) {
        GlanceAction.TAB -> "New Tab"
        GlanceAction.PIN -> "Pin tab"
        GlanceAction.BACKGROUND -> "Background tab"
    }
    val icon = if (action == GlanceAction.PIN) Glyph.Pin else Glyph.Plus
    HorizontalDivider(color = Hairline)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(4.dp)) {
        val available = maxWidth / LocalDensity.current.fontScale
        val rowWidth = when {
            openPrivate == null -> 210.dp
            action == GlanceAction.BACKGROUND -> 310.dp
            else -> 280.dp
        }
        if (available < rowWidth) {
            Column {
                Option(label, icon, click = promote)
                Option("Open in…", Glyph.Grid, click = choose)
                if (openPrivate != null) Option("Open in private tab", Glyph.Locked, click = openPrivate)
            }
        } else {
            val compact = available < if (openPrivate == null) 310.dp else 540.dp
            val quickWidth = if (action == GlanceAction.BACKGROUND || openPrivate == null) 1f else .85f
            Row(Modifier.fillMaxWidth()) {
                GlanceButton(label, icon, compact, Modifier.weight(quickWidth), promote)
                GlanceButton("Open in…", Glyph.Grid, compact, Modifier.weight(if (openPrivate == null) 1f else .7f), choose)
                if (openPrivate != null) {
                    GlanceButton("Open in private tab", Glyph.Locked, compact, Modifier.weight(1.3f), openPrivate)
                }
            }
        }
    }
}

@Composable
private fun GlanceButton(label: String, icon: Glyph, compact: Boolean, modifier: Modifier, click: () -> Unit) {
    if (!compact) {
        Box(modifier) { Option(label, icon, click = click) }
        return
    }
    Column(modifier.heightIn(min = 48.dp).clip(SmallCorner).clickable(role = Role.Button, onClick = click)
        .padding(horizontal = 3.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        Symbol(icon, Soft, 19.dp)
        Text(label, color = Bright, fontSize = 13.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
    }
}
