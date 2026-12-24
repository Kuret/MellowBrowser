package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*
import kotlin.math.roundToInt

@Composable
internal fun BrowserSheets(model: BrowserModel, panel: Panel) {
    val close = { model.panel = null }
    when (panel) {
        Panel.Locks -> SpaceLockSettings(model, close)
        Panel.Menu -> if (model.privateMode) PrivateMenu(model, close) else BrowserMenu(model, close)
        is Panel.Transfer -> SettingsTransfer(model, panel.file, close)
        Panel.Controls -> ControlSettings(model, close)
        Panel.GlanceSettings -> GlanceSettings(model, close)
        Panel.Rules -> LinkRules(model, close)
        is Panel.RouteEditor -> RouteEditor(model, panel)
        is Panel.LiveFolder -> LiveFolderSheet(model, panel.id, close)
        Panel.Split -> SplitSheet(model, close)
        Panel.Passwords -> PasswordManagers(model, close)
        Panel.Diagnostics -> Diagnostics(model, close)
        is Panel.Reader -> Reader(model, panel, close)
        is Panel.Document -> PdfWindow(model, panel, close)
        Panel.Downloads -> DownloadsSheet(model, close)
        Panel.Updates -> UpdatesSheet(model, close)
        Panel.Settings -> SettingsSheet(model, close)
        Panel.Search -> SearchSettings(model, close)
        is Panel.Scan -> ScanQr(model, panel, close)
        is Panel.Scanned -> ScannedLink(model, panel, close)
        is Panel.EngineEditor -> EngineEditor(model, panel.engine)
        Panel.Toolbar -> ToolbarEditor(model, close)
        is Panel.Defaults -> SpaceDefaults(model, panel.space, close)
        is Panel.Appearance -> AppearanceSheet(model, panel.space, close)
        Panel.Sync -> SyncSheet(model, close)
        Panel.SyncPreview -> SyncPreview(model)
        Panel.Site -> SiteSheet(model, close)
        Panel.DesktopSites -> DesktopSites(model, close)
        Panel.Containers -> ContainerSheet(model, close)
        Panel.Protection -> ProtectionSheet(model, close)
        Panel.Extensions -> ExtensionSheet(model, close)
        Panel.Shortcuts -> ShortcutSheet(model)
        Panel.Catalog -> CatalogSheet(model)
        is Panel.AddonDetails -> AddonDetails(model, panel)
        Panel.Devices -> DevicesSheet(model, close)
        Panel.Received -> if (model.sync.canDeliver && !model.privateMode && !model.recovering) {
            ReceivedTabsSheet(model.sync.delivery, { model.panel = Panel.PickSpace(it) }, close)
        } else LaunchedEffect(panel) { close() }
        is Panel.Send -> if (model.canSendTab(panel.id) && model.sidebar.items[panel.id]?.let(model.sidebar::page)?.url == panel.page.url) {
            SendTabSheet(model.sync.delivery, panel.page, close)
        } else LaunchedEffect(panel) { close() }
        Panel.Bookmarks, Panel.History -> LibrarySheet(model, panel == Panel.Bookmarks, close)
        is Panel.TabHistory -> TabHistory(model, panel.tab, close)
        Panel.Archive -> TabArchiveSheet(model, close)
        is Panel.RestoreArchive -> Sheet("Restore in space", close) {
            for (space in model.sidebar.spaces) {
                Option(space.label, leading = { SpaceMark(space) }) { model.restoreArchived(panel.item, space.id) }
            }
        }
        Panel.Closed -> ClosedTabsSheet(model, close)
        is Panel.Reopen -> Sheet("Reopen in space", close) {
            Note("The original space or folder is gone. Choose where to reopen this tab.")
            Note(panel.entry.page.label, Muted)
            for (space in model.sidebar.spaces) {
                Option(space.label, leading = { SpaceMark(space) }) { model.reopen(panel.entry, space.id) }
            }
        }
        Panel.About -> Sheet("Mellow Browser", close) {
            Note("Version ${BuildConfig.VERSION_NAME} · GeckoView $ENGINE_VERSION")
            Note("An independent browser for Android. Mellow Browser is unaffiliated with Mozilla and Zen.", Muted)
            Option("Privacy policy", Glyph.Shield) { model.open(PRIVACY) }
            Option("Source code", Glyph.Out) { model.open(REPOSITORY) }
            Option("Licenses and source notices", Glyph.Info) { model.open("$REPOSITORY/blob/master/THIRD_PARTY_NOTICES.md") }
            Option("Releases", Glyph.Out) { model.open("$REPOSITORY/releases") }
        }
        is Panel.Confirm -> Sheet("Confirm", close) {
            Note(panel.message)
            Primary(panel.label, destructive = true, onClick = panel.action)
            Option("Cancel", click = close)
        }
        is Panel.Link -> LinkSheet(model, panel.url, close)
        is Panel.PickSpace -> SpacePicker(model, panel, close)
        is Panel.Space -> SpaceEditor(model, panel.id, close)
        is Panel.Label -> LabelEditor(model, panel, close)
        is Panel.Move -> MoveSheet(model, panel, close)
        is Panel.Bulk -> TabSelection(model, panel, close)
        is Panel.Actions -> WorkspaceActions(model, panel.id, close)
    }
}

