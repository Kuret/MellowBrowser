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
    val space = model.sidebar.space
    val site = model.profile.site(tab.page.url)
    val context = containerOptions(model.sidebar)[tab.container] ?: tab.container ?: "Default"
    Sheet("Site settings", close) {
        Note(Address.origin(tab.page.url) ?: host, Bright)
        Note(if (tab.secure) "Secure connection" else "No verified secure connection", if (tab.secure) Soft else Peach)
        Note("Space · ${space.label}\nContainer · $context", Muted)
        Line()
        SwitchOption("Block ads and trackers", tab.protected,
            if (site.protection == null) "Using your default setting." else "Saved for $host.") {
            model.setSite(host, site.copy(protection = it))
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
        Option("Forget site settings", Glyph.Reload, "Keep cookies and site data.") {
            tab.desktopOverride = null
            model.setSite(host, SiteSettings())
            model.pool.desktopOnce(tab, null)
            close()
        }
        Option("Clear site data", Glyph.Trash, color = Danger) {
            model.panel = Panel.Confirm("Clear cookies, cache and data for $host in every container? You may be signed out. Open pages can store new data.", "Clear") {
                model.clearHost(host)
                close()
            }
        }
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
        Note("Turning on Desktop site in the menu adds the current domain here. Each subdomain has its own setting.")
        Entry("Domain", text, 255, done = ::add) { text = it }
        Primary("Add domain", key != null, onClick = ::add)
        for ((host, site) in model.profile.sites.toSortedMap()) {
            if (site.desktop == true) {
                Option(host, Glyph.Terminal, trailing = {
                    ActionIcon(Glyph.Close, "Forget $host") { model.setSite(host, site.copy(desktop = null)) }
                }) { model.setSite(host, site.copy(desktop = null)) }
            }
        }
    }
}
