package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.*
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult

internal class LinkRouter(private val model: BrowserModel) {
    private val sources = mutableStateMapOf<String, LinkRule>()

    fun source(id: String) = sources[id]
    fun retain(sidebar: Sidebar) { sources.keys.retainAll(sidebar.items.keys) }
    fun clear() { sources.clear() }

    fun decision(url: String, once: Destination? = null, inPage: Boolean = false): LinkDecision? {
        val profile = model.profile
        val target = once ?: profile.rule(url)?.destination
        val packages = if (target?.kind == DestinationKind.APP)
            model.links.targets(url).mapTo(mutableSetOf()) { it.component.packageName } else emptySet()
        return profile.route(url, once, inPage, packages, bounced = model.links.bounced(url))
    }

    /** Called only for a foreground user gesture by the Gecko navigation delegate. */
    fun tapped(tab: LiveTab, url: String): GeckoResult<AllowOrDeny>? {
        if (model.panel != null || model.finder != null || !tab.persist) return null
        val choice = decision(url, inPage = true)
        if (Address.domain(tab.page.url) == Address.domain(url)) {
            // Stay in the tab while navigating within the same section or changing an anchor.
            val matching = choice?.rule ?: return null
            if (matching.path.isEmpty() || matching == model.profile.rule(tab.page.url)) return null
        }
        if (choice == null) {
            if (model.tabSettings(tab.id).glance.crossSite && model.profile.site(url).linkApp == null) {
                model.glances.show(url)
                return GeckoResult.deny()
            }
            return model.links.request(url, canRemember = true)
        }
        val target = choice.target
        val active = model.sidebar.active
        if (target.kind == DestinationKind.SPACE && target.id == model.sidebar.current ||
            target.kind == DestinationKind.FOLDER && target.id == active?.folder) return null
        apply(url, choice, external = false)
        return GeckoResult.deny()
    }

    fun incoming(url: String, external: Boolean, once: Destination? = null) {
        val safe = Address.web(url) ?: return
        val choice = decision(safe, once) ?: return
        if (model.glances.current != null && choice.reason == LinkReason.DEFAULT) {
            model.glances.show(safe, external)
            return
        }
        apply(safe, choice, external)
    }

    fun choose(request: Panel.PickSpace, destination: Destination, remember: Boolean, subdomains: Boolean,
        storage: StorageOnce = StorageOnce.DEFAULT) {
        // The panel identity prevents stale callbacks from reopening a link or consuming a newer one.
        if (model.panel !== request) return
        val choice = decision(request.url, destination) ?: return
        if (model.locked(choice.target.id)) {
            return model.locks.request { choose(request, destination, remember, subdomains, storage) }
        }
        model.panel = null
        val opened = apply(request.url, choice, request.external, storage)
        if (opened && remember) {
            val host = Address.domain(request.url) ?: return
            LinkRule.create(host, subdomains, destination)?.let { model.setRule(it) }
        }
    }

    private fun apply(url: String, choice: LinkDecision, external: Boolean,
        storage: StorageOnce = StorageOnce.DEFAULT): Boolean {
        val target = choice.target
        if (model.shielded || model.locked(target.id)) {
            model.locks.request { apply(url, choice, external, storage) }
            return false
        }
        model.dismiss()
        fun fallback(): Boolean {
            model.panel = Panel.PickSpace(url, external, choice.copy(reason = LinkReason.MISSING))
            return false
        }
        when (target.kind) {
            DestinationKind.SPACE, DestinationKind.FOLDER -> {
                val opened = target.open(model.sidebar, url) ?: return fallback()
                model.openInSidebar(opened, storage)
                choice.rule?.let { sources[opened.active!!.id] = it }
            }
            DestinationKind.APP -> {
                val app = model.links.targets(url).firstOrNull { it.component.packageName == target.id }
                    ?: return fallback()
                if (!model.links.launch(url, app)) return fallback()
            }
            DestinationKind.GLANCE -> model.glances.show(url, external)
            DestinationKind.PICKER -> {
                model.panel = Panel.PickSpace(url, external, choice)
                return false
            }
        }
        return true
    }
}

internal fun Destination.label(state: Sidebar, apps: List<AppTarget> = emptyList()): String = when (kind) {
    DestinationKind.SPACE -> state.items[id]?.label ?: "Missing space"
    DestinationKind.FOLDER -> state.items[id]?.let { folder ->
        val labels = mutableListOf(folder.label)
        val seen = mutableSetOf(folder.id)
        var parent = folder.folder
        while (parent != null && seen.add(parent) && labels.size < 12) {
            val ancestor = state.items[parent] ?: break
            labels.add(ancestor.label)
            parent = ancestor.folder
        }
        state.items[folder.space]?.let { labels.add(it.label) }
        labels.asReversed().joinToString(" › ")
    } ?: "Missing folder"
    DestinationKind.GLANCE -> "Glance"
    DestinationKind.PICKER -> "Ask every time"
    DestinationKind.APP -> apps.firstOrNull { it.component.packageName == id }?.name ?: id
}

internal fun LinkDecision.explain(state: Sidebar): String {
    val destination = target.label(state)
    return when (reason) {
        LinkReason.MISSING -> "The saved destination is unavailable. Choose where to open this link."
        LinkReason.BOUNCED -> "An app sent this link back to Mellow Browser. Choose another destination."
        LinkReason.ONCE -> "Just this time · $destination"
        LinkReason.RULE -> "${rule?.key} → $destination"
        LinkReason.DEFAULT -> "Default · $destination"
    }
}
