package app.mellowbrowser.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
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
            Surface(Modifier.widthIn(max = width).fillMaxWidth().heightIn(max = height * .93f),
                shape = RoundedCornerShape(20.dp), color = Paper, border = BorderStroke(1.dp, Hairline)) {
                Column(Modifier.padding(10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 11.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        OneLine(title, Modifier.weight(1f), Bright, 18.sp, FontWeight.SemiBold)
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
    trailing: (@Composable () -> Unit)? = null, leading: (@Composable () -> Unit)? = null, click: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clip(SmallCorner).clickable(enabled, role = Role.Button, onClick = click)
        .heightIn(min = 47.dp).padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) leading() else if (icon != null) Symbol(icon,
            color = if (enabled && color == Bright) Soft else if (!enabled) Muted else color, size = 20.dp)
        Column(Modifier.weight(1f)) {
            OneLine(title, color = if (enabled) color else Muted, size = 15.sp)
            if (!hint.isNullOrBlank()) {
                Text(hint, fontSize = 13.sp, lineHeight = 17.sp, color = Muted, maxLines = 3)
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun SwitchOption(title: String, on: Boolean, hint: String? = null, enabled: Boolean = true, set: (Boolean) -> Unit) {
    Option(title, hint = hint, enabled = enabled, trailing = {
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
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
    OneLine(text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), Muted, 13.sp, FontWeight.Medium)
}

@Composable
internal fun Primary(label: String, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).heightIn(min = 46.dp),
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
    Option(label, trailing = { if (chosen) Symbol(Glyph.Check, Peach) }, click = click)
}