@Composable
private fun BrowserMenu(model: BrowserModel, close: () -> Unit) {
    val tab = model.pool.active
    val current = model.sidebar.active
    Sheet("Mellow Browser", close) {
        if (tab != null && current != null) {
            val page = tab.page
            val saved = model.combinedLibrary.bookmarks.any { it.url == page.url }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ActionIcon(Glyph.Back, "Back", enabled = tab.back, hold = { model.panel = Panel.TabHistory(tab) }) {
                    tab.session.goBack(); close()
                }
                ActionIcon(Glyph.Forward, "Forward", enabled = tab.forward) { tab.session.goForward(); close() }
                ActionIcon(if (tab.progress < 100) Glyph.Close else Glyph.Reload, if (tab.progress < 100) "Stop" else "Reload") {
                    tab.refresh(model.pool)
                    close()
                }
                ActionIcon(Glyph.Bookmark, if (saved) "Remove bookmark" else "Add bookmark",
                    color = if (saved) Peach else Soft) { close(); model.bookmark(page) }
                ActionIcon(Glyph.More, "Tab actions") { model.panel = Panel.Actions(current.id) }
            }
            Line()
            if (current.regular) {
                Option("Pin to space", Glyph.Pin) { model.move(current.id, Shelf.PINNED) }
            }
            if (model.canSendTab(current.id)) Option("Send tab to device", Glyph.Share) {
                model.panel = Panel.Send(current.id, page)
            }
            Option("Tab actions", Glyph.Terminal, page.label) { model.panel = Panel.Actions(current.id) }
            if (model.panes.capacity > 1 || (model.panes.view?.tabs?.size ?: 0) > 1) {
                Option("Split view", Glyph.Grid) { model.panel = Panel.Split }
            }
            val video = model.getApplication<MellowBrowser>().video
            if (video.supported && !tab.session.settings.usePrivateMode && !model.protectedTab(tab.id)) {
                Option(if (tab.inPicture) "Close picture-in-picture" else "Picture-in-picture", Glyph.Out,
                    enabled = !tab.failed) {
                    close()
                    if (tab.inPicture) video.close() else video.request(tab)
                }
            }
            Option("Reader mode", Glyph.Bookmark, enabled = !tab.failed) { model.panel = Panel.Reader(tab) }
            Option("Find in page", Glyph.Find, enabled = !tab.failed) { model.findInPage() }
            SwitchOption("Desktop site", tab.desktop, "Remember this choice for this site.") { model.desktopSite(tab, it); close() }
            Option("Site settings", Glyph.Shield) { model.panel = Panel.Site }
            Line()
        }
        model.updates.offered?.let { release ->
            Option("Update to ${release.version}", Glyph.Reload, color = Peach) { model.panel = Panel.Updates }
        }
        if (model.locks.enabled && !model.restricted) {
            Option("Lock now", Glyph.Locked) { model.locks.lock() }
        }
        Option("New Tab", Glyph.Plus) { model.showFinder() }
        Option("New private tab", Glyph.Locked) { model.privateTabs(newTab = true) }
        if (model.hasPrivate) {
            Option("Private tabs", Glyph.Locked, model.privateCount.toString()) { model.privateTabs() }
            Option("Close all private tabs", Glyph.Trash, color = Danger) { model.closePrivate() }
        }
        if (!model.drawer && !model.docked) Option("Show sidebar", Glyph.RailRight) {
            close()
            model.drawer = true
        }
        Option("Bookmarks", Glyph.Bookmark) { model.panel = Panel.Bookmarks }
        Option("Downloads", Glyph.Down) { model.panel = Panel.Downloads }
        Option("History", Glyph.Clock) { model.panel = Panel.History }
        if (!model.recovering) Option("Archived tabs", Glyph.Folder) { model.panel = Panel.Archive }
        Option("Recently closed", Glyph.Reload, enabled = model.profile.closed.isNotEmpty()) { model.panel = Panel.Closed }
        if (model.sync.canDeliver && !model.recovering) {
            val count = model.sync.delivery.received.size
            Option("Received tabs", Glyph.Down, if (count > 0) "$count waiting" else null) { model.panel = Panel.Received }
        }
        if (model.sync.connected && model.prefs.syncTabs) {
            Option("Tabs from other devices", Glyph.Terminal) { model.panel = Panel.Devices }
        }
        Line()
        Option("Zen Sync", Glyph.Sync, if (model.sync.problem != null) "Needs attention" else null) {
            model.panel = Panel.Sync
        }
        Option("Extensions", Glyph.Addon) { model.panel = Panel.Extensions }
        Option("Protection", Glyph.Shield) { model.panel = Panel.Protection }
        Option("Settings", Glyph.Settings) { model.panel = Panel.Settings }
        Line()
        OpenDocumentOption(model)
        if (tab != null && current != null) DocumentActions(model, tab, close)
    }
}

