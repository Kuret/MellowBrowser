package app.mellowbrowser.android

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*

internal suspend fun readJson(resolver: ContentResolver, source: Uri, limit: Int) = withContext(Dispatchers.IO) {
    require(source.scheme == ContentResolver.SCHEME_CONTENT)
    checkNotNull(resolver.openInputStream(source)).use {
        it.limited(limit).decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    }
}

internal suspend fun writeJson(resolver: ContentResolver, target: Uri, value: String, limit: Int) = withContext(Dispatchers.IO) {
    require(target.scheme == ContentResolver.SCHEME_CONTENT)
    val data = value.toByteArray()
    require(data.size in 2..limit)
    checkNotNull(resolver.openOutputStream(target, "wt")).use { it.write(data) }
}

@Composable
internal fun JsonFiles(model: BrowserModel, label: String, name: String, limit: Int,
    content: () -> String, preview: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    var pending by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        val snapshot = pending
        pending = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (snapshot == null || model.privateMode || model.recovering) {
            model.notice("Choose the file again")
            return@rememberLauncherForActivityResult
        }
        busy = true
        scope.launch {
            try {
                writeJson(resolver, uri, snapshot, limit)
                model.notice("File saved")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                model.notice("Couldn’t save this file")
            } finally { busy = false }
        }
    }
    val read = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri == null || model.privateMode || model.recovering) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                preview(readJson(resolver, uri, limit))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                model.notice("Couldn’t read this file. Check its size and format.")
            } finally { busy = false }
        }
    }
    Option("Export $label", Glyph.Down, enabled = !busy) {
        runCatching { pending = content(); save.launch(name) }.onFailure {
            pending = null
            model.notice("Couldn’t start the export")
        }
    }
    Option("Import $label", Glyph.OpenFolder, enabled = !busy) {
        runCatching { read.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
            .onFailure { model.notice("No file picker available") }
    }
}
