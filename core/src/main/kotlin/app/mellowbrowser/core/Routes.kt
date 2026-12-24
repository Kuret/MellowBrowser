package app.mellowbrowser.core

import kotlinx.serialization.Serializable

enum class DestinationKind { SPACE, FOLDER, GLANCE, APP, PICKER }

@Serializable
data class Destination(val kind: DestinationKind, val id: String = "") {
    companion object {
        val picker = Destination(DestinationKind.PICKER)
        val glance = Destination(DestinationKind.GLANCE)
        fun space(id: String) = Destination(DestinationKind.SPACE, id)
        fun folder(id: String) = Destination(DestinationKind.FOLDER, id)
        fun app(id: String) = Destination(DestinationKind.APP, id)
    }

    fun available(sidebar: Sidebar, apps: Set<String>): Boolean = when (kind) {
        DestinationKind.PICKER, DestinationKind.GLANCE -> true
        DestinationKind.SPACE -> sidebar.items[id]?.kind == "space"
        DestinationKind.FOLDER -> sidebar.items[id]?.let {
            it.kind == "folder" && !it.live && sidebar.items[it.space]?.kind == "space"
        } == true
        DestinationKind.APP -> id.isNotBlank() && id in apps
    }

    fun open(sidebar: Sidebar, url: String): Sidebar? {
        val owner = when (kind) {
            DestinationKind.SPACE -> id
            DestinationKind.FOLDER -> sidebar.items[id]?.space ?: return null
            else -> return null
        }
        if (!available(sidebar, emptySet()) || Address.web(url) == null) return null
        val opened = sidebar.open(url, owner)
        if (opened === sidebar) return null
        if (kind == DestinationKind.SPACE) return opened
        val tab = opened.active?.id ?: return null
        return opened.move(tab, Shelf.PINNED, owner, id).takeIf { it.active?.folder == id }
    }
}

@Serializable
data class LinkRule(val domain: String, val subdomains: Boolean, val destination: Destination) {
    companion object {
        fun create(host: String, includeSubs: Boolean, destination: Destination): LinkRule? {
            val domain = Address.siteKey(host) ?: return null
            if (includeSubs && !supportsSubdomains(domain)) return null
            return LinkRule(domain, includeSubs, destination)
        }

        fun supportsSubdomains(host: String) =
            '.' in host && !host.startsWith('[') && host.any { it in 'a'..'z' }
    }

    fun matches(host: String): Boolean = domain == host ||
        (subdomains && supportsSubdomains(domain) && host.endsWith(".$domain"))
}

fun Profile.saveRule(rule: LinkRule, previous: String? = null): Profile {
    val safe = LinkRule.create(rule.domain, rule.subdomains, rule.destination) ?: return this
    if (previous != null && previous != safe.domain && safe.domain in routes) return this
    return copy(routes = routes.minus(previous.orEmpty()) + (safe.domain to safe))
}

fun Profile.rule(url: String): LinkRule? {
    val domain = Address.domain(url) ?: return null
    routes[domain]?.takeIf { it.domain == domain }?.let { return it }
    var parent = domain
    while ('.' in parent) {
        parent = parent.substringAfter('.')
        val match = routes[parent] ?: continue
        if (match.domain == parent && match.matches(domain)) return match
    }
    return null
}

enum class LinkReason { ONCE, RULE, DEFAULT, MISSING, BOUNCED }
data class LinkDecision(val target: Destination, val reason: LinkReason, val rule: LinkRule? = null)

/** In-page links without a matching rule keep normal browser navigation. */
fun Profile.route(
    url: String, once: Destination? = null, inPage: Boolean = false,
    apps: Set<String> = emptySet(), bounced: Boolean = false,
): LinkDecision? {
    val address = Address.web(url) ?: return null
    val rule = if (once == null) rule(address) else null
    val destination = once ?: rule?.destination ?: when {
        inPage -> return null
        preferences.glanceFirst -> Destination.glance
        preferences.askForSpace && sidebar.spaces.size > 1 -> Destination.picker
        else -> Destination.space(sidebar.current)
    }
    val reason = when {
        destination.kind == DestinationKind.APP && bounced -> LinkReason.BOUNCED
        !destination.available(sidebar, apps) ||
            (destination.kind == DestinationKind.APP && !address.startsWith("https://", true)) -> LinkReason.MISSING
        once != null -> LinkReason.ONCE
        rule != null -> LinkReason.RULE
        else -> LinkReason.DEFAULT
    }
    val picker = reason == LinkReason.MISSING || reason == LinkReason.BOUNCED
    return LinkDecision(if (picker) Destination.picker else destination, reason, rule)
}
