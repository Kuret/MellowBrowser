package app.mellowbrowser.android

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.*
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
internal fun JsonFiles(model: BrowserModel, label: String, name: String, limit: Int, content: () -> String) {
    val picker = (androidx.activity.compose.LocalActivity.current as? MainActivity)?.picker ?: return
    val owner = model.panel ?: return
    val ready = model.documents.request == null
    Option("Export $label", Glyph.Down, enabled = ready) {
        runCatching { picker.pick(DocumentRequest.Settings(owner, limit, name, content())) }
            .onFailure { model.notice("Couldn’t start the export") }
    }
    Option("Import $label", Glyph.OpenFolder, enabled = ready) {
        picker.pick(DocumentRequest.Settings(owner, limit, name, null))
    }
}
