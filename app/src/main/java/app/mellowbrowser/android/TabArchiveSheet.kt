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
    var query by remember { mutableStateOf("") }
    val filtered = remember(items, query) { items.filter {
        it.entry.page.label.contains(query, true) || it.entry.page.url.contains(query, true)
    } }
    Sheet("Archived tabs", close, scroll = false) {
        LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
            item {
                AutoArchiveLink(model)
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

@Composable
internal fun AutoArchiveLink(model: BrowserModel) {
    val prefs = model.prefs
    val status = when {
        prefs.archiveDays == 0 -> "Off"
        !prefs.archiveLocalTabs -> "Paused"
        else -> archiveLabel(prefs.archiveDays)
    }
    Option("Auto-archive", Glyph.Clock, status, trailing = { Symbol(Glyph.Chevron, Muted) }) {
        model.child(Panel.SettingsPage(SettingsSection.ARCHIVE))
    }
}

private fun archiveLabel(days: Int) = when (days) {
    0 -> "Off"
    1 -> "After 1 day"
    else -> "After $days days"
}

@Composable
internal fun AutoArchiveChoices(model: BrowserModel, close: () -> Unit) {
    val prefs = model.prefs
    Note("Archive unused tabs on this device when you return to Mellow. Pins, open panes, temporary tabs and pages with unfinished forms stay open.", Muted)
    if (!prefs.rememberHistory || prefs.includeRegular || prefs.syncTabs) {
        Note("Auto-archive needs Remember history. It pauses when Sync regular tabs or Tabs on other devices is on.", Peach)
    }
    for (days in listOf(0) + archiveIntervals) {
        ChoiceLine(archiveLabel(days), prefs.archiveDays == days) {
            model.configure(model.prefs.copy(archiveDays = days))
            close()
        }
    }
}