@Composable
private fun SettingsSheet(model: BrowserModel, close: () -> Unit) {
    val prefs = model.prefs
    Sheet("Settings", close) {
        Option("Zen Sync", Glyph.Sync, if (model.sync.connected) "Connected" else "Connect your Mozilla account") {
            model.panel = Panel.Sync
        }
        Line()
        Option("Bottom toolbar", Glyph.Settings) { model.panel = Panel.Toolbar }
        Option("Gestures and keyboard", Glyph.Settings) { model.panel = Panel.Controls }
        Section("Sidebar")
        Option("Space locks", Glyph.Locked) { model.panel = Panel.Locks }
        Option("Space preferences", Glyph.Settings, model.sidebar.space.label) { model.panel = Panel.Defaults(model.sidebar.current) }
        Option("Appearance", Glyph.Grid, "Space themes and Mellow Mods") { model.panel = Panel.Appearance(model.sidebar.current) }
        SwitchOption("Reduce motion", prefs.reduceMotion) { model.configure(prefs.copy(reduceMotion = it)) }
        SwitchOption("Show on the right", prefs.rightSide) { model.configure(prefs.copy(rightSide = it)) }
        SwitchOption("Separate Essentials by container", prefs.separateEssentials) {
            model.configure(prefs.copy(separateEssentials = it))
        }
        val width = rememberSliderState(prefs.railWidth.toFloat(), steps = 15, trackRange = 220f..380f)
        Section("Width · ${width.value.roundToInt()} dp")
        Slider(width, onValueChange = { width.value = it }, modifier = Modifier.padding(horizontal = 12.dp),
            onValueChangeFinished = { model.configure(prefs.copy(railWidth = width.value.roundToInt())) })
        WideSidebarChoices(model)
        Section("Incoming links")
        Option("Link rules", Glyph.Grid, "Choose where links open for each domain.") { model.panel = Panel.Rules }
        SwitchOption("Preview links in Glance", prefs.glanceFirst,
            "Preview links from other apps before choosing a space. Closing a preview discards its cookies.") {
            model.configure(prefs.copy(glanceFirst = it))
        }
        Option("Glance controls", Glyph.Grid, "Choose how to open, keep and dismiss previews.") { model.panel = Panel.GlanceSettings }
        SwitchOption("Ask where to open links", prefs.askForSpace, "Choose a space for links from other apps.",
            enabled = !prefs.glanceFirst) {
            model.configure(prefs.copy(askForSpace = it))
        }
        Line()
        Option("Search", Glyph.Find, prefs.defaultEngine.label) { model.panel = Panel.Search }
        Line()
        Option("Password managers", Glyph.Locked) { model.panel = Panel.Passwords }
        Option("Desktop sites", Glyph.Terminal) { model.panel = Panel.DesktopSites }
        Option("Temporary containers", Glyph.Clock, prefs.containers.mode.label) { model.panel = Panel.Containers }
        SwitchOption("Remember history", prefs.rememberHistory) { model.configure(prefs.copy(rememberHistory = it)) }
        Option("Protection", Glyph.Shield) { model.panel = Panel.Protection }
        Option("Extensions", Glyph.Addon) { model.panel = Panel.Extensions }
        if (!model.privateMode && !model.recovering) {
            Option("Transfer settings", Glyph.OpenFolder) { model.panel = Panel.Transfer() }
        }
        Option("Diagnostics", Glyph.Info) { model.panel = Panel.Diagnostics }
        Option("Recovery mode", Glyph.Shield, "Start with a blank tab and extensions disabled.") {
            model.panel = Panel.Confirm("Pause sync and start recovery mode? Your current session will be saved.", "Start") {
                model.enterRecovery()
            }
        }
        Option("Browser updates", Glyph.Reload, BuildConfig.VERSION_NAME) { model.panel = Panel.Updates }
        Option("About Mellow Browser", Glyph.Info) { model.panel = Panel.About }
    }
}

