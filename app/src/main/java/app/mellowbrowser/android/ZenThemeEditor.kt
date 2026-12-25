package app.mellowbrowser.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*
import kotlin.math.roundToInt

@Composable
internal fun ZenThemeEditor(model: BrowserModel, space: ZenRecord, saved: () -> Unit, back: () -> Unit) {
    val before = remember(space.id) { ZenTheme.from(space) }
    if (before == null) {
        Sheet("Zen theme", back, nested = true) {
            Note("Edit this theme in desktop Zen. Mellow can’t change its format.", Muted)
        }
        return
    }

    var colors by remember(space.id) { mutableStateOf(before.stops.map(ZenTheme::hex)) }
    val amount = rememberSliderState(before.opacity)
    val stops = colors.mapNotNull(ZenTheme::parse)
    val changed = ZenTheme(stops, amount.value)
    val outdated = before != ZenTheme.from(space)
    Sheet("Zen theme", back, nested = true) {
        val swatches = stops.map { Color(it or 0xff000000.toInt()) }.ifEmpty { listOf(Rail) }
        val palette = if (swatches.size == 1) swatches + swatches else swatches
        Box(Modifier.fillMaxWidth().padding(8.dp).height(72.dp).clip(SmallCorner).background(Rail)
            .background(Brush.linearGradient(palette), alpha = amount.value))
        OneLine(space.label, Modifier.padding(horizontal = 12.dp))
        Note("Two-way sync sends these colors to Zen. Saving switches this space to its Zen theme.", Muted)
        if (outdated) Note("This theme changed elsewhere. Reopen the editor to use the latest colors.", Danger)
        Primary("Save Zen theme", enabled = !outdated && stops.size == colors.size && before != changed) {
            val state = model.sidebar
            val next = state.applyTheme(space.id, before, changed)
            if (state !== next && !model.privateMode && !model.recovering) {
                model.change(next, false)
                model.configure(model.prefs.withTint(space.id, Tint.DESKTOP))
                saved()
            }
        }
        Section("Colors")
        for ((i, color) in colors.withIndex()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val rgb = ZenTheme.parse(color)
                Box(Modifier.size(24.dp).clip(CircleShape).background(rgb?.let { Color(it or 0xff000000.toInt()) } ?: Danger))
                Box(Modifier.weight(1f)) {
                    Entry("Color ${i + 1} · #RRGGBB", color, limit = 7) { updated ->
                        colors = colors.toMutableList().apply { set(i, updated) }
                    }
                }
                ActionIcon(Glyph.Close, "Remove color ${i + 1}") { colors = colors.toMutableList().apply { removeAt(i) } }
            }
        }
        if (colors.size < 3) {
            Option("Add color", Glyph.Plus) { colors = colors + listOf("#996EED", "#EA7C96", "#4CBCDC")[colors.size] }
        }
        if (stops.size != colors.size) Note("Enter six hexadecimal digits for each color.", Danger)
        if (colors.isNotEmpty()) {
            Section("Opacity · ${(100 * amount.value).roundToInt()}%")
            Slider(amount, onValueChange = { amount.value = it }, modifier = Modifier.padding(horizontal = 12.dp)
                .semantics { contentDescription = "Opacity" })
            if (colors.size > 1) Option("Reverse gradient", Glyph.Reload) { colors = colors.reversed() }
        }
        Line()
        Section("Start with a preset")
        for (tint in Tint.entries.filter { it.stops.isNotEmpty() }) {
            Option(tint.label, leading = {
                Box(Modifier.size(28.dp).clip(CircleShape).background(
                    Brush.linearGradient(tint.stops.map { Color(it or 0xff000000.toInt()) })))
            }) { colors = tint.stops.map(ZenTheme::hex) }
        }
        Option("Use Zen’s default colors", Glyph.Reload) { colors = emptyList(); amount.value = .5f }
    }
}
