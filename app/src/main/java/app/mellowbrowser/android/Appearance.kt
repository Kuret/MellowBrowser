package app.mellowbrowser.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.*

internal class Appearance(colors: SpaceColors, val mod: MellowMod) {
    // Limit the lightest stop so the muted foreground remains legible even with a white desktop theme.
    private val stops = colors.rgb.map { Color(it or 0xff000000.toInt()) }.ifEmpty { listOf(Rail) }
    private val alpha = if (colors.rgb.isEmpty()) 0f else .10f + .04f * colors.opacity
    val rail = Brush.verticalGradient((if (stops.size == 1) stops + Rail else stops).map {
        it.copy(alpha = alpha * .78f).compositeOver(Rail)
    })
    val surface = stops.first().copy(alpha = alpha * .55f).compositeOver(Color(0xFF1A1A1B))
    val selected = stops.first().copy(alpha = alpha).compositeOver(Selected)
    val accent = if (alpha == 0f) Peach else Color.White.copy(alpha = .57f).compositeOver(stops.first())
}

internal val LocalAppearance = staticCompositionLocalOf { Appearance(SpaceColors(), MellowMod()) }

@Composable
internal fun AppearanceSheet(model: BrowserModel, id: String, close: () -> Unit) {
    val context = LocalContext.current
    val prefs = model.prefs
    val space = model.sidebar.items[id]
    if (space?.kind != "space") {
        LaunchedEffect(id) { close() }
        return
    }
    var tint by remember(id) { mutableStateOf(prefs.tints[id] ?: Tint.DESKTOP) }
    var mod by remember { mutableStateOf(prefs.mod) }
    var code by remember { mutableStateOf("") }
    var editing by remember(id) { mutableStateOf(false) }
    if (editing) {
        ZenThemeEditor(model, space, saved = { editing = false; tint = Tint.DESKTOP }, back = { editing = false })
        return
    }
    val shared = remember(code) { MellowMod.parse(code) }
    fun applyAppearance(tint: Tint, mod: MellowMod) {
        if (model.sidebar.items[id]?.kind != "space" || model.privateMode || model.recovering) return
        val oldTint = model.prefs.tints[id] ?: Tint.DESKTOP
        val oldMod = model.prefs.mod
        model.configure(model.prefs.withTint(id, tint).copy(mod = mod))
        if (oldTint != tint || oldMod != mod) {
            model.undo = Undo("Appearance updated") {
                if (!model.privateMode && !model.recovering && model.prefs.mod == mod) {
                    val current = model.prefs.copy(mod = oldMod)
                    model.configure(if (model.sidebar.items[id]?.kind == "space") current.withTint(id, oldTint) else current)
                }
            }
        }
        close()
    }
    val preview = remember(tint, space, mod) { Appearance(SpaceColors.from(space, tint), mod) }
    Sheet("Appearance", close) {
        Column(Modifier.fillMaxWidth().padding(8.dp).clip(SmallCorner).background(preview.rail).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (glyph in listOf(Glyph.Bookmark, Glyph.Globe, Glyph.Folder)) {
                    Box(Modifier.weight(1f).height(mod.tileHeight.dp).clip(SmallCorner).background(preview.selected),
                        Alignment.Center) { Symbol(glyph, preview.accent, (mod.tileHeight * .42f).dp) }
                }
            }
            Row(Modifier.fillMaxWidth().clip(SmallCorner).background(preview.selected).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SpaceMark(space)
                OneLine(space.label, Modifier.weight(1f), Bright, mod.tabSize.sp)
            }
            OneLine(if (mod.controlsLeft) "Glance controls on the left" else "Glance controls on the right", size = 12.sp)
        }
        Primary("Apply appearance") { applyAppearance(tint, mod) }
        Section("Theme for ${space.label}")
        if (!model.privateMode && !model.recovering) {
            Option("Edit Zen theme", Glyph.Edit, "Choose colors for this space across devices.") { editing = true }
        }
        Note("These local colors override the Zen theme on this device only.", Muted)
        for (option in Tint.entries) {
            val palette = SpaceColors.from(space, option)
            Option(option.label, leading = {
                val swatch = palette.rgb.map { Color(it or 0xff000000.toInt()) }.ifEmpty { listOf(Selected) }
                Box(Modifier.size(24.dp).clip(SmallCorner)
                    .background(Brush.linearGradient(if (swatch.size == 1) swatch + swatch else swatch)))
            }, trailing = { if (option == tint) Symbol(Glyph.Check, Peach) }) { tint = option }
        }
        Line()
        Section("Mellow Mods · All spaces")
        for ((label, preset) in MellowMod.presets) {
            ChoiceLine(label, preset == mod) { mod = preset }
        }
        ModSize("Tile height", mod.tileHeight, 48..72, 2, "dp") { mod = mod.copy(tileHeight = it) }
        ModSize("Tab text", mod.tabSize, 14..20, 1, "sp") { mod = mod.copy(tabSize = it) }
        SwitchOption("Glance controls on the left", mod.controlsLeft) { mod = mod.copy(controlsLeft = it) }
        Option("Share preset", Glyph.Share, "Share only the layout values in this preview.") {
            val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, mod.share())
            runCatching { context.startActivity(Intent.createChooser(share, "Share Mellow Mod")) }
                .onFailure { model.notice("No app available for sharing") }
        }
        JsonFiles(model, "preset", "mellow-mod.json", 512, { mod.share() }) { input ->
            code = input
            val preset = MellowMod.parse(input)
            if (preset == null) model.notice("This preset is invalid or unsupported.")
            else {
                mod = preset
                model.notice("Preview ready. Review it before applying.")
            }
        }
        Option("Copy preset", Glyph.Copy, "Copies only the layout values shown here.") {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                ClipData.newPlainText("Mellow Mod", mod.share()))
            model.notice("Preset copied")
        }
        Entry("Paste a preset", code, limit = 512) { code = it }
        if (code.isNotBlank()) {
            if (shared == null) Note("This preset is invalid or unsupported.", Danger)
            else Option("Preview preset", Glyph.Grid,
                "${shared.tileHeight} dp tiles · ${shared.tabSize} sp text · Glance on the " +
                    if (shared.controlsLeft) "left" else "right") { mod = shared }
        }
        Line()
        Option("Reset theme and Mods", Glyph.Reload, "Restore this space’s Zen theme and use Classic in all spaces.") {
            applyAppearance(Tint.DESKTOP, MellowMod())
        }
    }
}

@Composable
private fun ModSize(label: String, value: Int, range: IntRange, step: Int, unit: String, set: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        OneLine("$label · $value $unit", Modifier.weight(1f))
        ActionIcon(Glyph.Down, "Decrease $label", enabled = value > range.first) { set((value - step).coerceIn(range)) }
        ActionIcon(Glyph.Up, "Increase $label", enabled = value < range.last) { set((value + step).coerceIn(range)) }
    }
}
