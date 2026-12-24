package app.mellowbrowser.android

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.Address
import app.mellowbrowser.core.ZenRecord

internal val Rail = Color(0xFF070708)
internal val Ink = Color(0xFF0C0C0D)
internal val Paper = Color(0xFF19191B)
internal val Tile = Color(0xFF1D1D1E)
internal val Selected = Color(0xFF272729)
internal val Hairline = Color.White.copy(alpha = .105f)
internal val Bright = Color(0xFFEFEFF0)
internal val Soft = Color(0xFFC5C5C9)
internal val Muted = Color(0xFFB8B8BF)
internal val Peach = Color(0xFFFFB27B)
internal val Danger = Color(0xFFFF9687)
internal val SmallCorner = RoundedCornerShape(8.dp)

private val scheme = darkColorScheme(
    primary = Peach, onPrimary = Ink, secondary = Soft, background = Ink,
    surface = Paper, onSurface = Bright, surfaceVariant = Selected, onSurfaceVariant = Soft,
    outline = Muted, outlineVariant = Hairline, error = Danger,
)

@Composable
internal fun MellowTheme(appearance: Appearance = LocalAppearance.current, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides Bright, LocalAppearance provides appearance, content = content)
    }
}

internal enum class Glyph(val geometry: String) {
    More("M4 12h.2M12 12h.2M20 12h.2"),
    Back("M20 12H4M11 5l-7 7 7 7"),
    Forward("M4 12h16M13 5l7 7-7 7"),
    Enter("M20 5v8q0 2-2 2H4M9 10l-5 5 5 5"),
    Up("M12 20V4m-7 7 7-7 7 7"),
    Down("M12 4v16m-7-7 7 7 7-7"),
    Reload("M20 10a8.3 8.3 0 1 0-.8 6M20 4v6h-6"),
    RailLeft("M5 3.5h14q2 0 2 2v13q0 2-2 2H5q-2 0-2-2v-13q0-2 2-2ZM9 4v16M6 7v.1M6 10v.1"),
    RailRight("M5 3.5h14q2 0 2 2v13q0 2-2 2H5q-2 0-2-2v-13q0-2 2-2ZM15 4v16M18 7v.1M18 10v.1"),
    Close("M6 6l12 12M18 6 6 18"),
    Plus("M4 12h16M12 4v16"),
    Check("M4 12l5 5L20 6"),
    Folder("M2 7V5q0-2 2-2h6l3 3h7q2 0 2 2v11q0 2-2 2H4q-2 0-2-2ZM2 9h20"),
    OpenFolder("M2 17V5q0-2 2-2h6l3 3h6q2 0 2 2M2 19l2-8q.3-1 1-1h16q1 0 1 1l-2 9q-.2 1-2 1H4q-2 0-2-2Z"),
    Edit("M4 15 16 3q1-1 2 0l3 3q1 1 0 2L9 20l-6 1ZM14 5l5 5"),
    Locked("M6 10h12q1.5 0 1.5 2v7q0 2-2 2H6.5q-2 0-2-2v-7q0-2 1.5-2ZM7 10V7a5 5 0 0 1 10 0v3M12 14v3"),
    Shield("M3.5 6 12 2l8.5 4v5q0 6-8.5 11-8.5-5-8.5-11ZM8 12l3 3 5-6"),
    Globe("M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M3 12h18M12 3q-8 9 0 18 8-9 0-18Z"),
    Find("M17.5 10.5a7.25 7.25 0 1 1-14.5 0 7.25 7.25 0 1 1 14.5 0M16 16l5 5"),
    Clock("M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 7v5l4 2"),
    Star("m12 2 3 6 7 1-5 5 1 7-6-3-6 3 1-7-5-5 7-1Z"),
    Bookmark("M6 21V5q0-2 2-2h8q2 0 2 2v16l-6-4Z"),
    Pin("m15 2 7 7M7 12l9-9 5 5-9 9M6 11l7 7M9 15l-6 6"),
    Terminal("M4 4h16q1 0 1 2v12q0 2-2 2H5q-2 0-2-2V6q0-2 1-2ZM3 8h18"),
    Addon("M3 6h5V5a3 3 0 0 1 6 0v1h4v4h1a3 3 0 0 1 0 6h-1v5H3v-6h1a2.5 2.5 0 0 0 0-5H3Z"),
    Sync("M4 10a8.5 8.5 0 0 1 15-3l1 2M20 4v5h-5M20 14a8.5 8.5 0 0 1-15 3l-1-2M4 20v-5h5"),
    Settings("M3 7h3m5 0h10M3 17h10m5 0h3M11 7a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0M18 17a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0"),
    Grip("M8 6h.15M8 12h.15M8 18h.15M16 6h.15M16 12h.15M16 18h.15"),
    Grid("M3 3h7v7H3ZM14 3h7v7h-7ZM3 14h7v7H3ZM14 14h7v7h-7Z"),
    Share("M12 14V2M7 7l5-5 5 5M6 10H4v11h16V10h-2"),
    Copy("M9 8h11v13H9ZM5 16H3V3h11v2"),
    Trash("M4 6h16M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7m4-7v7"),
    Info("M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 11v5m0-9v.3"),
    Out("M11 4H4v16h16v-7M10 14 21 3m-7 0h7v7"),
    Chevron("m9 6 6 6-6 6"),
}

