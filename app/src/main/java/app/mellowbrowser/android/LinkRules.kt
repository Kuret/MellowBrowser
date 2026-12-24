package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.*

@Composable
internal fun LinkRules(model: BrowserModel, close: () -> Unit) {
    val profile = model.profile
    var sample by remember { mutableStateOf("") }
    var tested by remember { mutableStateOf<String?>(null) }
    Sheet("Link rules", close) {
        Note("Choose where to open links from other apps, websites and QR codes. Mellow checks the closest matching domain first. An exact path beats a wildcard. For patterns with wildcards, more matching text wins.", Muted)
        Option("Add a rule", Glyph.Plus) { model.panel = Panel.RouteEditor() }
        Entry("Test a link", sample, 2048) { sample = it; tested = null }
        Option("Check destination", Glyph.Enter, "Checks your rules without opening the link.", enabled = sample.isNotBlank()) {
            val url = Address.typed(sample)
            tested = url?.let { model.routing.decision(it)?.explain(profile.sidebar) }
                ?: "Enter a domain or a web address."
        }
        tested?.let { Note(it, Peach) }
        if (profile.routes.isNotEmpty()) {
            Line()
            for ((key, rule) in profile.routes.toSortedMap()) {
                val name = if (rule.subdomains) "$key and subdomains" else key
                Option(name, Glyph.Globe, rule.destination.label(profile.sidebar)) {
                    model.panel = Panel.RouteEditor(rule.domain, old = key)
                }
            }
        }
    }
}

@Composable
private fun DestinationList(
    model: BrowserModel, url: String?, selected: Destination?, allowPicker: Boolean,
    choose: (Destination) -> Unit,
) {
    val state = model.sidebar
    val apps = remember(url) { url?.let(model.links::targets).orEmpty() }
    var showFolders by remember { mutableStateOf(selected?.kind == DestinationKind.FOLDER) }
    val hasFolders = remember(state.items) { state.items.values.any { it.kind == "folder" && !it.live } }
    @Composable fun check(choice: Destination) {
        if (choice == selected) Symbol(Glyph.Check, Peach)
    }
    for (space in state.spaces) {
        val choice = Destination.space(space.id)
        Option(space.label, leading = { SpaceMark(space) }, trailing = { check(choice) }) { choose(choice) }
    }
    if (hasFolders) {
        Option("Pin to folder", Glyph.Folder, "Opens a pinned tab in that folder’s space.",
            trailing = { Symbol(if (showFolders) Glyph.Up else Glyph.Down, Muted) }) { showFolders = !showFolders }
        if (showFolders) {
            val choices = remember(state.items) {
                state.items.values.filter { it.kind == "folder" && !it.live && it.space in state.items }
                    .map { Destination.folder(it.id) }.sortedBy { it.label(state) }
            }
            for (choice in choices) {
                Option(choice.label(state), Glyph.Pin, trailing = { check(choice) }) { choose(choice) }
            }
        }
    }
    Option("Open in Glance", Glyph.Out, trailing = { check(Destination.glance) }) { choose(Destination.glance) }
    if (allowPicker) {
        Option("Ask every time", Glyph.Grid, trailing = { check(Destination.picker) }) { choose(Destination.picker) }
    }
    if (apps.isNotEmpty()) {
        Section("Installed apps")
        for (app in apps) {
            val choice = Destination.app(app.component.packageName)
            Option(app.name, Glyph.Out, app.component.packageName, trailing = { check(choice) }) { choose(choice) }
        }
    }
}

