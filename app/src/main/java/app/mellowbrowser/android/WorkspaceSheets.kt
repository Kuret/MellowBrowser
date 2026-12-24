package app.mellowbrowser.android

import android.content.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*

internal fun ZenRecord.shelf() = when {
    essential -> Shelf.ESSENTIAL
    pinned -> Shelf.PINNED
    else -> Shelf.TAB
}

internal fun containerOptions(sidebar: Sidebar): Map<String, String> = buildMap {
    put("builtin-1", "Personal")
    put("builtin-2", "Work")
    put("builtin-3", "Banking")
    put("builtin-4", "Shopping")
    sidebar.items.values.filter { it.kind == "container" }.forEach { put(it.id, it.label) }
}

@Composable
internal fun SpaceEditor(model: BrowserModel, id: String?, close: () -> Unit) {
    val existing = id?.let { model.sidebar.items[it] }
    var name by remember { mutableStateOf(existing?.label.orEmpty()) }
    var icon by remember { mutableStateOf(existing?.icon.orEmpty()) }
    var container by remember { mutableStateOf(existing?.container) }
    var expanded by remember { mutableStateOf(false) }
    val options = remember(model.sidebar.items) { containerOptions(model.sidebar) }
    fun save() {
        if (name.isBlank()) return
        model.change(if (id == null) model.sidebar.createSpace(name, icon, container)
            else model.sidebar.editSpace(id, name, icon, container))
        close()
    }
    Sheet(if (id == null) "New space" else "Edit space", close) {
        Entry("Space name", name, focus = true, done = ::save) { name = it }
        Entry("Emoji", icon, limit = 12) { icon = it }
        Option("Container", Glyph.Grid, hint = options[container] ?: container ?: "Default",
            trailing = { Symbol(if (expanded) Glyph.Down else Glyph.Chevron, Muted) }) { expanded = !expanded }
        if (expanded) {
            ChoiceLine("Default", container == null) { container = null; expanded = false }
            for ((guid, label) in options) {
                ChoiceLine(label, container == guid) { container = guid; expanded = false }
            }
        }
        Note("New tabs use this container’s cookies. Existing tabs keep their own.", Muted)
        Primary(if (id == null) "Create space" else "Save", name.isNotBlank(), onClick = ::save)
    }
}

@Composable
internal fun LabelEditor(model: BrowserModel, edit: Panel.Label, close: () -> Unit) {
    val item = edit.id?.let { model.sidebar.items[it] }
    var name by remember { mutableStateOf(item?.label.orEmpty()) }
    val enabled = item?.isTab == true || name.isNotBlank()
    fun save() {
        if (!enabled) return
        val state = model.sidebar
        model.change(if (edit.id != null) state.rename(edit.id, name) else state.addFolder(name, edit.parent))
        close()
    }
    Sheet(if (edit.id == null) "New folder" else "Rename", close) {
        Entry("Name", name, focus = true, done = ::save) { name = it }
        if (item?.isTab == true) Note("Leave blank to use the page title.", Muted)
        Primary(if (edit.id == null) "Create folder" else "Save", enabled, onClick = ::save)
    }
}

@Composable
internal fun MoveSheet(model: BrowserModel, request: Panel.Move, close: () -> Unit) {
    val item = model.sidebar.items[request.id]
    val state = model.sidebar
    if (item == null) {
        LaunchedEffect(Unit) { close() }
        return
    }
    if (item.kind == "folder") {
        Sheet(if (request.toFolder) "Move to folder" else "Move to space", close) {
            val candidates = if (request.toFolder) listOf(state.space) + state.pins(true).map { it.item }
                .filter { it.kind == "folder" } else state.spaces
            for (target in candidates) {
                val drop = Drop(item.id, target.id, Placement.INSIDE)
                if (state.drop(drop) == state) continue
                Option(if (target == state.space && request.toFolder) "Top level" else target.label,
                    if (target.kind == "space") Glyph.RailRight else Glyph.Folder) {
                    model.drop(drop)
                    close()
                }
            }
        }
        return
    }
    Sheet(if (request.toFolder) "Move to folder" else "Move to space", close) {
        if (request.toFolder) {
            Option("Pinned tabs", Glyph.Pin) { model.move(item.id, Shelf.PINNED) }
            for ((folder, depth) in state.pins(includeCollapsed = true)) {
                if (folder.kind != "folder" || folder.live) continue
                Box(Modifier.padding(start = (depth.coerceAtMost(5) * 14).dp)) {
                    Option(folder.label, Glyph.Folder) { model.move(item.id, Shelf.PINNED, folder = folder.id) }
                }
            }
        } else {
            for (space in state.spaces) {
                Option(space.label, leading = { SpaceMark(space) }) { model.move(item.id, item.shelf(), space.id) }
            }
            Note("The tab keeps its current container.", Muted)
        }
    }
}

