package app.mellowbrowser.core

import java.text.Normalizer
import java.util.Locale
import java.util.PriorityQueue
import kotlin.math.abs

data class RemotePage(val device: String, val page: Page)

data class Suggestion(
    val page: Page,
    val tabId: String? = null,
    val bookmark: Boolean = false,
    val remoteDevice: String? = null,
    val spaceId: String? = null,
    val context: String = "",
) {
    val key get() = tabId?.let { "tab/$it" } ?: "page/${page.url}"
}

private val marks = Regex("\\p{M}+")
private val wordBreak = Regex("[^\\p{L}\\p{N}]+")
private fun String.folded(): String {
    val lower = lowercase(Locale.ROOT)
    return if (lower.all { it.code < 128 }) lower else Normalizer.normalize(lower, Normalizer.Form.NFD).replace(marks, "")
}

private fun String.near(other: String): Boolean {
    if (length < 4 || length > 36 || abs(length - other.length) > 1) return false
    val shorter = if (length < other.length) this else other
    val longer = if (length < other.length) other else this
    var i = 0
    while (i < shorter.length && shorter[i] == longer[i]) i++
    if (i == shorter.length) return true
    if (shorter.length != longer.length) return shorter.regionMatches(i, longer, i + 1, shorter.length - i)
    if (shorter.regionMatches(i + 1, longer, i + 1, shorter.length - i - 1)) return true
    return i + 1 < shorter.length && shorter[i] == longer[i + 1] && shorter[i + 1] == longer[i] &&
        shorter.regionMatches(i + 2, longer, i + 2, shorter.length - i - 2)
}

private data class Entry(val suggestion: Suggestion, val order: Int) {
    val title = suggestion.page.label.take(1024).folded()
    val host = Address.host(suggestion.page.url).removePrefix("www.").folded()
    val url = suggestion.page.url.folded()
    val trail = suggestion.context.folded()
    val words = (host + " " + title).split(wordBreak).take(48)

    fun score(query: String, parts: List<String>): Int {
        val rating = when {
            query == host || query == url -> 200
            query == title -> 190
            host.startsWith(query) -> 145
            title.startsWith(query) -> 135
            host.contains(query) -> 120
            title.contains(query) -> 110
            url.contains(query) -> 84
            trail.contains(query) -> 72
            parts.size > 1 && parts.all { it in title || it in host || it in trail || it in url } -> 68
            query.length in 4..36 && words.any(query::near) -> 42
            else -> return 0
        }
        return rating + when {
            suggestion.tabId != null -> 14
            suggestion.remoteDevice != null -> 6
            suggestion.bookmark -> 5
            else -> 0
        }
    }
}

private data class Match(val entry: Entry, val score: Int)
private val ranking = compareBy<Match> { it.score }.thenByDescending { it.entry.order }

/** Build while Finder is open. Keep each tab ID, coalescing only secondary sources by URL. */
class FinderIndex(profile: Profile, remote: List<RemotePage> = emptyList()) {
    private val entries = buildList {
        val s = profile.sidebar
        val seen = hashSetOf<String>()
        fun addEntry(match: Suggestion) {
            val url = Address.web(match.page.url) ?: return
            val key = if (url.endsWith('/') && url.dropLast(1) == Address.origin(url)) url.dropLast(1) else url
            if (seen.add(key) || match.tabId != null) add(Entry(match, size))
        }
        for (tab in s.items.values) if (tab.isTab) {
            val space = s.items[tab.space]
            val parents = mutableListOf<String>()
            val visited = hashSetOf<String>()
            var parent = tab.folder
            while (parent != null && visited.add(parent) && parents.size < 12) {
                val folder = s.items[parent] ?: break
                parents.add(folder.label)
                parent = folder.folder
            }
            val container = tab.container?.let { s.items[it]?.label ?: it }
            val trail = listOfNotNull(if (tab.essential) "Essentials" else space?.label) + parents.asReversed() +
                listOfNotNull(container)
            addEntry(Suggestion(s.page(tab), tabId = tab.id, spaceId = space?.id,
                context = trail.joinToString(" › ")))
        }
        if (profile.preferences.syncTabs) for ((device, page) in remote) {
            addEntry(Suggestion(page, remoteDevice = device, context = device))
        }
        profile.bookmarks.forEach { addEntry(Suggestion(it, bookmark = true)) }
        profile.history.forEach { addEntry(Suggestion(it)) }
    }

    fun search(text: String): List<Suggestion> {
        val query = text.trim().folded()
        if (query.isBlank() || query.length > 1024) return emptyList()
        val words = query.split(' ').filter(String::isNotBlank).take(8)
        val top = PriorityQueue(ranking)
        for (entry in entries) {
            val score = entry.score(query, words)
            if (score <= 0) continue
            val candidate = Match(entry, score)
            if (top.size < 12) top.add(candidate)
            else if (ranking.compare(candidate, top.peek()) > 0) {
                top.remove()
                top.add(candidate)
            }
        }
        return top.sortedWith(ranking.reversed()).map { it.entry.suggestion }
    }
}
