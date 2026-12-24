package app.mellowbrowser.android

import android.app.Activity
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.runtime.*
import app.mellowbrowser.core.MellowMod
import kotlinx.coroutines.*
import org.mozilla.geckoview.WebResponse

internal sealed interface DocumentRequest {
    class Download(val response: WebResponse) : DocumentRequest
    class Settings(val sheet: Panel, val limit: Int, val name: String, val text: String?) : DocumentRequest
}

/** Keep the operation in the ViewModel while a platform file picker covers a locked space. */
internal class PendingDocument(private val model: BrowserModel, private val scope: CoroutineScope) {
    var request by mutableStateOf<DocumentRequest?>(null)
        private set

    fun begin(value: DocumentRequest): Boolean {
        if (request != null || model.shielded) return false
        when (value) {
            is DocumentRequest.Download -> if (value.response !== model.file) return false
            is DocumentRequest.Settings -> if (model.recovering || model.privateMode || value.sheet !== model.panel) return false
        }
        request = value
        return true
    }

    fun finish(destination: Uri?) {
        val current = request ?: return
        val uri = destination?.takeIf { it.scheme == "content" }
        if (current is DocumentRequest.Download) {
            request = null
            if (current.response === model.file) model.saveDownload(uri)
            return
        }
        current as DocumentRequest.Settings
        if (uri == null || model.privateMode || model.recovering || model.panel !== current.sheet) {
            request = null
            return
        }
        val resolver = model.getApplication<MellowBrowser>().contentResolver
        scope.launch {
            try {
                if (current.text != null) {
                    writeJson(resolver, uri, current.text, current.limit)
                    model.notice("File saved")
                    return@launch
                }
                val input = readJson(resolver, uri, current.limit)
                if (model.privateMode || model.recovering || model.panel !== current.sheet) return@launch
                when (val owner = current.sheet) {
                    is Panel.Transfer -> model.previewSettings(input)
                    is Panel.Appearance -> {
                        val preset = MellowMod.parse(input)
                        if (preset == null) model.notice("This preset is invalid or unsupported.")
                        else {
                            owner.imported = preset
                            model.notice("Preview ready. Review it before applying.")
                        }
                    }
                    else -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                model.notice(if (current.text != null) "Couldn’t save this file"
                    else "Couldn’t read this file. Check its size and format.")
            } finally { request = null }
        }
    }
}

/** Register once per activity so removing a protected sheet cannot drop or misroute the result. */
internal class DocumentPicker(private val activity: MainActivity) {
    private val launch = activity.registerForActivityResult(StartActivityForResult()) { result ->
        activity.model.documents.finish(result.data?.data?.takeIf { result.resultCode == Activity.RESULT_OK })
    }

    fun pick(request: DocumentRequest) {
        val model = activity.model
        if (!model.documents.begin(request)) return
        try {
            val intent = when (request) {
                is DocumentRequest.Download -> CreateDocument(request.response.mime).createIntent(activity, request.response.filename)
                is DocumentRequest.Settings -> if (request.text != null) CreateDocument("application/json").createIntent(activity, request.name)
                    else OpenDocument().createIntent(activity, arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
            launch.launch(intent)
        } catch (_: RuntimeException) {
            model.documents.finish(null)
            model.notice("No file picker available")
        }
    }
}
