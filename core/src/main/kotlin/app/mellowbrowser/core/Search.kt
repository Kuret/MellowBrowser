package app.mellowbrowser.core

import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

private const val TERMS = "{searchTerms}"
const val FOLLOW_ENGINE = "*"

@Serializable
data class Engine(
    val label: String,
    val shortcut: String,
    val template: String,
    val suggestions: String = "",
) {
    companion object {
        private val name = Regex("[a-z0-9][a-z0-9_-]{0,15}")
        fun validTemplate(text: String): Boolean {
            if (text.length > 2048 || text.any { it.isWhitespace() } || !text.startsWith("https://")) return false
            if (TERMS !in text || text.indexOf(TERMS) != text.lastIndexOf(TERMS)) return false
            val base = text.substringBefore(TERMS)
            if ('/' !in base.removePrefix("https://") || '#' in base) return false
            val sample = Address.web(text.replace(TERMS, "test")) ?: return false
            return URI(sample).rawFragment == null
        }
    }

    val valid get() = label.isNotBlank() && label.length <= 48 && !label.any { it.isISOControl() } &&
        name.matches(shortcut) && validTemplate(template) && (suggestions.isEmpty() || validTemplate(suggestions))

    private fun expand(url: String, query: String): String? {
        if (!validTemplate(url) || query.isBlank() || query.length > 16_384) return null
        val escaped = URLEncoder.encode(query, "UTF-8")
        val encoded = if ('?' in url.substringBefore(TERMS)) escaped else escaped.replace("+", "%20")
        return Address.web(url.replace(TERMS, encoded))
    }

    fun search(query: String) = expand(template, query)
    fun suggest(query: String) = expand(suggestions, query)
}

enum class SearchEngine(val engine: Engine) {
    DUCK(Engine("DuckDuckGo", "d", "https://duckduckgo.com/?q=$TERMS", "https://duckduckgo.com/ac/?q=$TERMS&type=list")),
    GOOGLE(Engine("Google", "g", "https://www.google.com/search?q=$TERMS", "https://suggestqueries.google.com/complete/search?client=firefox&q=$TERMS")),
    KAGI(Engine("Kagi", "k", "https://kagi.com/search?q=$TERMS")),
    BRAVE(Engine("Brave", "b", "https://search.brave.com/search?q=$TERMS", "https://search.brave.com/api/suggest?q=$TERMS"));

    val label get() = engine.label
}

val standardEngines = SearchEngine.entries.map { it.engine }

val Preferences.engines get() = (standardEngines + customEngines.filter { it.valid }).distinctBy { it.shortcut }
val Preferences.defaultEngine get() = engines.find { it.shortcut == engineKey } ?: search.engine

fun Preferences.saveEngine(engine: Engine, editing: String? = null): Preferences? {
    if (!engine.valid || (editing != null && customEngines.none { it.shortcut == editing })) return null
    if (engines.any { it.shortcut == engine.shortcut && it.shortcut != editing }) return null
    if (editing == null && customEngines.size >= 24) return null
    return copy(
        spaces = renameSpaceEngine(editing, engine.shortcut),
        customEngines = if (editing == null) customEngines + engine else
            customEngines.map { if (it.shortcut == editing) engine else it },
        engineKey = if (editing != null && engineKey == editing) engine.shortcut else engineKey,
        suggestKey = if (editing != null && suggestKey == editing)
            engine.shortcut.takeIf { engine.suggestions.isNotBlank() } else suggestKey,
    )
}

fun Preferences.forgetEngine(shortcut: String): Preferences = copy(
    spaces = renameSpaceEngine(shortcut, null),
    customEngines = customEngines.filterNot { it.shortcut == shortcut },
    engineKey = engineKey?.takeUnless { it == shortcut },
    suggestKey = suggestKey?.takeUnless { it == shortcut },
)

data class SearchInput(val query: String, val engine: Engine, val shortcut: Boolean) {
    fun resolve(): String? {
        val raw = query.trim()
        if (raw.isEmpty() || raw.length > 16_384) return null
        if (!shortcut) Address.typed(raw)?.let { return it }
        if (Address.unsafeQuery(raw)) return null
        return engine.search(raw)
    }
}

fun Preferences.input(text: String, once: String? = null): SearchInput {
    val raw = text.trimStart()
    if (raw.startsWith('!') || raw.startsWith('@')) {
        val key = raw.drop(1).takeWhile { !it.isWhitespace() }.lowercase(Locale.ROOT)
        engines.find { it.shortcut == key }?.let {
            return SearchInput(raw.drop(1 + key.length).trimStart(), it, true)
        }
    }
    return SearchInput(raw, engines.find { it.shortcut == once } ?: defaultEngine, false)
}

data class SuggestRequest(val url: String, val label: String, val query: String)

fun Preferences.suggestionRequest(input: SearchInput, privateMode: Boolean): SuggestRequest? {
    if (privateMode || suggestKey == null) return null
    val q = input.query.trim()
    // Send only short, ordinary search terms. Reject addresses, mail, secrets and URL-like prefixes.
    if (q.length !in 3..120 || q.none(Char::isLetter) || q.any {
            !(it.isLetterOrDigit() || it in " -'’")
        } || q.equals("localhost", true) || q.startsWith("www", true) ||
        q.lowercase(Locale.ROOT) in setOf("http", "https", "ftp") ||
        (q.length > 32 && !q.contains(' '))) return null
    val provider = if (suggestKey == FOLLOW_ENGINE) input.engine else engines.find { it.shortcut == suggestKey } ?: return null
    return SuggestRequest(provider.suggest(q) ?: return null, provider.label, q)
}

/** The OpenSearch response is untrusted data, even when it comes from a built-in engine. */
fun SuggestRequest.parse(body: String): List<String> {
    if (body.length > 64 * 1024 || body.count { it == '[' || it == '{' } > 256) return emptyList()
    val reply = runCatching { Json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return emptyList()
    if (reply.firstOrNull() != JsonPrimitive(query)) return emptyList()
    val entries = reply.getOrNull(1) as? JsonArray ?: return emptyList()
    return entries.asSequence().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        .filter { it.length in 1..160 && it.isNotBlank() && it.none(Char::isISOControl) && !it.equals(query, true) }
        .distinct().take(5).toList()
}
