package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.Address
import app.mellowbrowser.core.Page
import org.mozilla.geckoview.GeckoSession

/** Keep only navigable entries in memory, without copying form or POST data. */
internal data class Visit(val index: Int, val page: Page)

internal fun GeckoSession.HistoryDelegate.HistoryList.previous(): List<Visit> {
    val index = currentIndex.takeIf { it in indices } ?: return emptyList()
    return (index - 1 downTo maxOf(0, index - 100)).mapNotNull { i ->
        val entry = this[i]
        val url = Address.web(entry.uri) ?: return@mapNotNull null
        Visit(i, Page(url, entry.title.orEmpty().take(200)))
    }
}

@Composable
internal fun TabHistory(model: BrowserModel, tab: LiveTab, close: () -> Unit) {
    if (model.pool.active !== tab || !tab.back) return LaunchedEffect(Unit) { close() }
    Sheet("Tab history", close) {
        if (tab.previous.isEmpty()) Note("No earlier pages available.", Muted)
        for (visit in tab.previous) {
            Option(visit.page.label, Glyph.Back, visit.page.url) {
                close()
                if (model.pool.active === tab && tab.session.isOpen && visit in tab.previous) {
                    model.drawer = false
                    tab.session.gotoHistoryIndex(visit.index)
                }
            }
        }
    }
}
