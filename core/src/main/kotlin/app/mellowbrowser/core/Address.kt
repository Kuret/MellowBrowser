package app.mellowbrowser.core

import java.net.IDN
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

enum class SearchEngine(val label: String, private val base: String) {
    DUCK("DuckDuckGo", "https://duckduckgo.com/?q="),
    GOOGLE("Google", "https://www.google.com/search?q="),
    KAGI("Kagi", "https://kagi.com/search?q="),
    BRAVE("Brave", "https://search.brave.com/search?q=");

    fun search(query: String) = base + URLEncoder.encode(query, "UTF-8")
}

object Address {
    /** This boundary applies to external intents, history and synced records, too. */
    fun web(raw: String): String? {
        if (raw.length !in 1..16_384 || raw.any { it.isISOControl() || it == '\\' }) return null
        return runCatching {
            val url = URI(raw.trim().replace(" ", "%20"))
            if (!url.scheme.equals("https", true) && !url.scheme.equals("http", true)) return null
            val authority = url.rawAuthority ?: return null
            if (authority.contains('@') || authority.contains('%')) return null
            val ascii = if (url.host != null) authority else {
                val host = authority.substringBefore(':')
                IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES) + authority.removePrefix(host)
            }
            val safe = URI(url.toString().replaceFirst("//$authority", "//$ascii"))
            if (safe.host.isNullOrEmpty() || safe.port !in -1..65535 || safe.rawUserInfo != null) return null
            safe.toASCIIString()
        }.getOrNull()
    }

    fun host(url: String): String = runCatching { URI(url).rawAuthority.orEmpty() }
        .getOrDefault("").substringAfterLast('@').lowercase(Locale.ROOT)

    fun domain(url: String): String? = web(url)?.let {
        URI(it).host.lowercase(Locale.ROOT).trimEnd('.').takeIf(String::isNotEmpty)
    }

    /** Normalize only a bare host. A path, user name, port or wildcard is never a site rule. */
    fun siteKey(text: String): String? {
        val raw = text.trim()
        if (raw.isEmpty() || raw.any { it in "/?#*@" || it.isWhitespace() } ||
            (':' in raw && !(raw.startsWith("[") && raw.endsWith("]")))) return null
        return domain("https://$raw")
    }

    fun origin(url: String): String? {
        val uri = URI(web(url) ?: return null)
        val scheme = uri.scheme.lowercase(Locale.ROOT)
        val port = uri.port
        val suffix = if (port == -1 || port == (if (scheme == "https") 443 else 80)) "" else ":$port"
        return "$scheme://${uri.host.lowercase(Locale.ROOT)}$suffix"
    }

    fun typed(text: String): String? {
        val raw = text.trim()
        web(raw)?.let { return it }
        if (raw.any { it.isWhitespace() } || raw.startsWith("/") || "://" in raw) return null
        val authority = raw.takeWhile { it !in "/?#" }
        val host = authority.substringBefore(':')
        if ('.' !in host && host != "localhost" && !authority.startsWith("[")) return null
        return web("https://$raw")
    }

    private val explicit = Regex("^(?:[a-z][a-z0-9+.-]*://|https?:|file:|data:|javascript:|about:)", RegexOption.IGNORE_CASE)

    fun resolve(text: String, engine: SearchEngine = SearchEngine.DUCK): String? {
        val raw = text.trim()
        if (raw.isBlank() || raw.length > 16_384) return null
        typed(raw)?.let { return it }
        // Never send rejected URLs, including credentials, to a search service.
        if (explicit.containsMatchIn(raw)) return null
        return web(engine.search(raw))
    }
}
