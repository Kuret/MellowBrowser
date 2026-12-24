package app.mellowbrowser.android

import androidx.compose.material3.LinearProgressIndicator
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
            Note("After that, edits and removals sync both ways through your Mozilla account.")
        } else {
            val last = profile.syncedAt
            if (last > 0) {
                val stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(last))
                Note("Last synced $stamp")
            }
            Note("Spaces, Essentials, folders and pins sync while Mellow Browser is open.", Muted)
        }
        SwitchOption("Sync regular tabs", prefs.includeRegular,
            if (sync.connected) "Disconnect to change this setting."
            else "Turn this on in desktop Zen too. Otherwise, regular tabs stay on this device.",
            enabled = !sync.connected && !sync.busy) { model.configure(prefs.copy(includeRegular = it)) }
        val enabled = !sync.connected && !sync.busy
        Line()
        Section("Firefox Sync")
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
        if (sync.connected && prefs.syncTabs) {
            Option("Tabs from other devices", Glyph.Terminal) { model.panel = Panel.Devices }
        }
        Line()
        sync.problem?.let {
            Note(when (it) {
                Reason.SETUP -> "No synced Zen sidebar found. Turn on Spaces in desktop Zen, sync there, then try again."
                Reason.VERSION -> "This version of Zen Sync is unsupported. Check for an update to Mellow Browser."
                Reason.RESET -> "The Mozilla account or synced sidebar changed. Disconnect and sign in again to import a fresh copy."
                Reason.DELETIONS -> "Sync paused because many items would be removed. Check your desktop sidebar before syncing again."
                Reason.PARENT -> "A space or folder was removed on another device. Move the affected tabs and folders before syncing."
                Reason.DAMAGED -> "Mellow Browser couldn’t read or verify the sync data. Try syncing from desktop Zen first."
                Reason.RACE -> "The sidebar changed during sync. Try again."
                Reason.BACKOFF -> "Mozilla asked us to wait. Try again later."
                Reason.AUTH -> "Mozilla couldn’t authorize this session. Try signing in again."
                Reason.NETWORK -> "Couldn’t reach the sync service. Check your connection and try again."
            }, Danger)
        }
        if (sync.connected) {
            Primary(if (sync.busy) "Syncing…" else "Sync now", !sync.busy, onClick = sync::sync)
            Option("Disconnect", Glyph.Out, hint = "Keep the current sidebar on this device.", enabled = !sync.busy) {
                model.panel = Panel.Confirm("Disconnect and remove local copies of synced Firefox data? Your Zen sidebar will stay here.", "Disconnect") {
                    close()
                    sync.disconnect()
                }
            }
        } else {
            Note("Mellow Browser is independent of Mozilla and Zen. Mozilla’s sign-in page may identify this app as Firefox for Android.", Muted)
            Option("Privacy policy", Glyph.Shield) { model.open(PRIVACY) }
            Primary("Sign in with Mozilla", !sync.busy, onClick = sync::begin)
        }
        if (sync.hasBackup) {
            Option("Restore previous sidebar", Glyph.Clock, enabled = !sync.busy) {
                model.panel = Panel.Confirm("Disconnect and replace this sidebar with the copy saved before your last import?", "Restore") {
                    close()
                    sync.disconnect(restore = true)
                }
            }
        }
    }
}
