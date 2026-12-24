package app.mellowbrowser.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.*

@Composable
internal fun FloatingFinder(
    initial: String,
    profile: Profile,
    dismiss: () -> Unit,
    submit: (String) -> Unit,
    pick: (Suggestion) -> Unit,
) {
    val field = remember { TextFieldState(initial, TextRange(0, initial.length)) }
    val text = field.text.toString()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val matches = remember(text, profile) { profile.suggestions(text) }
    var cursor by remember(text) { mutableIntStateOf(-1) }
    val scroll = rememberLazyListState()
    fun go() {
        val choice = matches.getOrNull(cursor)
        if (choice != null) pick(choice) else submit(text)
    }

    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    LaunchedEffect(cursor, matches) {
        if (matches.isNotEmpty()) scroll.animateScrollToItem(cursor.coerceIn(0, matches.lastIndex))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(.42f))
            .clickable(interactionSource = null, indication = null, onClickLabel = "Dismiss", onClick = dismiss))
        val top = (maxHeight * .19f).coerceAtMost(148.dp)
        Surface(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = top, bottom = 8.dp)
                .width((maxWidth * .91f).coerceAtMost(640.dp)).semantics { paneTitle = "Address search" },
            shape = RoundedCornerShape(15.dp), color = LocalAppearance.current.surface,
            border = BorderStroke(1.dp, Color.White.copy(.12f)), shadowElevation = 28.dp,
        ) {
            Column {
                Row(Modifier.fillMaxWidth().height(62.dp).padding(start = 19.dp, end = 7.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val web = remember(text) { Address.typed(text) != null }
                    Symbol(if (web) Glyph.Globe else Glyph.Find, Soft, 22.dp)
                    Spacer(Modifier.width(13.dp))
                    BasicTextField(
                        state = field,
                        inputTransformation = InputTransformation.maxLengthReject(16_384),
                        modifier = Modifier.weight(1f).focusRequester(focus).semantics {
                            contentDescription = "Search or enter address"
                        }.onPreviewKeyEvent {
                            if (it.type != KeyEventType.KeyDown) false
                            else when (it.key) {
                                Key.Escape -> { dismiss(); true }
                                Key.Enter, Key.NumPadEnter -> { go(); true }
                                Key.DirectionDown -> { cursor = (cursor + 1).coerceAtMost(matches.lastIndex); true }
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
                        decorator = { input ->
                            Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.heightIn(min = 46.dp)) {
                                if (text.isEmpty()) OneLine("Search or enter address", color = Muted, size = 17.sp)
                                input()
                            }
                        },
                    )
                    if (text.isNotEmpty()) ActionIcon(Glyph.Enter, "Go") { go() }
                }
                if (matches.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(horizontal = 13.dp), color = Hairline)
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 244.dp), state = scroll,
                        contentPadding = PaddingValues(7.dp)) {
                        itemsIndexed(matches, key = { _, match -> match.page.url }) { index, match ->
                            val page = match.page
                            Row(Modifier.fillMaxWidth().clip(SmallCorner)
                                .background(if (index == cursor) LocalAppearance.current.selected else Color.Transparent)
                                .clickable { pick(match) }.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                SiteMark(page.url, match.tabId?.let { profile.sidebar.items[it]?.icon }.orEmpty())
                                Column(Modifier.weight(1f)) {
                                    OneLine(page.label, color = Bright)
                                    OneLine(page.url, size = 12.sp, color = Muted)
                                }
                                when {
                                    match.tabId != null -> Symbol(Glyph.Terminal, Muted, 17.dp, "Switch to tab")
                                    match.bookmark -> Symbol(Glyph.Bookmark, Muted, 17.dp, "Bookmark")
                                    else -> Symbol(Glyph.Clock, Muted, 17.dp, "History")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
