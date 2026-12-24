package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.*

internal val TemporaryMode.label get() = when (this) {
    TemporaryMode.OFF -> "Off"
    TemporaryMode.ALLOWLIST -> "Allowlist"
    TemporaryMode.BLOCKLIST -> "Blocklist"
}

@Composable
internal fun ContainerSheet(model: BrowserModel, close: () -> Unit) {
    val prefs = model.prefs
    val policy = prefs.containers
    fun update(next: ContainerRules) = model.configure(prefs.copy(containers = next))
    Sheet("Temporary containers", close) {
        Note("Each temporary tab gets its own cookies and site storage. Pop-ups can share them. Mellow clears the data when you close the last tab that uses it.")
        Note("Pages still appear in history and sync if enabled. Use a private tab to keep them out of both.", Muted)
        for (mode in TemporaryMode.entries) ChoiceLine(mode.label, policy.mode == mode) {
            update(policy.copy(mode = mode))
        }
        if (policy.mode == TemporaryMode.OFF) {
            Note("You can still open a link in a temporary container from its menu.", Muted)
            return@Sheet
        }
        Line()
        val allowed = policy.mode == TemporaryMode.ALLOWLIST
        Note(if (allowed) "Only listed domains keep site data. All other domains use temporary containers."
            else "Only listed domains use temporary containers. All other domains keep site data.")
        Note("Rules apply on the next page load. Add subdomains separately.", Muted)
        var input by remember(policy.mode) { mutableStateOf("") }
        val host = Address.siteKey(input)
        val addable = host != null && host !in policy.listed
        fun add() {
            if (!addable) return
            update(policy.listed(input, true))
            input = ""
        }
        Entry("Domain", input, 255, done = ::add) { input = it }
        Primary("Add domain", enabled = addable, onClick = ::add)
        if (input.isNotEmpty() && host == null) Note("Enter a domain such as example.org.", Muted)
        if (host in policy.listed) Note("This domain is already listed.", Muted)
        for (domain in policy.listed.sorted()) {
            Option(domain, if (allowed) Glyph.Globe else Glyph.Clock, trailing = {
                ActionIcon(Glyph.Close, "Remove $domain") { update(policy.listed(domain, false)) }
            }) { update(policy.listed(domain, false)) }
        }
    }
}

@Composable
internal fun ContainerActions(model: BrowserModel, tab: LiveTab, host: String) {
    val policy = model.prefs.containers
    val temporary = tab.temporary != null
    if (temporary) Note("Temporary container · Mellow clears site data when you close the last tab that uses this container.", Peach)
    if (temporary) {
        Option("Use this space’s cookies once", Glyph.Globe, "Open $host in a new tab using this space’s cookies.") {
            model.open(tab.page.url, storage = StorageOnce.PERSISTENT)
        }
    } else {
        Option("Open in temporary container", Glyph.Clock, "Open a new tab with separate cookies.") {
            model.open(tab.page.url, storage = StorageOnce.TEMPORARY)
        }
    }
    if (policy.mode != TemporaryMode.OFF) {
        val listed = host in policy.listed
        SwitchOption("Include in ${policy.mode.label.lowercase()}", listed,
            if (policy.mode == TemporaryMode.ALLOWLIST) "Let $host keep data on future visits."
            else "Use a temporary container for $host on future visits.") {
            model.configure(model.prefs.copy(containers = policy.listed(host, it)))
        }
    }
    Option("Temporary containers", Glyph.Settings, policy.mode.label) { model.panel = Panel.Containers }
}
