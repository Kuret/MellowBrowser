package app.mellowbrowser.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

internal enum class StartupIssue { LOCKS, PROFILE, RESTORE }

internal fun Snapshot.timestamp(): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(at))

@Composable
internal fun StartupRecovery(issue: StartupIssue, backups: List<Snapshot>, open: (Snapshot?) -> Unit) {
    var selection by remember(issue, backups) { mutableStateOf<Snapshot?>(null) }
    val backup = selection
    BackHandler(enabled = backup != null) { selection = null }
    Box(Modifier.fillMaxSize().background(Ink).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        key(backup) {
            Column(Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (backup == null) {
                    Section("Profile recovery")
                    Note(when (issue) {
                        StartupIssue.LOCKS -> "Mellow couldn’t read your space locks. To protect your tabs, Mellow will keep the profile closed until it can read them."
                        StartupIssue.PROFILE -> "Mellow couldn’t open your encrypted profile. Check the available storage on this device and try again."
                        StartupIssue.RESTORE -> "Mellow couldn’t restore that backup. Try opening the profile again or choose another backup."
                    }, Danger)
                    Primary("Try again") { open(null) }
                    if (issue != StartupIssue.LOCKS && backups.isNotEmpty()) {
                        Line()
                        Section("Local sidebar backups")
                        Note("If the profile still won’t open, you can replace it with a sidebar backup.")
                        backups.forEach { copy ->
                            Option(if (copy.slot == 0) "Before import" else "Sidebar backup", Glyph.Clock, copy.timestamp()) {
                                selection = copy
                            }
                        }
                    }
                } else {
                    Section("Replace the unreadable profile?")
                    Note("Mellow will try to open your profile once more. If it still won’t open, Mellow will restore only the spaces, folders and tabs saved on ${backup.timestamp()}.")
                    Note("You’ll lose local history, bookmarks, archived tabs and settings, including temporary container rules. Existing cookies and space locks stay on this device.", Danger)
                    Note("Sync stays off. No tabs will open automatically.")
                    Primary("Replace profile", destructive = true) { open(backup) }
                    Option("Cancel") { selection = null }
                }
            }
        }
    }
}