@Composable
internal fun WorkspaceActions(model: BrowserModel, id: String, close: () -> Unit) {
    val state = model.sidebar
    val item = state.items[id]
    if (item == null) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val split = state.isSplitMember(id)
    val canDelete = state.canRemove(id)
    Sheet(item.label, close) {
        when (item.kind) {
            "space" -> {
                if (!model.privateMode) Option("Space preferences", Glyph.Settings) { model.panel = Panel.Defaults(id) }
                if (!model.privateMode) Option("Appearance", Glyph.Grid) { model.panel = Panel.Appearance(id) }
                if (!model.recovering && id == state.current && state.batchCandidates().isNotEmpty()) {
                    Option("Select tabs", Glyph.Check) { model.panel = Panel.Bulk() }
                }
                if (!model.privateMode && !model.recovering) {
                    Option("Space locks", Glyph.Locked) { model.panel = Panel.Locks }
                }
                Option("Edit space", Glyph.Edit) { model.panel = Panel.Space(id) }
                Option("New folder", Glyph.Folder) {
                    model.change(state.switch(id))
                    model.panel = Panel.Label()
                }
                Option("New space", Glyph.Plus) { model.panel = Panel.Space() }
                if (!model.privateMode) Option("Zen Sync", Glyph.Sync) { model.panel = Panel.Sync }
            }
            "folder" -> {
                if (item.live) Option("Open Live Folder", Glyph.Sync) { model.panel = Panel.LiveFolder(id) }
                else {
                    Option("Rename folder", Glyph.Edit) { model.panel = Panel.Label(id) }
                    Option("New subfolder", Glyph.Folder) { model.panel = Panel.Label(parent = item.id) }
                    Option("Move to folder", Glyph.Folder) { model.panel = Panel.Move(id, toFolder = true) }
                    if (state.spaces.size > 1) Option("Move to space", Glyph.RailRight) { model.panel = Panel.Move(id) }
                }
            }
            "tab" -> {
                Note(Address.host(state.page(item).url).ifBlank { "Desktop tab" }, Muted)
                if (model.panes.canAdd && model.panes.view?.tabs?.contains(id) == false && state.canDisplay(id)) {
                    Option("Add to split view", Glyph.Grid) { model.panes.add(id) }
                }
                if (item.pinned && state.page(item).url != item.url) {
                    Option("Return to pinned page", Glyph.Reload) {
                        model.resetPin(id)
                    }
                }
                if (!split) {
                    if (!model.recovering && !item.essential && state.batchCandidates().any { it.id == id }) {
                        Option("Select tabs", Glyph.Check) { model.panel = Panel.Bulk(id) }
                    }
                    if (!model.privateMode && !model.recovering && model.profile.canArchive(id)) {
                        Option("Archive tab", Glyph.Folder) { model.archiveTab(id) }
                    }
                    if (!item.pinned || item.essential) {
                        Option("Pin to space", Glyph.Pin) { model.move(id, Shelf.PINNED) }
                    }
                    if (!item.essential) {
                        Option("Add to Essentials", Glyph.Grid) { model.move(id, Shelf.ESSENTIAL) }
                    }
                    if (item.pinned) {
                        Option("Unpin", Glyph.Terminal) { model.move(id, Shelf.TAB) }
                        Option("Rename", Glyph.Edit) { model.panel = Panel.Label(id) }
                    }
                    if (state.pins(true).any { it.item.kind == "folder" && !it.item.live }) {
                        Option("Move to folder", Glyph.Folder) { model.panel = Panel.Move(id, toFolder = true) }
                    }
                    if (!item.essential && state.spaces.size > 1) {
                        Option("Move to space", Glyph.RailRight) { model.panel = Panel.Move(id) }
                    }
                } else Option("Manage split", Glyph.Grid) {
                    model.select(id)
                    model.panel = Panel.Split
                }
                val url = Address.web(state.page(item).url)
                if (url != null) {
                    Option("Open in new tab", Glyph.Plus) { model.open(url) }
                    if (model.canSendTab(id)) Option("Send tab to device", Glyph.Share) { model.panel = Panel.Send(id, state.page(item)) }
                    LinkActions(url, close)
                }
            }
        }
        if (!split && !item.live) {
            val earlier = state.reorder(id, -1)
            val later = state.reorder(id, 1)
            if (earlier !== state || later !== state) {
                Line()
                Row(Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) {
                        Option("Earlier", Glyph.Up, enabled = earlier !== state) { model.applyMove(earlier); close() }
                    }
                    Box(Modifier.weight(1f)) {
                        Option("Later", Glyph.Down, enabled = later !== state) { model.applyMove(later); close() }
                    }
                }
            }
        }
        if (canDelete) {
            Line()
            Option(if (item.regular) "Close tab" else "Remove", Glyph.Trash, color = Danger) { model.remove(id) }
        } else if (item.kind == "folder" && !item.live) Note("Empty the folder before removing it.", Muted)
    }
}

/** A URL can contain a sign-in code even outside a private tab. */
internal fun linkClip(url: String) = ClipData.newPlainText("Link", url).apply {
    description.extras = android.os.PersistableBundle().apply {
        // ClipDescription.EXTRA_IS_SENSITIVE has a public constant from API 33.
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
}

@Composable
internal fun LinkActions(url: String, close: () -> Unit) {
    val context = LocalContext.current
    Option("Copy link", Glyph.Copy) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(linkClip(url))
        close()
    }
    Option("Share", Glyph.Share) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
        context.startActivity(Intent.createChooser(intent, null))
        close()
    }
}

@Composable
internal fun LinkSheet(model: BrowserModel, url: String, close: () -> Unit) {
    Sheet(Address.host(url), close) {
        Option("Open in Glance", Glyph.Out) { model.glances.show(url) }
        Option("Open in new tab", Glyph.Plus) { model.open(url) }
        Option("Open in background", Glyph.Terminal) { model.open(url, background = true) }
        if (!model.privateMode) Option("Open in app", Glyph.Out) {
            close()
            model.links.manual(url, model.pool.active?.persist == true)
        }
        if (!model.privateMode) Option("Open in temporary container", Glyph.Clock) {
            model.open(url, storage = StorageOnce.TEMPORARY)
        }
        if (!model.privateMode) Option("Open in private tab", Glyph.Locked) { model.privateTabs(url = url) }
        if (!model.privateMode) Option("Choose destination", Glyph.Grid) { model.panel = Panel.PickSpace(url) }
        LinkActions(url, close)
    }
}