@Composable
internal fun Symbol(glyph: Glyph, color: Color = Soft, size: Dp = 19.dp, label: String? = null) {
    val path = remember(glyph) { PathParser().parsePathString(glyph.geometry).toPath() }
    Canvas(Modifier.size(size).semantics { if (label != null) contentDescription = label }) {
        scale(this.size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, color, style = Stroke(
                width = if (glyph == Glyph.More) 3.2f else 1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round,
            ))
        }
    }
}

@Composable
internal fun ActionIcon(
    icon: Glyph,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Soft,
    hold: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val gesture = if (hold == null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        else Modifier.combinedClickable(enabled = enabled, role = Role.Button, onLongClickLabel = "Tab history",
            onLongClick = hold, onClick = onClick)
    var focused by remember { mutableStateOf(false) }
    Box(modifier.size(48.dp).clip(SmallCorner)
        .onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(2.dp, Peach, SmallCorner) else Modifier)
        .then(gesture).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        Symbol(icon, if (enabled) color else color.copy(alpha = .32f))
    }
}

@Composable
internal fun MellowMark(size: Dp) {
    Image(painterResource(R.drawable.mellow), null, Modifier.size(size))
}

@Composable
internal fun OneLine(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Soft,
    size: TextUnit = 14.sp,
    weight: FontWeight = FontWeight.Normal,
) {
    Text(text, modifier, color, fontSize = size, fontWeight = weight,
        maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = size * 1.26f)
}

@Composable
internal fun SpaceMark(space: ZenRecord) {
    val emoji = space.icon.takeIf { it.isNotBlank() && it.length <= 12 && !it.startsWith("zen-") }
    if (emoji == null) Symbol(Glyph.Grid, size = 17.dp)
    else OneLine(emoji, color = Bright, size = 17.sp)
}

private val hues = listOf(0xFFA8BAFF, 0xFFA6DCC1, 0xFFFFB0B5, 0xFFFABC88, 0xFFCAB6F9, 0xFF8ACBE0)

@Composable
internal fun SiteMark(url: String, data: String = "", local: Bitmap? = null, size: Dp = 18.dp) {
    val bitmap = local ?: remember(data) { decodeIcon(data) }
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(), null, Modifier.size(size))
    } else {
        val domain = remember(url) { Address.host(url).removePrefix("www.") }
        if (domain.isEmpty()) Symbol(Glyph.Globe, size = size)
        else {
            val tint = Color(hues[domain.hashCode().and(Int.MAX_VALUE) % hues.size])
            Box(Modifier.size(size).background(tint.copy(.18f), RoundedCornerShape(5.dp)), Alignment.Center) {
                OneLine(domain.take(1).uppercase(), color = tint, size = 11.sp, weight = FontWeight.Bold)
            }
        }
    }
}
