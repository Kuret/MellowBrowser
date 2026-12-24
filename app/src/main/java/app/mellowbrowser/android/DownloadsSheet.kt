package app.mellowbrowser.android

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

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
    }
}
