package app.mellowbrowser.android

import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
internal fun DownloadsSheet(model: BrowserModel, close: () -> Unit) {
    val context = LocalContext.current
    val items = model.downloads.items(model.privateMode)
    Sheet("Downloads", close) {
        if (items.isEmpty()) Note("No downloads in this session.", Muted)
        for (item in items) key(item.id) {
            val status = when (item.state) {
                TransferState.RUNNING -> item.progress(context)
                TransferState.FAILED -> "Download failed"
                TransferState.CANCELLED -> "Cancelled"
                TransferState.SAVED -> "Saved · ${item.progress(context)}"
            }
            if (item.state == TransferState.RUNNING) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp)) {
                    Column(Modifier.weight(1f)) {
                        OneLine(item.name)
                        val ratio = item.ratio
                        if (ratio == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                        else LinearProgressIndicator({ ratio }, Modifier.fillMaxWidth().padding(vertical = 6.dp))
                        Note(status, Muted)
                    }
                    ActionIcon(Glyph.Close, "Cancel download") { model.downloads.cancel(item.id) }
                }
            } else if (item.state == TransferState.SAVED) {
                Option(item.name, Glyph.Out, status) {
                    if (item.mime.equals("application/pdf", true)) {
                        model.panel = Panel.Document(item.destination)
                        return@Option
                    }
                    val open = Intent(Intent.ACTION_VIEW).setDataAndType(item.destination, item.mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    runCatching { context.startActivity(open) }.onFailure { model.notice("Couldn’t open this file") }
                }
            } else {
                Option(item.name, Glyph.Down, status, enabled = false) {}
            }
        }
        if (items.any { it.state != TransferState.RUNNING }) {
            Line()
            Option("Clear list", Glyph.Trash, "Keep saved files.") { model.downloads.clear(model.privateMode) }
        }
        DownloadNotificationSettings(model::notice)
    }
}

@Composable
private fun DownloadNotificationSettings(notice: (String) -> Unit) {
    val context = LocalContext.current
    var settings by remember(context) { mutableStateOf<Intent?>(null) }
    LifecycleResumeEffect(context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        settings = when {
            !manager.areNotificationsEnabled() -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            manager.getNotificationChannel(DownloadService.CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ->
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, DownloadService.CHANNEL)
            else -> null
        }?.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        onPauseOrDispose { }
    }
    val intent = settings ?: return
    Option("Download notifications", Glyph.Settings, "Off in Android settings") {
        runCatching { context.startActivity(intent) }.onFailure { notice("Couldn’t open notification settings") }
    }
}
