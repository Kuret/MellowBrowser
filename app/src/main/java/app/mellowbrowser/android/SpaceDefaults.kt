package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.*

@Composable
private fun SpaceChoice(title: String, current: Boolean?, inherited: Boolean, set: (Boolean?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val global = if (inherited) "On" else "Off"
    val hint = when (current) { true -> "On"; false -> "Off"; null -> "Default · $global" }
    Option(title, hint = hint, trailing = { Symbol(if (open) Glyph.Up else Glyph.Down, Muted) }) { open = !open }
    if (open) {
        for ((key, label) in listOf(null to "Default · $global", true to "On", false to "Off")) {
            ChoiceLine(label, key == current) { set(key); open = false }
        }
        Line()
    }
}

@Composable
internal fun SpaceDefaults(model: BrowserModel, id: String, close: () -> Unit) {
    val space = model.sidebar.items[id]
    if (space?.kind != "space" || model.privateMode || model.recovering) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val prefs = model.prefs
    val current = prefs.spaces[id] ?: SpacePreferences()
    fun update(rules: SpacePreferences?) {
        if (model.sidebar.items[id]?.kind == "space") model.configure(model.prefs.withSpace(id, rules))
    }
    var choose by remember(id) { mutableStateOf(false) }
    Sheet("Space preferences", close) {
        Section(space.label)
        Note("Defaults follow your browser settings. Saved site choices take priority. Changes stay on this device.", Muted)
        val engine = prefs.engines.find { it.shortcut == current.engine }
        Option("Search engine", Glyph.Find, engine?.label ?: "Default · ${prefs.defaultEngine.label}") { choose = !choose }
        if (choose) {
            ChoiceLine("Default · ${prefs.defaultEngine.label}", engine == null) { update(current.copy(engine = null)); choose = false }
            for (provider in prefs.engines) {
                ChoiceLine(provider.label, provider == engine) { update(current.copy(engine = provider.shortcut)); choose = false }
            }
        }
        SpaceChoice("Search suggestions", current.suggestions, prefs.suggestKey != null) { update(current.copy(suggestions = it)) }
        if (current.suggestions == true) {
            Note("Send what you type to the selected search engine if it offers suggestions.", Muted)
        }
        Line()
        SpaceChoice("Block ads and trackers", current.protect, prefs.protect) { update(current.copy(protect = it)) }
        SpaceChoice("Reject optional cookies", current.rejectCookies, prefs.rejectCookies) { update(current.copy(rejectCookies = it)) }
        SpaceChoice("Request desktop sites", current.desktop, prefs.desktop) { update(current.copy(desktop = it)) }
        SpaceChoice("Preview links to other sites", current.glance, prefs.glance.crossSite) { update(current.copy(glance = it)) }
        Line()
        Option("Use browser defaults", Glyph.Reload, "Reset these preferences for this space.", enabled = id in prefs.spaces) { update(null) }
    }
}
