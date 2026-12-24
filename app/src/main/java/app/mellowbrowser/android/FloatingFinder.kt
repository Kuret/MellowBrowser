package app.mellowbrowser.android

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.foundation.text.input.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.*
import kotlinx.coroutines.*

@Composable
private fun localMatches(profile: Profile, remote: List<RemotePage>, query: String): List<Suggestion> {
    val small = profile.sidebar.items.size + profile.bookmarks.size + profile.history.size + remote.size <= 100
    val index by key(profile, remote) {
        produceState(if (small) FinderIndex(profile, remote) else null) {
            if (value == null) value = withContext(Dispatchers.Default) { FinderIndex(profile, remote) }
        }
    }
    val ready = index ?: return emptyList()
    if (small) return remember(ready, query) { ready.search(query) }
    return key(ready, query) {
        produceState(emptyList<Suggestion>()) {
            value = withContext(Dispatchers.Default) { ready.search(query) }
        }.value
    }
}

@Composable
private fun remoteSuggestions(request: SuggestRequest?, load: suspend (SuggestRequest) -> List<String>): List<String> {
    var values by remember(request) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        delay(320)
        val results = load(request)
        ensureActive()
        values = results
    }
    return values
}

@Composable
internal fun FloatingFinder(
    initial: String,
    profile: Profile,
    dismiss: () -> Unit,
    submit: (SearchInput) -> Unit,
    pick: (Suggestion) -> Unit,
    remote: List<RemotePage> = emptyList(),
    privateMode: Boolean = false,
    scan: (() -> Unit)? = null,
    suggest: suspend (SuggestRequest) -> List<String> = ::fetchSuggestions,
) {
    val field = remember { TextFieldState(initial, TextRange(0, initial.length)) }
    val text = field.text.toString()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var once by remember { mutableStateOf<String?>(null) }
    val prefs = profile.preferences
    val input = remember(prefs, text, once) { prefs.input(text, once) }
    val matches = localMatches(profile, remote, if (input.shortcut) "" else input.query)
    val request = remember(text, input, prefs, privateMode) {
        if (text == initial) null else prefs.suggestionRequest(input, privateMode)
    }
    val suggestions = remoteSuggestions(request, suggest)
    var cursor by remember(text, input.engine) { mutableIntStateOf(-1) }
    val scroll = rememberLazyListState()
    val total = matches.size + suggestions.size
    fun searchSuggestion(value: String) = submit(SearchInput(value, input.engine, shortcut = true))
    fun go() {
        val choice = matches.getOrNull(cursor)
        val suggestion = suggestions.getOrNull(cursor - matches.size)
        when {
            choice != null -> pick(choice)
            suggestion != null -> searchSuggestion(suggestion)
            else -> submit(input)
        }
    }

    LaunchedEffect(Unit) { focus.requestFocus(); keyboard?.show() }
    LaunchedEffect(cursor, text) {
        if (total > 0) scroll.scrollToItem(cursor.coerceIn(0, total - 1))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(.42f))
            .clickable(interactionSource = null, indication = null, onClickLabel = "Dismiss", onClick = dismiss))
        val top = if (maxHeight < 340.dp) 8.dp else (maxHeight * .17f).coerceAtMost(148.dp)
        val narrow = minOf(maxWidth.value * .93f, 640f) < 356 * LocalDensity.current.fontScale
        Surface(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = top, bottom = 8.dp)
                .width((maxWidth * .93f).coerceAtMost(640.dp)).focusGroup().semantics { paneTitle = "Finder" },
            shape = RoundedCornerShape(18.dp), color = LocalAppearance.current.surface,
            border = BorderStroke(1.dp, Color.White.copy(.14f)), shadowElevation = 28.dp,
        ) {
            Column {
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    EnginePicker(prefs.engines, input.engine) { engine ->
                        if (input.shortcut) field.setTextAndPlaceCursorAtEnd(input.query)
                        once = engine.shortcut
                        focus.requestFocus()
                        keyboard?.show()
                    }
                    Spacer(Modifier.width(6.dp))
                    BasicTextField(
                        state = field,
                        inputTransformation = InputTransformation.maxLengthReject(16_384),
                        modifier = Modifier.weight(1f).focusRequester(focus).semantics {
                            contentDescription = "Search or enter address"
                            if (cursor >= 0) stateDescription = matches.getOrNull(cursor)?.page?.label
                                ?: suggestions.getOrNull(cursor - matches.size).orEmpty()
                        }.onPreviewKeyEvent {
                            if (it.type != KeyEventType.KeyDown) false
                            else when (it.key) {
                                Key.Escape -> { dismiss(); true }
                                Key.Enter, Key.NumPadEnter -> { go(); true }
                                Key.DirectionDown -> { cursor = (cursor + 1).coerceAtMost(total - 1); true }
                                Key.DirectionUp -> { cursor = (cursor - 1).coerceAtLeast(-1); true }
                                else -> false
                            }
                        },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = TextStyle(color = Bright, fontSize = 17.sp),
                        cursorBrush = SolidColor(LocalAppearance.current.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
                            autoCorrectEnabled = false),
                        onKeyboardAction = { go() },
                        decorator = { inner ->
                            Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.heightIn(min = 48.dp)) {
                                if (text.isEmpty()) OneLine(if (once != null) "Search ${input.engine.label}"
                                    else "Search or enter address", color = Muted, size = 17.sp)
                                inner()
                            }
                        },
                    )
                    if (text.isNotEmpty()) ActionIcon(Glyph.Enter, "Go") { go() }
                }
                if (text.isBlank() || (text == initial && field.selection.length == initial.length)) {
                    FinderActions(narrow, profile.sidebar.active?.let { profile.sidebar.page(it).url }, scan) {
                        submit(prefs.input(it, once))
                    }
                }
                if (total > 0) {
                    HorizontalDivider(Modifier.padding(horizontal = 13.dp), color = Hairline)
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 332.dp), state = scroll,
                        contentPadding = PaddingValues(7.dp)) {
                        itemsIndexed(matches, key = { _, match -> match.key }) { index, match ->
                            FinderResult(profile.sidebar, match, index == cursor) { pick(match) }
                        }
                        itemsIndexed(suggestions, key = { _, value -> "suggest/$value" }) { index, value ->
                            Row(Modifier.fillMaxWidth().clip(SmallCorner)
                                .background(if (index + matches.size == cursor) LocalAppearance.current.selected else Color.Transparent)
                                .clickable(role = Role.Button) { searchSuggestion(value) }
                                .semantics { selected = index + matches.size == cursor }.heightIn(min = 48.dp)
                                .padding(horizontal = 13.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Symbol(Glyph.Find, Muted)
                                OneLine(value, Modifier.weight(1f), Bright)
                                OneLine(request?.label.orEmpty(), color = Muted, size = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EnginePicker(engines: List<Engine>, active: Engine, choose: (Engine) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { open = true }
            .clearAndSetSemantics {
                contentDescription = "Search with ${active.label}"
                role = Role.Button
                onClick { open = true; true }
            }, Alignment.Center) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(LocalAppearance.current.selected), Alignment.Center) {
                Text(active.label.take(1).uppercase(), color = LocalAppearance.current.accent,
                    fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
        DropdownMenu(open, { open = false }, containerColor = Paper) {
            for (item in engines) {
                DropdownMenuItem(text = { OneLine(item.label, color = Bright) },
                    leadingIcon = { OneLine("!${item.shortcut}", color = Muted) },
                    trailingIcon = { if (item == active) Symbol(Glyph.Check, Peach) },
                    onClick = { open = false; choose(item) })
            }
        }
    }
}

@Composable
private fun FinderActions(narrow: Boolean, url: String?, scan: (() -> Unit)?, paste: (String) -> Unit) {
    val context = LocalContext.current
    fun clipboard() = context.getSystemService(ClipboardManager::class.java)
    HorizontalDivider(Modifier.padding(horizontal = 13.dp), color = Hairline)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        @Composable
        fun Quick(label: String, icon: Glyph, click: () -> Unit) {
            if (narrow) ActionIcon(icon, label, onClick = click)
            else Row(Modifier.clip(SmallCorner).clickable(role = Role.Button, onClick = click)
                .heightIn(min = 48.dp).padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Symbol(icon, Muted, 16.dp)
                OneLine(label, size = 13.sp)
            }
        }
        Quick("Paste and go", Glyph.Enter) {
            val clip = clipboard()?.primaryClip
            val value = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.toString()?.trim() else null
            if (value.isNullOrEmpty()) Toast.makeText(context, "No text to paste", Toast.LENGTH_SHORT).show()
            else paste(value)
        }
        if (url != null) Quick("Copy URL", Glyph.Copy) {
            clipboard()?.setPrimaryClip(ClipData.newPlainText("URL", url))
        }
        if (scan != null) Quick("Scan QR", Glyph.Grid, scan)
    }
}

@Composable
private fun FinderResult(sidebar: Sidebar, match: Suggestion, selected: Boolean, click: () -> Unit) {
    val page = match.page
    Row(Modifier.fillMaxWidth().clip(SmallCorner)
        .background(if (selected) LocalAppearance.current.selected else Color.Transparent)
        .clickable(role = Role.Button, onClick = click).semantics { this.selected = selected }
        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SiteMark(page.url, match.tabId?.let { sidebar.items[it]?.icon }.orEmpty())
        Column(Modifier.weight(1f)) {
            OneLine(page.label, color = Bright)
            Text(page.url, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (match.context.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val space = sidebar.items[match.spaceId]
                if (space?.icon?.isNotEmpty() == true) OneLine(space.icon, size = 12.sp)
                OneLine(match.context, color = LocalAppearance.current.accent, size = 12.sp)
            }
        }
        when {
            match.tabId != null -> Symbol(Glyph.Terminal, Muted, 17.dp, "Switch to tab")
            match.remoteDevice != null -> Symbol(Glyph.Terminal, Muted, 17.dp, "Open from another device")
            match.bookmark -> Symbol(Glyph.Bookmark, Muted, 17.dp, "Bookmark")
            else -> Symbol(Glyph.Clock, Muted, 17.dp, "History")
        }
    }
}
