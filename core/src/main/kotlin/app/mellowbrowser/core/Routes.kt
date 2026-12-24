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
data class LinkRule(
    val domain: String,
    val subdomains: Boolean,
    val destination: Destination,
    val path: String = "",
    val httpsOnly: Boolean = false,
) {
    // Unqualified domains keep their original keys, including in old profiles.
    val key get() = (if (httpsOnly) "https://" else "") + domain + path

    companion object {
        fun create(host: String, includeSubs: Boolean, destination: Destination,
                   pattern: String = "", httpsOnly: Boolean = false): LinkRule? {
            val domain = Address.siteKey(host) ?: return null
            if (includeSubs && !supportsSubdomains(domain)) return null
            val path = normalizePattern(pattern) ?: return null
            return LinkRule(domain, includeSubs, destination, path, httpsOnly)
        }

        fun supportsSubdomains(host: String) =
            '.' in host && !host.startsWith('[') && host.any { it in 'a'..'z' }

        fun normalizePattern(input: String): String? {
            val value = input.trim()
            if (value.isEmpty()) return ""
            if (!value.startsWith('/') || value.startsWith("//") || '#' in value ||
                value.length > 512 || value.count { it == '*' } > 12 || "**" in value) return null
            val prefix = "https://example.org"
            val path = Address.web(prefix + value)?.removePrefix(prefix) ?: return null
            return path.takeIf { it.length <= 512 && it.substringBefore('?').split('/').none { part ->
                part == "." || part == ".."
            } }
        }
    }

    fun matches(host: String): Boolean = domain == host ||
        (subdomains && supportsSubdomains(domain) && host.endsWith(".$domain"))

    internal fun accepts(host: String, uri: java.net.URI): Boolean {
        if (!matches(host) || httpsOnly && !uri.scheme.equals("https", true)) return false
        if (path.isEmpty()) return true
        val request = uri.rawPath.orEmpty().ifEmpty { "/" }
        if ('?' !in path) return glob(path, request)
        val query = uri.rawQuery ?: return false
        return glob(path.substringBefore('?'), request) && glob(path.substringAfter('?'), query)
    }
}

// '*' matches text inside a single URL component. All other characters are literal.
private fun glob(pattern: String, value: String): Boolean {
    if ('*' !in pattern) return pattern == value
    val pieces = pattern.split('*')
    if (!value.startsWith(pieces.first()) || !value.endsWith(pieces.last())) return false
    var offset = pieces.first().length
    for (i in 1 until pieces.lastIndex) {
        val at = value.indexOf(pieces[i], offset)
        if (at < 0) return false
        offset = at + pieces[i].length
    }
    return offset <= value.length - pieces.last().length
}

fun Profile.saveRule(rule: LinkRule, previous: String? = null): Profile {
    val safe = LinkRule.create(rule.domain, rule.subdomains, rule.destination, rule.path, rule.httpsOnly) ?: return this
    if (previous != null && previous != safe.key && safe.key in routes) return this
    return copy(routes = routes.minus(previous.orEmpty()) + (safe.key to safe))
}

private val specificity = compareBy<LinkRule>(
    { it.domain.length }, { it.path.isNotEmpty() }, { '*' !in it.path.substringBefore('?') },
    { it.path.count { c -> c != '*' } }, { -it.path.count { c -> c == '*' } }, { it.httpsOnly },
).thenByDescending { it.key }

fun Profile.rule(url: String): LinkRule? {
    if (routes.isEmpty()) return null
    val safe = Address.web(url) ?: return null
    val uri = java.net.URI(safe)
    val host = uri.host.lowercase().trimEnd('.')
    return routes.asSequence().filter { (key, rule) -> key == rule.key && rule.accepts(host, uri) }
        .map { it.value }.maxWithOrNull(specificity)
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
