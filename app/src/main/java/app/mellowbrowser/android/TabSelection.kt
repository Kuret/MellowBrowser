package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.mellowbrowser.core.*

@Composable
internal fun TabSelection(model: BrowserModel, request: Panel.Bulk, close: () -> Unit) {
    val profile = model.profile
    val state = profile.sidebar
    val tabs = remember(state.items, state.current) { state.batchCandidates() }
    var selected by remember(request, state.current) { mutableStateOf(setOfNotNull(request.id)) }
    val ids = selected.intersect(tabs.map { it.id }.toSet())
    var target by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf<TabBatch?>(null) }
    var name by remember { mutableStateOf("") }
    val check = review
    val space = state.items[target]?.takeIf { it.kind == "space" }
    if (model.recovering || tabs.isEmpty()) return LaunchedEffect(Unit) { close() }
    if (check != null) {
        val n = check.selected.size
        val closing = check.target == null
        val label = if (n == 1) "1 tab" else "$n tabs"
        val action = if (closing) "Close $label" else "Move $label"
        Sheet("Review changes", { review = null }, nested = true) {
            Section(action)
            if (closing) {
                val pins = check.selected.count { it.pinned }
                if (pins > 0) Note(if (pins == 1) "This removes one pin." else "This removes $pins pins.", Danger)
                if (!check.history) Note("These tabs won’t appear in Recently closed.", Danger)
            } else {
                val folder = check.folder?.label ?: check.target?.newFolder
                Note(listOfNotNull(check.space?.label, folder).joinToString("  /  "), Bright)
                if (folder != null || check.target?.pin == true) Note("All selected tabs will be pinned.")
                Note("Each tab keeps its current cookies and sign-ins.", Muted)
            }
            if (check.synced > 0) {
                Note(if (check.mode == SyncMode.TWO_WAY) "This change also affects Zen on your other devices."
                    else "This change can reach your other devices if you enable two-way sync.", Danger)
            }
            if (profile.reviewTabs(ids, check.target) != check) {
                Note("These tabs changed. Review your selection again.", Danger)
            } else Primary(action, destructive = closing) { model.applyBatch(check) }
            Option("Back to selection", Glyph.Back) { review = null; moving = false; target = null }
            Line()
            for ((index, tab) in check.selected.withIndex()) {
                Note((if (tab.pinned) "Pinned · " else "") + check.pages[index].label, Bright)
            }
        }
    } else if (moving) {
        fun back() {
            if (space != null) target = null else moving = false
        }
        Sheet(space?.label ?: "Move to space", ::back, nested = true) {
            Option("Back", Glyph.Back, click = ::back)
            if (space == null) {
                for (destination in state.spaces) Option(destination.label, Glyph.RailRight) { target = destination.id }
            } else {
                val owner = space.id
                Option("Keep pins and tabs as they are", Glyph.Terminal, "Move to the top level of this space.") {
                    review = profile.reviewTabs(ids, TabTarget(owner))
                }
                Option("Pin to space", Glyph.Pin) { review = profile.reviewTabs(ids, TabTarget(owner, pin = true)) }
                Entry("New folder", name) { name = it }
                Option("Move into new folder", Glyph.Plus, enabled = name.isNotBlank()) {
                    review = profile.reviewTabs(ids, TabTarget(owner, newFolder = name.trim()))
                }
                for ((folder, depth) in state.switch(owner).pins(true)) {
                    if (folder.kind != "folder" || folder.live) continue
                    Option("  ".repeat(depth.coerceAtMost(6)) + folder.label, Glyph.Folder) {
                        review = profile.reviewTabs(ids, TabTarget(owner, folder.id))
                    }
                }
            }
        }
    } else Sheet("Select tabs · ${ids.size}", close, scroll = false) {
        val all = tabs.take(BATCH_LIMIT).map { it.id }.toSet()
        Row {
            Box(Modifier.weight(1f)) {
                Option(if (ids.isNotEmpty()) "Clear selection" else if (tabs.size > BATCH_LIMIT) "Select first $BATCH_LIMIT" else "Select all") {
                    selected = if (ids.isEmpty()) all else emptySet()
                }
            }
        }
        if (tabs.size > BATCH_LIMIT) Note("Choose up to $BATCH_LIMIT tabs at a time.", Muted)
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(tabs, key = { it.id }) { item ->
                val chosen = item.id in ids
                Option(state.page(item).label, if (item.pinned) Glyph.Pin else Glyph.Terminal,
                    hint = state.items[item.folder]?.label, enabled = chosen || ids.size < BATCH_LIMIT,
                    trailing = { if (chosen) Symbol(Glyph.Check, Peach, label = "Selected") }) {
                    selected = if (chosen) ids - item.id else ids + item.id
                }
            }
        }
        Line()
        Row {
            Box(Modifier.weight(1f)) { Option("Move", Glyph.Folder, enabled = ids.isNotEmpty()) { moving = true } }
            Box(Modifier.weight(1f)) {
                Option("Close tabs", Glyph.Close, color = Danger, enabled = ids.isNotEmpty()) {
                    review = profile.reviewTabs(ids, null)
                }
            }
        }
    }
}
