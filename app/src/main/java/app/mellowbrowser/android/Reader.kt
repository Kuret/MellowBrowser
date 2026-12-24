package app.mellowbrowser.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import app.mellowbrowser.core.Address
import kotlinx.coroutines.*
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.PageExtractionController

/** The original page stays in place. Only the displayed article text enters this overlay. */
@androidx.annotation.OptIn(ExperimentalGeckoViewApi::class)
private suspend fun extract(tab: LiveTab): List<String> {
    val extractor = tab.session.sessionPageExtractor
    if (extractor.pageMetadata.value()?.isGated == true) return emptyList()
    val content = extractor.getPageContent(PageExtractionController.ContentParams(true, true)).value().orEmpty()
    return withContext(Dispatchers.Default) {
        content.take(1_500_000).lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
            .flatMap { it.chunked(4000).asSequence() }.take(12_000).toList()
    }
}

@Composable
internal fun Reader(model: BrowserModel, panel: Panel.Reader, close: () -> Unit) {
    val tab = panel.tab
    if (model.pool.active !== tab || tab.document !== panel.document || tab.page.url != panel.url || tab.failed) {
        return LaunchedEffect(panel) { if (model.panel === panel) close() }
    }
    var article by remember(panel) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(panel) {
        article = try {
            withTimeoutOrNull(12_000) { extract(tab) }.orEmpty()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            emptyList()
        }
    }
    val size = model.prefs.readerSize.coerceIn(15, 32)
    val state = remember(panel) { LazyListState(tab.readerPosition.first, tab.readerPosition.second) }
    DisposableEffect(panel) {
        onDispose {
            if (tab.document === panel.document) {
                tab.readerPosition = state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
            }
        }
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Paper).windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Glyph.Close, "Close Reader", onClick = close)
                OneLine(Address.host(panel.url), Modifier.weight(1f).padding(horizontal = 8.dp), Soft)
                for (delta in listOf(-1, 1)) {
                    TextButton(onClick = { model.configure(model.prefs.copy(readerSize = size + delta)) },
                        enabled = size + delta in 15..32,
                        modifier = Modifier.semantics {
                            contentDescription = if (delta < 0) "Smaller text" else "Larger text"
                        }) { Text(if (delta < 0) "A−" else "A+", fontSize = (16 + 2 * delta).sp) }
                }
            }
            val paragraphs = article
            when {
                paragraphs == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                paragraphs.isEmpty() -> Note("Reader mode isn’t available on this page.", Muted)
                else -> LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxWidth().weight(1f), state = state,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(17.dp)) {
                    val title = tab.page.title.trim()
                    if (title.isNotEmpty() && !paragraphs.first().equals(title, ignoreCase = true)) item {
                        Text(title, color = Bright, fontSize = (size + 8).sp, lineHeight = (size + 14).sp,
                            fontFamily = FontFamily.Serif, modifier = Modifier.semantics { heading() })
                    }
                    items(paragraphs) { text ->
                        SelectionContainer {
                            Text(text, color = Bright, fontFamily = FontFamily.Serif,
                                fontSize = size.sp, lineHeight = (size * 1.55f).sp)
                        }
                    }
                }
            }
        }
    }
}
