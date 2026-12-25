package app.mellowbrowser.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*
import kotlin.math.roundToInt

internal enum class SettingsSection(val title: String) {
    LAYOUT("Appearance and layout"),
    TABS("Tabs and spaces"),
    EDGES("Sidebar edges"),
    LINKS("Links and sites"),
    PRIVACY("Privacy and security"),
    DATA("Data and recovery"),
    ARCHIVE("Auto-archive"),
}

@Composable
private fun SettingsLink(title: String, icon: Glyph, hint: String? = null, open: () -> Unit) {
    Option(title, icon, hint, trailing = { Symbol(Glyph.Chevron, Muted, 16.dp) }, click = open)
}

@Composable
internal fun SettingsSheet(model: BrowserModel, close: () -> Unit) {
    val sync = model.sync
    val status = when {
        sync.problem != null -> "Needs attention"
        !sync.connected -> "Connect your Mozilla account"
        sync.suspended || model.prefs.syncMode == SyncMode.PAUSED -> "Paused"
        sync.busy -> "Syncing…"
        model.prefs.syncMode == SyncMode.TWO_WAY -> "Two-way sync"
        else -> "Download only"
    }
    Sheet("Settings", close) {
        SettingsIndex(status, model.prefs.defaultEngine.label, model.updates.offered?.version, model::child)
    }
}

@Composable
internal fun SettingsIndex(sync: String, engine: String, update: String?, open: (Panel) -> Unit) {
    @Composable fun section(page: SettingsSection, icon: Glyph, hint: String? = null) {
        SettingsLink(page.title, icon, hint) { open(Panel.SettingsPage(page)) }
    }

    Column(Modifier.fillMaxWidth().background(Selected, SmallCorner)) {
        Option("Zen Sync", hint = sync, leading = { Symbol(Glyph.Sync, Peach, 20.dp) },
            trailing = { Symbol(Glyph.Chevron, Muted, 16.dp) }) { open(Panel.Sync) }
    }
    Section("Browser")
    section(SettingsSection.LAYOUT, Glyph.RailLeft, "Themes, sidebar and toolbar")
    section(SettingsSection.TABS, Glyph.Grid, "Essentials and auto-archive")
    SettingsLink("Gestures and keyboard", Glyph.Settings) { open(Panel.Controls) }
    SettingsLink("Search", Glyph.Find, engine) { open(Panel.Search) }
    section(SettingsSection.LINKS, Glyph.Globe, "Glance, link rules and desktop sites")
    section(SettingsSection.PRIVACY, Glyph.Shield, "Protection, passwords and containers")
    SettingsLink("Extensions", Glyph.Addon) { open(Panel.Extensions) }
    Line()
    Section("System")
    section(SettingsSection.DATA, Glyph.OpenFolder, "Transfer settings and diagnostics")
    SettingsLink("Browser updates", Glyph.Reload, update?.let { "Version $it available" } ?: BuildConfig.VERSION_NAME) {
        open(Panel.Updates)
    }
    SettingsLink("About Mellow Browser", Glyph.Info) { open(Panel.About) }
}

