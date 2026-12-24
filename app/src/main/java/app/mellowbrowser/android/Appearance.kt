package app.mellowbrowser.android

import android.content.ClipData
import android.content.ClipboardManager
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
        Primary("Apply appearance") {
            if (model.sidebar.items[id]?.kind == "space") model.configure(model.prefs.withTint(id, tint).copy(mod = mod))
            close()
        }
        Section("Theme for ${space.label}")
        if (!model.privateMode && !model.recovering) {
            Option("Edit Zen theme", Glyph.Edit, "Choose colors for this space across devices.") { editing = true }
        }
        Note("These tints override the Zen theme on this device only.", Muted)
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
            model.configure(model.prefs.withTint(id, Tint.DESKTOP).copy(mod = MellowMod()))
            close()
        }
    }
}
