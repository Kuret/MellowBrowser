package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.mellowbrowser.core.*
import kotlinx.coroutines.*

internal class ExtensionCatalog(private val scope: CoroutineScope) {
    private val source = AddonCatalog(Https, ENGINE_VERSION)
    var query by mutableStateOf("")
    var results by mutableStateOf<CatalogPage?>(null)
        private set
    var number by mutableIntStateOf(1)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf(false)
        private set
    private var active = ""
    private var job: Job? = null

    /** Pagination reuses only the submitted query. Nothing leaves the device as the user types. */
    fun search(page: Int = 1, term: String = query) {
        if (page !in 1..800) return
        val text = term.trim()
        job?.cancel()
        busy = true
        error = false
        results = null
        job = scope.launch {
            try {
                val response = withContext(Dispatchers.IO) { source.search(text, page) }
                number = page
                active = text
                results = response
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally { if (isActive) busy = false }
        }
    }

    fun turn(direction: Int) = search(number + direction, active)

    fun lookup(input: String, result: (Addon) -> Unit) {
        if (busy) return
        busy = true
        error = false
        job = scope.launch {
            try {
                val entry = withContext(Dispatchers.IO) { source.lookup(input) }
                result(entry)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { error = true }
            finally { if (isActive) busy = false }
        }
    }

    fun reset() {
        job?.cancel()
        job = null
        busy = false
        error = false
        query = ""
        active = ""
        results = null
        number = 1
    }
}

@Composable
internal fun CatalogSheet(model: BrowserModel) {
    val catalog = model.catalog
    val list = catalog.results
    LaunchedEffect(Unit) { if (list == null && !catalog.busy) catalog.search() }
    Sheet("Android extensions", { model.panel = Panel.Extensions }) {
        Note("Search Mozilla Add-ons for this version of GeckoView. Some extensions need browser features Mellow doesn’t support yet.", Muted)
        Entry("Extension name", catalog.query, 180) { catalog.query = it }
        Option("Search Mozilla Add-ons", Glyph.Find, enabled = !catalog.busy) { catalog.search() }
        if (catalog.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (catalog.error) Note("Couldn’t load extensions. Check your connection and try again.", Danger)
        if (list != null) {
            Line()
            if (list.entries.isEmpty()) Note("No compatible extensions found on this page.")
            for (addon in list.entries) {
                val by = addon.authors.joinToString()
                val hint = listOfNotNull(by.takeIf(String::isNotEmpty),
                    "Recommended by Mozilla".takeIf { addon.recommended }).joinToString(" · ")
                Option(addon.name, Glyph.Addon, hint, trailing = {
                    if (model.addons.installed.any { it.id == addon.id }) Symbol(Glyph.Check, Peach)
                }) { model.panel = Panel.AddonDetails(addon, catalog = true) }
            }
            Line()
            Row {
                Box(Modifier.weight(1f)) {
                    Option("Previous", Glyph.Back, enabled = catalog.number > 1) { catalog.turn(-1) }
                }
                Box(Modifier.weight(1f)) {
                    Option("Next", Glyph.Forward, enabled = list.more) { catalog.turn(1) }
                }
            }
        }
    }
}

@Composable
internal fun AddonDetails(model: BrowserModel, detail: Panel.AddonDetails) {
    val addon = detail.item
    val addons = model.addons
    Sheet(addon.name, { model.panel = if (detail.catalog) Panel.Catalog else Panel.Extensions }) {
        Note(addon.authors.joinToString().ifEmpty { "Publisher not listed" }, Bright)
        Note("${addon.version} · Firefox for Android ${addon.minimum}" +
            if (addon.maximum == "*") " or later" else " – ${addon.maximum}", Muted)
        if (addon.recommended) Note("Recommended by Mozilla", Peach)
        if (addon.summary.isNotEmpty()) Note(addon.summary)
        Section("Permissions")
        Note(addon.permissions.joinToString("\n").ifBlank { "No required permissions listed." }, Muted)
        if (addon.data.isNotEmpty()) {
            Section("Declared data collection")
            Note(addon.data.joinToString("\n"), Muted)
        }
        if (addon.optional.isNotEmpty()) {
            Section("Optional permissions")
            Note(addon.optional.joinToString("\n"), Muted)
        }
        val present = addons.installed.any { it.id == addon.id }
        Primary(if (present) "Installed" else "Install extension", enabled = !present && !addons.busy) {
            if (model.panel === detail) {
                model.panel = Panel.Extensions
                addons.install(addon)
            }
        }
        Option("View on Mozilla Add-ons", Glyph.Out) {
            model.open("${AddonCatalog.ORIGIN}/android/addon/${addon.slug}/")
        }
    }
}
