package app.mellowbrowser.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun Sheet(
    title: String, close: () -> Unit, scroll: Boolean = true, body: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val frame = LocalViewport.current
        val safe = frame?.safe
        val hinged = safe != null && safe != frame.area
        val position = when {
            !hinged -> Alignment.Center
            safe.x > 0 -> Alignment.CenterEnd
            safe.y > 0 -> Alignment.BottomCenter
            frame.fold?.vertical == true -> Alignment.CenterStart
            else -> Alignment.TopCenter
        }
        val panel = if (hinged) Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { close() }
            else Modifier.fillMaxWidth()
        BoxWithConstraints(panel.padding(16.dp), contentAlignment = position) {
            val width = if (hinged) (safe.width - 32).coerceIn(1, 430).dp else 430.dp
            val height = if (hinged) minOf(maxHeight, (safe.height - 32).coerceAtLeast(1).dp) else maxHeight
            Surface(Modifier.widthIn(max = width).fillMaxWidth().heightIn(max = height * .93f)
                .semantics { paneTitle = title }
                .onPreviewKeyEvent {
                    if (it.key != Key.Escape || it.type != KeyEventType.KeyDown) false
                    else { close(); true }
                },
                shape = RoundedCornerShape(20.dp), color = Paper, border = BorderStroke(1.dp, Hairline)) {
                Column(Modifier.padding(10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 11.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f).semantics { heading() }, color = Bright,
                            fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 23.sp)
                        ActionIcon(Glyph.Close, "Dismiss", color = Muted, onClick = close)
                    }
                    Column(Modifier.weight(1f, fill = false)
                        .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier), content = body)
                }
            }
        }
    }
}

@Composable
internal fun Option(
    title: String, icon: Glyph? = null, hint: String? = null, color: Color = Bright, enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null, leading: (@Composable () -> Unit)? = null,
    checked: Boolean? = null, chosen: Boolean? = null, click: () -> Unit,
) {
    val action = when {
        checked != null -> Modifier.toggleable(checked, enabled = enabled, role = Role.Switch) { click() }
        chosen != null -> Modifier.selectable(chosen, enabled = enabled, role = Role.RadioButton, onClick = click)
        else -> Modifier.clickable(enabled, role = Role.Button, onClick = click)
    }
    Row(Modifier.fillMaxWidth().clip(SmallCorner).then(action)
        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) leading() else if (icon != null) Symbol(icon,
            color = if (enabled && color == Bright) Soft else if (!enabled) Muted else color, size = 20.dp)
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) color else Muted, fontSize = 15.sp, lineHeight = 19.sp)
            if (!hint.isNullOrBlank()) {
                Text(hint, fontSize = 13.sp, lineHeight = 17.sp, color = Muted)
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun SwitchOption(title: String, on: Boolean, hint: String? = null, enabled: Boolean = true, set: (Boolean) -> Unit) {
    Option(title, hint = hint, enabled = enabled, checked = on, trailing = {
        Switch(checked = on, onCheckedChange = null, enabled = enabled, modifier = Modifier.clearAndSetSemantics { })
    }) { set(!on) }
}

@Composable
internal fun Line() = HorizontalDivider(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = Hairline)

@Composable
internal fun Note(text: String, color: Color = Soft) {
    Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        color = color, fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable
internal fun Section(text: String) {
    Text(text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() }, color = Muted, fontSize = 13.sp,
        fontWeight = FontWeight.Medium, lineHeight = 17.sp)
}

@Composable
internal fun Primary(label: String, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).heightIn(min = 48.dp),
        enabled = enabled, shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (destructive) Danger else Peach)) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

@Composable
internal fun Entry(
    label: String, value: String, limit: Int = 150, focus: Boolean = false,
    done: (() -> Unit)? = null, change: (String) -> Unit,
) {
    val requester = remember { FocusRequester() }
    OutlinedTextField(
        value, { if (it.length <= limit) change(it) }, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).focusRequester(requester),
        shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { done?.invoke() ?: defaultKeyboardAction(ImeAction.Done) }),
    )
    if (focus) LaunchedEffect(Unit) { requester.requestFocus() }
}

@Composable
internal fun ChoiceLine(label: String, chosen: Boolean, click: () -> Unit) {
    Option(label, chosen = chosen, trailing = { if (chosen) Symbol(Glyph.Check, Peach) }, click = click)
}
