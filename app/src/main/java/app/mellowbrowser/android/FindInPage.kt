package app.mellowbrowser.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import org.mozilla.geckoview.GeckoSession

internal class PageSearch(val tab: LiveTab) {
    var text by mutableStateOf("")
        private set
    var count by mutableStateOf("")
        private set
    private var revision = 0

    fun search(query: String? = null, previous: Boolean = false) {
        val token = ++revision
        val finder = tab.session.finder
        if (query != null) {
            text = query.take(512)
            count = ""
            if (text.isEmpty()) {
                finder.clear()
                return
            }
        }
        if (text.isEmpty() || !tab.session.isOpen) return
        val flags = if (previous) GeckoSession.FINDER_FIND_BACKWARDS else GeckoSession.FINDER_FIND_FORWARD
        finder.displayFlags = GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL
        finder.find(query?.let { text }, flags).accept({ result ->
            if (token == revision && result != null) count = when {
                !result.found -> "0 / 0"
                result.total < 0 -> "${result.current} / …"
                else -> "${result.current} / ${result.total}"
            }
        }, { if (token == revision) count = "—" })
    }

    fun clear() {
        revision++
        if (tab.session.isOpen) {
            tab.session.finder.clear()
            tab.session.finder.displayFlags = 0
        }
    }
}

@Composable
internal fun FindInPage(search: PageSearch, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(search) { focus.requestFocus() }
    DisposableEffect(search) { onDispose { search.clear() } }
    Row(Modifier.fillMaxWidth().background(Paper).padding(start = 14.dp, end = 4.dp).heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            search.text, { search.search(it) },
            modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Find in page" },
            singleLine = true, textStyle = TextStyle(color = Bright, fontSize = 16.sp),
            cursorBrush = SolidColor(Peach), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { search.search() }),
            decorationBox = { input ->
                Box {
                    if (search.text.isEmpty()) OneLine("Find in page", color = Muted)
                    input()
                }
            },
        )
        Text(search.count, Modifier.padding(horizontal = 5.dp).semantics { liveRegion = LiveRegionMode.Polite },
            fontSize = 13.sp, color = Soft)
        ActionIcon(Glyph.Up, "Previous match", enabled = search.text.isNotEmpty()) { search.search(previous = true) }
        ActionIcon(Glyph.Down, "Next match", enabled = search.text.isNotEmpty()) { search.search() }
        ActionIcon(Glyph.Close, "Close find in page", onClick = close)
    }
}