@Composable
internal fun RouteEditor(model: BrowserModel, request: Panel.RouteEditor) {
    val existing = request.old?.let { model.profile.routes[it] }
    var name by remember { mutableStateOf(request.domain) }
    val domain = Address.siteKey(name)
    val subs = domain != null && LinkRule.supportsSubdomains(domain)
    var include by remember { mutableStateOf(existing?.subdomains ?: false) }
    var destination by remember { mutableStateOf(existing?.destination ?: Destination.picker) }
    var path by remember { mutableStateOf(existing?.path.orEmpty()) }
    var secure by remember { mutableStateOf(existing?.httpsOnly ?: false) }
    val rule = domain?.let { LinkRule.create(it, subs && include, destination, path, secure) }
    val address = domain?.let {
        request.url?.takeIf { Address.domain(it) == domain } ?: "https://$domain/"
    }
    val duplicate = rule != null && rule.key != request.old && rule.key in model.profile.routes
    val available = remember(address, destination, model.sidebar.items) {
        val apps = if (address != null && destination.kind == DestinationKind.APP)
            model.links.targets(address).map { it.component.packageName }.toSet() else emptySet()
        destination.available(model.sidebar, apps)
    }
    val valid = rule != null && !duplicate && available
    fun finish() { model.panel = Panel.Rules }
    Sheet(if (existing == null) "Add a link rule" else "Edit link rule", ::finish) {
        Entry("Domain", name, 253, focus = name.isEmpty()) { name = it }
        when {
            duplicate -> Note("A rule already exists for this pattern.", Danger)
            name.isNotEmpty() && domain == null -> Note("Enter a domain without a path, port or wildcard.", Danger)
            name.isNotBlank() && domain != name -> Note(domain.orEmpty(), Muted)
        }
        if (subs) SwitchOption("Include subdomains", include) { include = it }
        SwitchOption("HTTPS only", secure) { secure = it }
        Entry("Path pattern (optional)", path, 512) { path = it }
        Note("Use /work/* for a section or /search?q=* to match a query. Paths are case-sensitive. Leave this blank to match every page.", Muted)
        if (LinkRule.normalizePattern(path) == null) {
            Note("Start with / and leave out the domain, fragment and consecutive wildcards.", Danger)
        }
        Section("Destination")
        DestinationList(model, address, destination, allowPicker = true) { destination = it }
        if (!available) Note("This destination is unavailable. Choose another one.", Danger)
        Primary("Save rule", enabled = valid) {
            if (valid && rule != null) {
                model.setRule(rule, request.old)
                finish()
            }
        }
        if (existing != null) Option("Forget rule", Glyph.Trash, color = Danger) {
            model.forgetRule(existing.key)
            finish()
        }
    }
}

@Composable
internal fun SpacePicker(model: BrowserModel, request: Panel.PickSpace, close: () -> Unit) {
    var save by remember { mutableStateOf(false) }
    var subs by remember { mutableStateOf(false) }
    val host = Address.domain(request.url).orEmpty()
    val decision = request.decision
    val policy = model.prefs.containers
    var once by remember { mutableStateOf(StorageOnce.DEFAULT) }
    Sheet("Choose destination", { if (model.panel === request) close() }) {
        Note(Address.host(request.url))
        if (decision != null && decision.reason != LinkReason.DEFAULT) Note(decision.explain(model.sidebar), Muted)
        SwitchOption("Remember for this site", save,
            when {
                decision?.rule?.path?.isNotEmpty() == true -> "This saves a domain rule. More specific patterns still take priority."
                host in model.profile.routes -> "Replaces the saved rule for $host."
                else -> "Leave off to choose just this once."
            }) { save = it }
        if (save && LinkRule.supportsSubdomains(host)) {
            SwitchOption("Include subdomains", subs) { subs = it }
        }
        if (!model.privateMode) {
            val default = policy.temporary(request.url)
            val temporary = if (once == StorageOnce.DEFAULT) default else once == StorageOnce.TEMPORARY
            SwitchOption("Temporary container", temporary, "Applies only to this tab in the selected space or folder.") {
                once = if (it == default) StorageOnce.DEFAULT else if (it) StorageOnce.TEMPORARY else StorageOnce.PERSISTENT
            }
        }
        DestinationList(model, request.url, null, allowPicker = false) { choice ->
            model.routing.choose(request, choice, save, subs, once)
        }
    }
}

@Composable
internal fun SiteRouting(model: BrowserModel, tab: LiveTab, host: String) {
    val url = tab.page.url
    val rule = model.profile.rule(url)
    val matched = model.routing.source(tab.id)
    if (matched != null) Note("Matched ${matched.key} → ${matched.destination.label(model.sidebar)}", Muted)
    Option("Link rule", Glyph.Grid, rule?.let { "${it.key} → ${it.destination.label(model.sidebar)}" } ?: "Use defaults") {
        model.panel = Panel.RouteEditor(host, old = rule?.takeIf { it.domain == host }?.key ?: model.profile.routes[host]?.key, url)
    }
    if (rule != null && rule.domain != host) {
        Option("Edit rule for ${rule.key}", Glyph.Edit) {
            model.panel = Panel.RouteEditor(rule.domain, rule.key)
        }
    }
    Option("Open somewhere else", Glyph.Out, "Choose a destination for this address.") {
        model.panel = Panel.PickSpace(url)
    }
}
