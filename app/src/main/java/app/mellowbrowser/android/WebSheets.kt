package app.mellowbrowser.android

import android.net.Uri
import android.webkit.URLUtil
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.mellowbrowser.core.Address
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoSession.PromptDelegate.*

@Composable
internal fun DownloadSheet(model: BrowserModel) {
    val file = model.file ?: return
    val mime = file.headers["Content-Type"]?.substringBefore(';')?.takeIf { "/" in it } ?: "application/octet-stream"
    val name = remember(file) {
        URLUtil.guessFileName(file.uri, file.headers["Content-Disposition"], mime)
            .substringAfterLast('/').substringAfterLast('\\').filterNot(Char::isISOControl).take(200).ifBlank { "download" }
    }
    val picker = rememberLauncherForActivityResult(CreateDocument(mime)) { uri ->
        if (model.file === file) model.saveDownload(uri?.takeIf { it.scheme == "content" })
    }
    Sheet("Download file", { model.saveDownload(null) }) {
        Note(name)
        Note(Address.host(file.uri), Muted)
        Primary("Save as…") { picker.launch(name) }
    }
}

@Composable
internal fun PromptSheet(model: BrowserModel, prompt: BasePrompt) {
    val prompts = model.pool.prompts
    val origin = model.pool.active?.page?.url?.let(Address::host).orEmpty().ifBlank { "Website" }
    fun answer(block: () -> PromptResponse) = prompts.respond(prompt, block)
    Sheet(origin, prompts::dismiss, scroll = prompt !is ChoicePrompt) {
        when (prompt) {
            is AlertPrompt -> {
                Note(prompt.message.orEmpty().take(5000))
                Primary("OK", onClick = prompts::dismiss)
            }
            is ButtonPrompt -> {
                Note(prompt.message.orEmpty().take(5000))
                Primary("OK") { answer { prompt.confirm(ButtonPrompt.Type.POSITIVE) } }
                Option("Cancel") { answer { prompt.confirm(ButtonPrompt.Type.NEGATIVE) } }
            }
            is TextPrompt -> {
                var value by remember { mutableStateOf(prompt.defaultValue.orEmpty().take(5000)) }
                Note(prompt.message.orEmpty().take(5000))
                Entry("Response", value, limit = 5000, focus = true) { value = it }
                Primary("OK") { answer { prompt.confirm(value) } }
            }
            is PopupPrompt -> {
                Note("Allow this site to open a pop-up?")
                prompt.targetUri?.let { Note(Address.host(it), Muted) }
                Primary("Allow") { answer { prompt.confirm(AllowOrDeny.ALLOW) } }
                Option("Block") { answer { prompt.confirm(AllowOrDeny.DENY) } }
            }
            is BeforeUnloadPrompt -> {
                Note("Leave this page? You may lose unsaved changes.")
                Primary("Leave") { answer { prompt.confirm(AllowOrDeny.ALLOW) } }
                Option("Stay") { answer { prompt.confirm(AllowOrDeny.DENY) } }
            }
            is ChoicePrompt -> ChoiceList(prompts, prompt)
            is FilePrompt -> FileChoice(prompts, prompt)
            else -> LaunchedEffect(prompt) { prompts.dismiss() }
        }
    }
}

@Composable
private fun ColumnScope.ChoiceList(prompts: WebPrompts, prompt: ChoicePrompt) {
    val all = remember(prompt) {
        buildList {
            val stack = ArrayDeque(prompt.choices.reversed())
            while (stack.isNotEmpty()) {
                val item = stack.removeLast()
                add(item)
                item.items?.reversed()?.let(stack::addAll)
            }
        }
    }
    val multiple = prompt.type == ChoicePrompt.Type.MULTIPLE
    var selected by remember { mutableStateOf(all.filter { it.selected }.map { it.id }.toSet()) }
    LazyColumn(Modifier.weight(1f, fill = false)) {
        items(all) { item ->
            when {
                item.separator -> Line()
                item.items != null -> Section(item.label)
                else -> Option(item.label, enabled = !item.disabled, trailing = {
                    if (item.id in selected) Symbol(Glyph.Check, Peach)
                }) {
                    if (!multiple) prompts.respond(prompt) { prompt.confirm(item.id) }
                    else selected = if (item.id in selected) selected - item.id else selected + item.id
                }
            }
        }
    }
    if (multiple) Primary("Done") { prompts.respond(prompt) { prompt.confirm(selected.toTypedArray()) } }
}

@Composable
private fun FileChoice(prompts: WebPrompts, prompt: FilePrompt) {
    val context = LocalContext.current
    fun chosen(result: List<Uri>) {
        if (prompts.current !== prompt) return
        val documents = result.filter { it.scheme == "content" }
        if (documents.isEmpty()) prompts.dismiss()
        else prompts.respond(prompt) { prompt.confirm(context, documents.toTypedArray()) }
    }
    val types = prompt.mimeTypes.orEmpty().filter { "/" in it }.ifEmpty { listOf("*/*") }.toTypedArray()
    val single = rememberLauncherForActivityResult(OpenDocument()) { chosen(listOfNotNull(it)) }
    val multiple = rememberLauncherForActivityResult(OpenMultipleDocuments()) { chosen(it) }
    when (prompt.type) {
        FilePrompt.Type.SINGLE -> Primary("Choose file") { single.launch(types) }
        FilePrompt.Type.MULTIPLE -> Primary("Choose files") { multiple.launch(types) }
        else -> Note("Folder uploads aren’t supported.")
    }
}
