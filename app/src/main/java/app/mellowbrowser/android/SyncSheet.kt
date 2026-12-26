package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.Modifier
import app.mellowbrowser.core.*
import androidx.compose.runtime.Composable
import app.mellowbrowser.core.SyncBlocked.Reason
import java.text.DateFormat
import java.util.Date

internal const val REPOSITORY = "https://github.com/Kuret/MellowBrowser"
internal const val PRIVACY = "$REPOSITORY/blob/master/PRIVACY.md"

@Composable
internal fun SyncSheet(model: BrowserModel, close: () -> Unit) {
    val sync = model.sync
    val profile = model.profile
    val prefs = model.prefs
    Sheet("Zen Sync", close) {
        if (sync.busy) LinearProgressIndicator()
        if (!sync.connected || profile.checkpoint == null) {
            Note("First, sync your spaces in desktop Zen. Mellow Browser will import your sidebar and save a local copy of the sidebar it replaces.")
            Note("Zen Sync starts in download-only mode. Review local changes before turning on two-way sync.")
        } else {
            val last = profile.syncedAt
            if (last > 0) {
                val stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(last))
                Note("Last synced $stamp")
            }
        }
        if (sync.connected) {
            when {
                sync.suspended -> Note("Recovery mode has paused all sync.", Peach)
                prefs.syncMode == SyncMode.PAUSED -> {
                    Note("All sync is paused. Your sidebar stays on this device.", Peach)
                    if (profile.checkpoint != null) {
                        Option("Resume downloads", Glyph.Sync, enabled = !sync.busy) { sync.setMode(SyncMode.DOWNLOAD) }
                    }
                }
                prefs.syncMode == SyncMode.DOWNLOAD -> {
                    Note("Download only · Local changes to your Zen sidebar stay on this device.", Peach)
                    if (profile.checkpoint != null) {
                        Option("Review changes", Glyph.Find, "Download the latest sidebar and preview what Mellow would send.",
                            enabled = !sync.busy) {
                            model.child(Panel.SyncPreview)
                            sync.review()
                        }
                    }
                }
                else -> {
                    Note("Two-way sync · Edits and removals also apply on your other devices.", Peach)
                    Option("Switch to download only", Glyph.Sync, enabled = !sync.busy) { sync.setMode(SyncMode.DOWNLOAD) }
                }
            }
            if (!sync.suspended && prefs.syncMode != SyncMode.PAUSED) {
                Option("Pause all sync", Glyph.Clock, enabled = !sync.busy) { sync.setMode(SyncMode.PAUSED) }
            }
        }
        SwitchOption("Sync in the background", prefs.backgroundSync,
            "After the first import, sync about every 15 minutes when Mellow is closed. Android may delay sync.",
            enabled = !sync.busy && !sync.suspended && prefs.syncMode != SyncMode.PAUSED, set = sync::setBackground)
        BatteryUsageOption(prefs.backgroundSync && prefs.syncMode != SyncMode.PAUSED && !sync.suspended, model::notice)
        SwitchOption("Sync regular tabs", prefs.includeRegular,
            if (sync.connected) "Disconnect to change this setting."
            else "Turn this on in desktop Zen too. Otherwise, regular tabs stay on this device.",
            enabled = !sync.connected && !sync.busy) { model.configure(prefs.copy(includeRegular = it)) }
        val enabled = !sync.connected && !sync.busy
        Line()
        Section("Firefox Sync")
        Note("These choices are separate. Enabled collections can still upload when Zen Sync is set to download only.", Muted)
        SwitchOption("Bookmarks", prefs.syncBookmarks, "Sync new bookmarks and show saved bookmarks.", enabled) {
            model.configure(prefs.copy(syncBookmarks = it))
        }
        SwitchOption("History", prefs.syncHistory, "Sync new visits and show recent history.", enabled) {
            model.configure(prefs.copy(syncHistory = it))
        }
        SwitchOption("Tabs on other devices", prefs.syncTabs,
            "Share this device’s open tabs, including regular tabs, and see tabs from other devices.", enabled) {
            model.configure(prefs.copy(syncTabs = it))
        }
        if (sync.library.problem) {
            Note("Some Firefox data couldn’t sync. Check which items are set to sync in Firefox or Zen.", Danger)
        }
        if (sync.canDeliver) Option("Received tabs", Glyph.Down) { model.child(Panel.Received) }
        if (sync.connected && prefs.syncTabs) {
            Option("Tabs from other devices", Glyph.Terminal) { model.child(Panel.Devices) }
        }
        Line()
        sync.problem?.let { Note(it.explanation(), Danger) }
        if (sync.connected) {
            val blocked = sync.blocked
            if (blocked != null && (blocked.incoming.isNotEmpty() || blocked.outgoing.isNotEmpty())) {
                Option("Review removals", Glyph.Find) { model.child(Panel.SyncPreview) }
            }
            if (prefs.syncMode != SyncMode.PAUSED && !sync.suspended) {
                Primary(if (sync.busy) "Syncing…" else "Sync now", !sync.busy, onClick = sync::sync)
            }
            Option("Import fresh sidebar", Glyph.Sync, "Save this sidebar and start again in download-only mode.",
                enabled = !sync.busy && !sync.suspended) {
                model.panel = Panel.Confirm("Replace this sidebar with the latest copy from Zen? Any pending edits will stay in a local backup.", "Import") {
                    model.panel = Panel.Sync
                    sync.freshImport()
                }
            }
            Option("Disconnect", Glyph.Out, hint = "Keep the current sidebar on this device.", enabled = !sync.busy) {
                model.panel = Panel.Confirm("Disconnect and remove local copies of synced Firefox data? Your Zen sidebar will stay here.", "Disconnect") {
                    close()
                    sync.disconnect()
                }
            }
        } else {
            Note("Mellow Browser is independent of Mozilla and Zen. Mozilla’s sign-in page may identify this app as Firefox for Android.", Muted)
            Option("Privacy policy", Glyph.Shield) { model.open(PRIVACY) }
            Primary("Sign in with Mozilla", !sync.busy && !sync.suspended, onClick = sync::begin)
        }
        if (sync.snapshots.isNotEmpty()) {
            Line()
            Section("Local sidebar backups")
            Note("Restoring a backup pauses all sync. Cookies and browsing history stay as they are.", Muted)
            for (record in sync.snapshots) {
                val stamp = record.timestamp()
                Option(if (record.slot == 0) "Before import" else "Sidebar backup", Glyph.Clock, stamp, enabled = !sync.busy) {
                    model.panel = Panel.Confirm("Replace this sidebar with the copy saved on $stamp? Mellow will keep a copy of your current sidebar.", "Restore") {
                        model.panel = Panel.Sync
                        sync.restore(record)
                    }
                }
            }
            Option("Delete all backups", Glyph.Trash, enabled = !sync.busy) {
                model.panel = Panel.Confirm("Delete all local sidebar backups?", "Delete") {
                    model.panel = Panel.Sync
                    sync.clearCopies()
                }
            }
        }
    }
}