@Composable
private fun ProtectionSheet(model: BrowserModel, close: () -> Unit) {
    val tab = model.pool.active
    val prefs = model.prefs
    Sheet("Protection", close) {
        if (tab != null) {
            Option(Address.host(tab.page.url), if (tab.secure) Glyph.Locked else Glyph.Globe,
                if (tab.secure) "Secure connection" else "No verified secure connection") {
                model.showFinder(edit = true)
            }
            Note("Tracking protection blocked ${tab.blocked} ${if (tab.blocked == 1) "request" else "requests"} on this page.", Muted)
            Line()
        }
        SwitchOption("Block ads and trackers", prefs.protect, "Default for sites without an exception.") {
            model.configure(prefs.copy(protect = it))
        }
        SwitchOption("Remove tracking parameters", prefs.stripParameters,
            "Remove known tracking IDs when you follow a link to another site.") {
            model.configure(prefs.copy(stripParameters = it))
        }
        SwitchOption("Reject optional cookies", prefs.rejectCookies,
            "Choose Reject all on supported OneTrust and Cookiebot banners. Mellow leaves other choices to you.") {
            model.configure(prefs.copy(rejectCookies = it))
        }
        if (prefs.rejectCookies && model.pool.protection.available == false) {
            Note("Cookie banner handling couldn’t start.", Danger)
        }
        if (prefs.protect && model.pool.protection.available == false) {
            Note("The extra ad filter couldn’t start. Tracking protection is still on.", Danger)
        }
        for ((host, site) in model.profile.sites.toSortedMap()) {
            val protection = site.protection ?: continue
            Option(host, Glyph.Shield, if (protection) "Always on" else "Off for this site", trailing = {
                ActionIcon(Glyph.Close, "Reset protection for $host") { model.setSite(host, site.copy(protection = null)) }
            }) { model.setSite(host, site.copy(protection = !protection)) }
        }
        Option("Extensions", Glyph.Addon, "Manage uBlock Origin and other extensions.") { model.panel = Panel.Extensions }
        Line()
        Option("Clear cookies and site data", Glyph.Trash, color = Danger) {
            model.panel = Panel.Confirm("Clear cookies, site data and cache for every container? This signs you out of websites.", "Clear") {
                model.clearSiteData()
                close()
            }
        }
    }
}

@Composable
private fun LibrarySheet(model: BrowserModel, saved: Boolean, close: () -> Unit) {
    var search by remember { mutableStateOf("") }
    val combined = model.combinedLibrary
    val pages = if (saved) combined.bookmarks else combined.history
    val result = remember(pages, search) { pages.filter { it.label.contains(search, true) || it.url.contains(search, true) } }
    Sheet(if (saved) "Bookmarks" else "History", close, scroll = false) {
        if (pages.isNotEmpty()) Entry("Search", search) { search = it }
        if (result.isEmpty()) Note(when {
            search.isNotBlank() -> "No matches"
            saved -> "No bookmarks yet"
            else -> "No browsing history"
        }, Muted)
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(result, key = { it.url }) { page ->
                Option(page.label, hint = Address.host(page.url), leading = { SiteMark(page.url) }, trailing = {
                    ActionIcon(Glyph.Close, "Remove", color = Muted) {
                        if (saved) model.bookmark(page) else model.removeVisit(page)
                    }
                }) { model.open(page.url) }
            }
        }
        if (!saved && (model.profile.history.isNotEmpty() || model.profile.closed.isNotEmpty())) {
            Option("Clear local history", Glyph.Trash, color = Danger) {
                model.panel = Panel.Confirm("Clear local history and recently closed tabs? Synced visits will stay in Firefox Sync.", "Clear") {
                    model.forget()
                    close()
                }
            }
        }
    }
}

@Composable
private fun ClosedTabsSheet(model: BrowserModel, close: () -> Unit) {
    val recent = model.profile.closed
    Sheet("Recently closed", close, scroll = false) {
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(recent) { entry ->
                val space = model.sidebar.items[entry.owner]
                val folder = model.sidebar.items[entry.tab.folder]
                val hint = listOfNotNull(space?.label, folder?.label, Address.host(entry.page.url))
                Option(entry.page.label, hint = hint.joinToString("  ·  "), leading = { SiteMark(entry.page.url) }) {
                    model.reopen(entry)
                }
            }
        }
        Option("Clear recently closed tabs", Glyph.Trash, color = Danger) {
            model.clearClosed()
            close()
        }
    }
}

@Composable
private fun DevicesSheet(model: BrowserModel, close: () -> Unit) {
    val devices = model.library.snapshot.devices
    Sheet("Tabs from other devices", close, scroll = false) {
        if (devices.isEmpty()) Note("No synced tabs yet", Muted)
        LazyColumn(Modifier.weight(1f, fill = false)) {
            devices.forEach { device ->
                item { Section(device.device) }
                items(device.tabs) { page ->
                    Option(page.label, hint = Address.host(page.url), leading = { SiteMark(page.url) }) {
                        model.open(page.url)
                    }
                }
            }
        }
        Primary("Sync now", enabled = !model.sync.busy, onClick = model.sync::sync)
    }
}
