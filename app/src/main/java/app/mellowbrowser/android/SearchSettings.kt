package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import app.mellowbrowser.core.*
import java.net.URI
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*

@Composable
internal fun SearchSettings(model: BrowserModel, close: () -> Unit) {
    val prefs = model.prefs
    val engines = prefs.engines
    Sheet("Search", close) {
        Section("Default engine")
        Note("Tap the engine in Finder to switch for one search. You can also type a shortcut, like !g followed by a space.", Muted)
        for (engine in engines) {
            Option(engine.label, hint = "!${engine.shortcut} · ${Address.host(engine.search("sample").orEmpty())}",
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (engine == prefs.defaultEngine) Symbol(Glyph.Check, Peach)
                        if (engine in prefs.customEngines) {
                            ActionIcon(Glyph.Edit, "Edit ${engine.label}") { model.child(Panel.EngineEditor(engine)) }
                        }
                    }
                }) { model.configure(prefs.copy(engineKey = engine.shortcut)) }
        }
        Option("Add search engine", Glyph.Plus, enabled = prefs.customEngines.size < 24) { model.child(Panel.EngineEditor()) }
        Line()
        Section("Search suggestions")
        Note("The suggestions provider receives partial search terms as you type. You can use different providers for suggestions and searches.", Muted)
        ChoiceLine("Off", prefs.suggestKey == null) { model.configure(prefs.copy(suggestKey = null)) }
        Option("Use the selected search engine", hint = "Unavailable when the engine has no suggestions URL.",
            trailing = { if (prefs.suggestKey == FOLLOW_ENGINE) Symbol(Glyph.Check, Peach) }) {
            model.configure(prefs.copy(suggestKey = FOLLOW_ENGINE))
        }
        for (engine in engines.filter { it.suggestions.isNotBlank() }) {
            Option(engine.label, hint = Address.host(engine.suggest("sample").orEmpty()),
                trailing = { if (prefs.suggestKey == engine.shortcut) Symbol(Glyph.Check, Peach) }) {
                model.configure(prefs.copy(suggestKey = engine.shortcut))
            }
        }
    }
}

@Composable
internal fun EngineEditor(model: BrowserModel, engine: Engine?) {
    var label by remember { mutableStateOf(engine?.label.orEmpty()) }
    var key by remember { mutableStateOf(engine?.shortcut.orEmpty()) }
    var search by remember { mutableStateOf(engine?.template.orEmpty()) }
    var suggest by remember { mutableStateOf(engine?.suggestions.orEmpty()) }
    val draft = Engine(label.trim(), key.trim().removePrefix("!").lowercase(Locale.ROOT), search.trim(), suggest.trim())
    val prefs = model.prefs
    val next = prefs.saveEngine(draft, engine?.shortcut)
    fun back() = model.finishEditor(Panel.Search)
    Sheet(if (engine == null) "Add search engine" else "Edit search engine", ::back) {
        Entry("Name", label, 48, focus = engine == null) { label = it }
        Entry("Shortcut", key, 17) { key = it }
        Note("Use up to 16 letters or digits, starting with a letter or digit. Hyphens and underscores are also allowed.", Muted)
        Entry("Search URL", search, 2048) { search = it }
        Note("Use an HTTPS URL with {searchTerms} in the path or query, such as https://example.org/search?q={searchTerms}.", Muted)
        Entry("Suggestions URL (optional)", suggest, 2048) { suggest = it }
        Note("Use the same placeholder for an OpenSearch JSON endpoint.", Muted)
        when {
            draft.shortcut != engine?.shortcut && prefs.engines.any { it.shortcut == draft.shortcut } ->
                Note("That shortcut is already in use.", Danger)
            search.isNotBlank() && !Engine.validTemplate(draft.template) -> Note("Check the search URL.", Danger)
            suggest.isNotBlank() && !Engine.validTemplate(draft.suggestions) -> Note("Check the suggestions URL.", Danger)
        }
        Primary("Save", enabled = next != null) {
            if (next != null) { model.configure(next); back() }
        }
        if (engine != null) {
            Option("Remove engine", Glyph.Trash, color = Danger) {
                model.configure(prefs.forgetEngine(engine.shortcut))
                back()
            }
        }
    }
}

/** No cookies from Gecko, no redirects and a bounded response. Cancellation disconnects in-flight requests. */
internal suspend fun fetchSuggestions(request: SuggestRequest): List<String> = withContext(Dispatchers.IO) {
    val url = URI(request.url)
    if (url.scheme != "https" || url.rawUserInfo != null) return@withContext emptyList()
    val connection = url.toURL().openConnection() as HttpsURLConnection
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation {
            Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable { connection.disconnect() })
        }
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 2_500
            connection.readTimeout = 3_500
            connection.setRequestProperty("Accept", "application/json, text/javascript")
            val values = if (continuation.isActive && connection.responseCode == 200)
                connection.inputStream.use { request.parse(it.limited(64 * 1024).decodeToString()) }
            else emptyList()
            if (continuation.isActive) continuation.resumeWith(Result.success(values))
        } catch (_: Exception) {
            if (continuation.isActive) continuation.resumeWith(Result.success(emptyList()))
        } finally {
            connection.disconnect()
        }
    }
}
