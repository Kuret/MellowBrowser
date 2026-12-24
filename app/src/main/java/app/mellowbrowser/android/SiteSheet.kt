package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.*

@Composable
internal fun SiteSheet(model: BrowserModel, close: () -> Unit) {
    val tab = model.pool.active
    val host = tab?.let { Address.domain(it.page.url) }
    if (tab == null || host == null) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val permissions = model.pool.permissions
    LaunchedEffect(tab, tab.page.url) { permissions.refresh(tab) }
    val space = model.sidebar.space
    val site = model.profile.site(tab.page.url)
    val context = when {
        model.privateMode -> "Private"
        tab.temporary != null -> "Temporary"
        else -> containerOptions(model.sidebar)[tab.container] ?: tab.container ?: "Default"
    }
    Sheet("Site settings", close) {
        Note(Address.origin(tab.page.url) ?: host, Bright)
        Note(if (tab.secure) "Secure connection" else "No verified secure connection", if (tab.secure) Soft else Peach)
        Note("Space · ${space.label}\nContainer · $context", Muted)
        Line()
        if (model.privateMode) {
            Note("Private browsing · Tracking protection is on", Soft)
            SwitchOption("Desktop site", tab.desktop, "For this private session.") { model.desktopSite(tab, it) }
            SitePermissionsList(permissions, tab)
            return@Sheet
        }
        SwitchOption("Block ads and trackers", tab.protected,
            if (site.protection == null) "Using your default setting." else "Saved for $host.") {
            model.setSite(host, site.copy(protection = it))
        }
        if (model.tabSettings(tab.id).rejectCookies) {
            SwitchOption("Reject optional cookies", !site.keepBanners, "On supported banners for $host.") {
                model.setSite(host, site.copy(keepBanners = !it))
            }
        }
        if (tab.protected) Note("Requests blocked by tracking protection · ${tab.blocked}", Muted)
        if (site.protection != null) Option("Use default protection", Glyph.Reload) {
            model.setSite(host, site.copy(protection = null))
        }
        SwitchOption("Desktop site", tab.desktop, if (tab.desktopOverride != null) "Just for this visit." else
            "Remember this choice for $host.") { model.desktopSite(tab, it) }
        Option(if (tab.desktopOverride != null) "Use saved site setting" else if (tab.desktop)
            "Mobile site for this visit" else "Desktop site for this visit", Glyph.Terminal) {
            model.pool.desktopOnce(tab, if (tab.desktopOverride == null) !tab.desktop else null)
            close()
        }
        Line()
        Option("Open in app", Glyph.Out, when (site.linkApp) {
            null -> "Ask when a link to another site can open in an app."
            "" -> "Always stay in Mellow Browser"
            else -> site.linkApp
        }) {
            close()
            model.links.manual(tab.page.url, tab.persist)
        }
        if (site.linkApp != null) Option("Forget app choice", Glyph.Reload) {
            model.setSite(host, site.copy(linkApp = null))
        }
        SiteRouting(model, tab, host)
        ContainerActions(model, tab, host)
        SitePermissionsList(permissions, tab)
        Option("Forget site settings", Glyph.Reload, "Keep link rules, cookies and site data.") {
            permissions.revoke(tab)
            tab.desktopOverride = null
            model.setSite(host, SiteSettings())
            model.pool.desktopOnce(tab, null)
            close()
        }
        Option("Clear site data", Glyph.Trash, color = Danger) {
            model.panel = Panel.Confirm("Clear cookies, cache and site data for $host in every container? You may be signed out. Open pages can store new data.", "Clear") {
                model.clearHost(host)
                close()
            }
        }
    }
}

@Composable
private fun SitePermissionsList(permissions: SitePermissions, tab: LiveTab) {
    Section("Permissions")
    val blocked = permissions.blocked(tab)
    val granted = tab.grants
    if (blocked.isEmpty() && granted.isEmpty()) Note("Sites ask when they need access.", Muted)
    for (access in (blocked + granted).distinct()) {
        val label = access.label.replaceFirstChar(Char::uppercase)
        Option(label, Glyph.Shield, if (access in granted) "Allowed for this page" else "Blocked",
            trailing = {
                ActionIcon(Glyph.Close, "Reset $label") { permissions.revoke(tab, access) }
            }) { permissions.revoke(tab, access) }
    }
}

@Composable
internal fun DesktopSites(model: BrowserModel, close: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val key = Address.siteKey(text)
    fun add() {
        if (key == null) return
        model.setSite(key, (model.profile.sites[key] ?: SiteSettings()).copy(desktop = true))
        text = ""
    }
    Sheet("Desktop sites", close) {
        SwitchOption("Request desktop sites by default", model.prefs.desktop) {
            model.configure(model.prefs.copy(desktop = it))
        }
        Note("Site choices override the space setting. Each subdomain has its own setting.")
        Entry("Domain", text, 255, done = ::add) { text = it }
        Primary("Add domain", key != null, onClick = ::add)
        for ((host, site) in model.profile.sites.toSortedMap()) {
            if (site.desktop != null) {
                Option(host, Glyph.Terminal, if (site.desktop == true) "Desktop" else "Mobile", trailing = {
                    ActionIcon(Glyph.Close, "Forget $host") { model.setSite(host, site.copy(desktop = null)) }
                }) { model.setSite(host, site.copy(desktop = null)) }
            }
        }
    }
}