@Composable
internal fun SettingsPage(model: BrowserModel, page: SettingsSection, close: () -> Unit) {
    val prefs = model.prefs
    Sheet(page.title, close) {
        when (page) {
            SettingsSection.LAYOUT -> LayoutSettings(model, prefs)
            SettingsSection.EDGES -> EdgeSettings(model, prefs, close)
            SettingsSection.TABS -> {
                SettingsLink("Space preferences", Glyph.Settings, model.sidebar.space.label) {
                    model.child(Panel.Defaults(model.sidebar.current))
                }
                SwitchOption("Separate Essentials by container", prefs.separateEssentials) {
                    model.configure(prefs.copy(separateEssentials = it))
                }
                Line()
                AutoArchiveLink(model)
            }
            SettingsSection.ARCHIVE -> AutoArchiveChoices(model, close)
            SettingsSection.LINKS -> {
                SettingsLink("Link rules", Glyph.Out, "Choose where links open for each domain.") { model.child(Panel.Rules) }
                SettingsLink("Glance controls", Glyph.Grid, "Link previews and quick actions") { model.child(Panel.GlanceSettings) }
                SwitchOption("Ask where to open links", prefs.askForSpace,
                    if (prefs.glanceFirst) "Turn off “Links from other apps” in Glance controls to choose a space."
                    else "Choose a space for links from other apps.", enabled = !prefs.glanceFirst) {
                    model.configure(prefs.copy(askForSpace = it))
                }
                Line()
                SettingsLink("Desktop sites", Glyph.Terminal) { model.child(Panel.DesktopSites) }
            }
            SettingsSection.PRIVACY -> {
                SettingsLink("Protection", Glyph.Shield, "Ads, trackers and cookies") { model.child(Panel.Protection) }
                SettingsLink("Temporary containers", Glyph.Clock, prefs.containers.mode.label) { model.child(Panel.Containers) }
                SwitchOption("Remember history", prefs.rememberHistory) { model.configure(prefs.copy(rememberHistory = it)) }
                Line()
                SettingsLink("Password managers", Glyph.Locked) { model.child(Panel.Passwords) }
                SettingsLink("Space locks", Glyph.Locked) { model.child(Panel.Locks) }
            }
            SettingsSection.DATA -> {
                if (!model.privateMode && !model.recovering) {
                    SettingsLink("Transfer settings", Glyph.OpenFolder) { model.child(Panel.Transfer()) }
                }
                SettingsLink("Diagnostics", Glyph.Info) { model.child(Panel.Diagnostics) }
                Line()
                Option("Recovery mode", Glyph.Shield, "Start with a blank tab and extensions disabled.") {
                    model.panel = Panel.Confirm("Pause sync and start recovery mode? Your current session will be saved.", "Start") {
                        model.enterRecovery()
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutSettings(model: BrowserModel, prefs: Preferences) {
    SettingsLink("Space themes and Mellow Mods", Glyph.Grid, model.sidebar.space.label) {
        model.child(Panel.Appearance(model.sidebar.current))
    }
    SwitchOption("Reduce motion", prefs.reduceMotion) { model.configure(prefs.copy(reduceMotion = it)) }
    Line()
    Section("Toolbar")
    SwitchOption("Hide bottom toolbar", prefs.controls.edge && prefs.hideBottomToolbar,
        if (prefs.controls.edge) "Swipe in from an edge to reach the address bar and menu."
        else "Turn on Sidebar edges first.", enabled = prefs.controls.edge) {
        model.configure(prefs.copy(hideBottomToolbar = it))
    }
    SettingsLink("Bottom toolbar", Glyph.Settings, "Choose and reorder buttons") { model.child(Panel.Toolbar) }
    Line()
    Section("Sidebar")
    EdgeSettingsLink(model)
    SwitchOption("Show on the right", prefs.rightSide, "Default side when you open the sidebar with a button.") {
        model.configure(prefs.copy(rightSide = it))
    }
    val width = rememberSliderState(prefs.railWidth.toFloat(), steps = 15, trackRange = 220f..380f)
    Section("Width · ${width.value.roundToInt()} dp")
    Slider(width, onValueChange = { width.value = it },
        modifier = Modifier.padding(horizontal = 12.dp).semantics { contentDescription = "Sidebar width" },
        onValueChangeFinished = { model.configure(prefs.copy(railWidth = width.value.roundToInt())) })
    WideSidebarChoices(model)
}

@Composable
internal fun EdgeSettingsLink(model: BrowserModel) {
    SettingsLink(SettingsSection.EDGES.title, Glyph.RailRight, model.prefs.controls.edgeLabel) {
        model.child(Panel.SettingsPage(SettingsSection.EDGES))
    }
}

@Composable
private fun EdgeSettings(model: BrowserModel, prefs: Preferences, close: () -> Unit) {
    val controls = prefs.controls
    Note("Swipe in from an edge to open the sidebar over the page. Swipe in again from either edge to go back one page without closing the sidebar. Tap outside to close it.", Muted)
    for (side in SidebarEdge.entries) {
        ChoiceLine(side.title, controls.edge && side == controls.edgeSide) {
            model.configure(prefs.copy(controls = controls.copy(edge = true, edgeSide = side)))
            close()
        }
    }
    ChoiceLine("Off", !controls.edge) {
        model.configure(prefs.copy(controls = controls.copy(edge = false), hideBottomToolbar = false))
        close()
    }
    Line()
    Note("To keep Android’s Back gesture on one edge, choose the other edge. On wide screens, swipe from the opposite edge to move a docked sidebar.", Muted)
}