@Composable
internal fun SyncPreview(model: BrowserModel) {
    val sync = model.sync
    val close = { model.panel = Panel.Sync }
    val blocked = sync.blocked
    val pending = sync.pending
    Sheet("Zen Sync changes", close, scroll = false) {
        when {
            sync.busy -> LinearProgressIndicator()
            blocked != null -> {
                Note("Sync paused because many items would be removed. Check both sidebars before importing a fresh copy.", Danger)
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    changes("Removed in desktop Zen", blocked.incoming)
                    changes("Removed on this device", blocked.outgoing)
                }
            }
            pending != null -> {
                Note("Two-way sync will send these changes to Zen and keep syncing future edits and removals.")
                if (pending.added.isEmpty() && pending.edited.isEmpty() && pending.removed.isEmpty()) {
                    Note("No local changes to send.", Muted)
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    changes("Remove", pending.removed)
                    changes("Add", pending.added)
                    changes("Update", pending.edited)
                }
                Primary("Turn on two-way sync") {
                    sync.setMode(SyncMode.TWO_WAY)
                    close()
                }
                Option("Keep download only", click = close)
            }
            else -> Note("Preview unavailable. Go back to Zen Sync and try again.", Danger)
        }
    }
}

private fun LazyListScope.changes(label: String, records: List<ZenRecord>) {
    if (records.isEmpty()) return
    item { Section("$label · ${records.size}") }
    items(records) { record ->
        Note(record.label.ifBlank { record.kind.replaceFirstChar { it.uppercase() } }.take(200))
    }
}

internal fun Reason.explanation() = when (this) {
    Reason.SETUP -> "No synced Zen sidebar found. Turn on Spaces in desktop Zen, sync there, then try again."
    Reason.VERSION -> "This version of Zen Sync is unsupported. Check for an update to Mellow Browser."
    Reason.RESET -> "The Mozilla account or synced sidebar changed. Check your account before importing a fresh copy."
    Reason.DELETIONS -> "Sync paused because many items would be removed. Check your desktop sidebar before syncing again."
    Reason.PARENT -> "A space or folder was removed on another device. Move the affected tabs and folders before syncing."
    Reason.DAMAGED -> "Mellow Browser couldn’t read or verify the sync data. Try syncing from desktop Zen first."
    Reason.RACE -> "The sidebar changed during sync. Try again."
    Reason.BACKOFF -> "Mozilla asked us to wait. Try again later."
    Reason.AUTH -> "Mozilla couldn’t authorize this session. Try signing in again."
    Reason.STORAGE -> "Couldn’t save your sidebar on this device. Check available storage before syncing again."
    Reason.NETWORK -> "Couldn’t reach the sync service. Check your connection and try again."
}
