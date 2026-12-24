package app.mellowbrowser.android

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import org.mozilla.geckoview.*
import java.io.DataInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** A user-selected file lives in a separate session, never in the sidebar, journal or Sync. */
internal class LocalPdf(private val uri: Uri) : GeckoSession.NavigationDelegate, GeckoSession.ContentDelegate,
    GeckoSession.ProgressDelegate {
    val session = GeckoSession(GeckoSessionSettings.Builder()
        .usePrivateMode(true).contextId("pdf-" + UUID.randomUUID()).allowJavascript(false).build())
    private var started = false
    var loaded by mutableStateOf(false)
    var failed by mutableStateOf(false)

    suspend fun openFile(app: MellowBrowser) {
        val valid = withContext(Dispatchers.IO) {
            runCatching {
                if (uri.scheme != ContentResolver.SCHEME_CONTENT) return@runCatching false
                val resolver = app.contentResolver
                when (resolver.getType(uri)?.substringBefore(';')?.lowercase()) {
                    "application/pdf", "application/octet-stream", null -> Unit
                    else -> return@runCatching false
                }
                val header = ByteArray(5)
                DataInputStream(resolver.openInputStream(uri) ?: return@runCatching false).use { it.readFully(header) }
                header.contentEquals("%PDF-".toByteArray())
            }.getOrDefault(false)
        }
        if (!valid) { failed = true; return }
        runCatching { open(app.runtime) }.onFailure { failed = true }
    }

    private fun open(runtime: GeckoRuntime) {
        require(uri.scheme == "content")
        session.navigationDelegate = this
        session.contentDelegate = this
        session.progressDelegate = this
        session.open(runtime)
        session.setActive(true)
        session.loadUri(uri.toString())
    }

    override fun onLoadRequest(session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest) =
        if (request.uri == uri.toString() && request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW)
            GeckoResult.allow() else GeckoResult.deny()

    override fun onSubframeLoadRequest(session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest) =
        GeckoResult.deny()

    override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
        response.body?.close()
        failed = true
    }

    override fun onPageStart(session: GeckoSession, url: String) {
        started = url == uri.toString()
    }

    override fun onPageStop(session: GeckoSession, success: Boolean) {
        if (!session.isOpen || loaded || !started) return
        if (!success) { failed = true; return }
        session.isPdfJs().accept({ pdf ->
            if (pdf == true) { loaded = true; failed = false }
            else failed = true
        }, { failed = true })
    }

    override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
        failed = true
        return null
    }
}

@Composable
internal fun OpenDocumentOption(model: BrowserModel) {
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri?.scheme == "content") model.panel = Panel.Document(uri)
    }
    Option("Open PDF", Glyph.OpenFolder) {
        try {
            picker.launch(arrayOf("application/pdf"))
        } catch (_: ActivityNotFoundException) {
            model.notice("No file picker available")
        }
    }
}

@Composable
internal fun PdfWindow(model: BrowserModel, target: Panel.Document, close: () -> Unit) {
    val app = LocalContext.current.applicationContext as MellowBrowser
    val pdf = remember(target) { LocalPdf(target.uri) }
    LaunchedEffect(pdf) { pdf.openFile(app) }
    DisposableEffect(pdf) {
        onDispose { if (pdf.session.isOpen) pdf.session.close() }
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        Column(Modifier.fillMaxSize().background(Paper).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Glyph.Close, "Close PDF", onClick = close)
                OneLine("PDF", Modifier.weight(1f).padding(start = 8.dp))
                TextButton(enabled = pdf.loaded, onClick = { model.print(pdf.session) }) { OneLine("Print") }
            }
            if (pdf.failed) Note("Couldn’t open this PDF.", Danger)
            else if (pdf.loaded) WebSurface(pdf.session, autofill = false)
            else androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun DocumentActions(model: BrowserModel, tab: LiveTab, close: () -> Unit) {
    Option("Print", Glyph.Terminal, enabled = !tab.failed) { close(); model.print(tab.session) }
    Option("Save as PDF", Glyph.Down, enabled = !tab.failed) {
        val document = tab.document
        val page = tab.page.url
        close()
        tab.session.saveAsPdf().accept({ input ->
            if (input == null) model.notice("Couldn’t create a PDF")
            else if (tab.document !== document || model.pool.active !== tab || !tab.session.isOpen) input.close()
            else model.download(WebResponse.Builder(page).header("Content-Type", "application/pdf")
                .header("Content-Disposition", "attachment; filename=\"page.pdf\"").body(input).build())
        }, { model.notice("Couldn’t create a PDF") })
    }
}

private fun BrowserModel.print(session: GeckoSession) {
    val app = getApplication<MellowBrowser>()
    if (!app.packageManager.hasSystemFeature(PackageManager.FEATURE_PRINTING) ||
        session.printDelegate == null || !session.isOpen) {
        notice("Printing unavailable")
        return
    }
    runCatching { session.printPageContent() }.onFailure { notice("Couldn’t start printing") }
}
