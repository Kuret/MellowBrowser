package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*

@Composable
internal fun TabArchiveSheet(model: BrowserModel, close: () -> Unit) {
    val items = model.profile.archived
    val prefs = model.prefs
    var choose by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val filtered = remember(items, query) { items.filter {
        it.entry.page.label.contains(query, true) || it.entry.page.url.contains(query, true)
    } }
    Sheet("Archived tabs", close, scroll = false) {
        LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
            item {
                val status = when {
                    prefs.archiveDays == 0 -> "Off"
                    !prefs.archiveLocalTabs -> "Paused"
                    prefs.archiveDays == 1 -> "After 1 day"
                    else -> "After ${prefs.archiveDays} days"
                }
                Option("Auto-archive", Glyph.Clock, status) { choose = !choose }
                if (choose) {
                    Note("Archive unused local tabs when you return to Mellow. Pins, open panes, temporary tabs and pages with unfinished forms stay open.", Muted)
                    if (!prefs.rememberHistory || prefs.includeRegular || prefs.syncTabs) {
                        Note("Auto-archive needs local history and pauses while regular tabs sync.", Peach)
                    }
                    for (days in listOf(0) + archiveIntervals) {
                        val label = when (days) { 0 -> "Off"; 1 -> "After 1 day"; else -> "After $days days" }
                        ChoiceLine(label, prefs.archiveDays == days) {
                            model.configure(model.prefs.copy(archiveDays = days))
                            choose = false
                        }
                    }
                }
                Line()
                if (items.isEmpty()) Note("Hold a regular tab in the sidebar and choose Archive tab.", Muted)
                else {
                    if (items.size >= ARCHIVE_LIMIT) Note("Archive full. Restore or remove a tab to make room.", Peach)
                    Entry("Search archived tabs", query) { query = it }
                    if (filtered.isEmpty()) Note("No matching tabs", Muted)
                }
            }
            items(filtered, key = { it.entry.tab.id }) { item ->
                val page = item.entry.page
                val space = model.sidebar.items[item.entry.owner]?.label ?: "Choose a space"
                Option(page.label, Glyph.Reload, "$space · ${Address.host(page.url)}", trailing = {
                    ActionIcon(Glyph.Trash, "Remove from archive") { model.forgetArchived(item) }
                }) { model.restoreArchived(item) }
            }
        }
    }
}
