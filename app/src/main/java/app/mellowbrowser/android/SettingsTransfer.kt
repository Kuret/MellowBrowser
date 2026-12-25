package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.*

internal fun BrowserModel.previewSettings(input: String) {
    if (privateMode || recovering || panel !is Panel.Transfer) return
    val settings = SettingsFile.parse(input)
    if (settings == null) notice("This file isn’t a supported Mellow settings file.")
    else child(Panel.Transfer(settings))
}

@Composable
internal fun SettingsTransfer(model: BrowserModel, file: SettingsFile?, close: () -> Unit) {
    if (model.privateMode || model.recovering) return LaunchedEffect(Unit) { close() }
    val current = model.prefs
    if (file == null) {
        Sheet("Transfer settings", close) {
            Note("Copy the layout, Reader settings, gestures, shortcuts, Glance controls and built-in search engine to another device.")
            Note("The file leaves out browsing data, passwords, accounts, link rules, site settings, space preferences, space locks, Protection and custom search engines.", Muted)
            JsonFiles(model, "settings", "mellow-settings.json", SettingsFile.LIMIT,
                { SettingsFile.from(model.prefs).encode() })
        }
        return
    }
    val next = file.applyTo(current)
    val changes = remember(current, next) { describeChanges(current, next) }
    fun cancel() { model.panel = Panel.Transfer() }
    Sheet("Review settings", ::cancel) {
        if (changes.isEmpty()) Note("These settings already match this device.")
        else {
            for ((title, values) in changes) {
                Section(title)
                Note(values, Bright)
            }
            if (next.defaultEngine != current.defaultEngine && current.suggestKey == FOLLOW_ENGINE) {
                Note("Search suggestions will follow the new search engine.", Muted)
            }
            Primary("Apply settings") {
                if (model.prefs == current && !model.privateMode && !model.recovering) {
                    model.configure(next)
                    model.panel = null
                    model.undo = Undo("Settings imported") {
                        if (model.prefs == next) model.configure(current)
                        else model.notice("Your settings changed after the import.")
                    }
                }
            }
        }
        Option("Cancel", Glyph.Back, click = ::cancel)
    }
}

private fun describeChanges(old: Preferences, new: Preferences): List<Pair<String, String>> = buildList {
    fun value(any: Any) = when (any) {
        is Boolean -> if (any) "On" else "Off"
        is SwipeAction -> any.title
        WideSidebar.OPEN -> "Keep sidebar open"
        WideSidebar.RAIL -> "Collapse to icons"
        WideSidebar.HIDDEN -> "Swipe in from the edge"
        GlanceAction.TAB -> "Open a new tab"
        GlanceAction.PIN -> "Pin to this space"
        GlanceAction.BACKGROUND -> "Open in the background"
        else -> any.toString()
    }
    fun change(title: String, get: (Preferences) -> Any) {
        val before = value(get(old))
        val after = value(get(new))
        if (before != after) add(title to "$before → $after")
    }
    change("Search engine") { it.defaultEngine.label }
    change("Sidebar on right") { it.rightSide }
    change("Hide bottom toolbar") { it.hideBottomToolbar }
    change("Sidebar width") { "${it.railWidth} dp" }
    change("Wide screens") { it.wideSidebar }
    change("Separate Essentials by container") { it.separateEssentials }
    change("Toolbar") { space ->
        if (space.toolbar.isEmpty()) "Default" else space.toolbar.joinToString { it.label }
    }
    change("Reduce motion") { it.reduceMotion }
    change("Reader text size") { it.readerSize }
    change("Essential tile height") { it.mod.tileHeight }
    change("Tab text size") { it.mod.tabSize }
    change("Glance controls on the left") { it.mod.controlsLeft }
    change("Desktop site by default") { it.desktop }
    change("Ask where to open links") { it.askForSpace }
    change("Preview links from other apps") { it.glanceFirst }
    change("Preview links to other sites") { it.glance.crossSite }
    change("Tap outside to dismiss") { it.glance.tapOutside }
    change("Swipe down to dismiss") { it.glance.swipeDown }
    change("Return to the previous app") { it.glance.returnToSource }
    change("Glance quick action") { it.glance.action }
    change("Toolbar swipe") { it.controls.toolbar }
    change("Sidebar swipe") { it.controls.sidebar }
    change("Reverse swipe direction") { it.controls.reverse }
    change("Sidebar edges") { it.controls.edgeLabel }
    for (command in Shortcut.entries) {
        change(command.title) { p ->
            p.controls.binding(command).let { if (it.isEmpty()) "Unassigned" else "Ctrl+$it" }
        }
    }
}
