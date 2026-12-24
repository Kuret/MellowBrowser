package app.mellowbrowser.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class Preferences(
    val rightSide: Boolean = true,
    val railWidth: Int = 260,
    val search: SearchEngine = SearchEngine.DUCK,
    val rememberHistory: Boolean = true,
    val askForSpace: Boolean = true,
    val includeRegular: Boolean = false,
    val syncBookmarks: Boolean = false,
    val syncHistory: Boolean = false,
    val syncTabs: Boolean = false,
    val protect: Boolean = true,
)

@Serializable
data class Profile(
    val sidebar: Sidebar = Sidebar.fresh(),
    val preferences: Preferences = Preferences(),
    val history: List<Page> = emptyList(),
    val bookmarks: List<Page> = emptyList(),
    val checkpoint: Checkpoint? = null,
    val syncedAt: Long = 0,
    val retryAfter: Long = 0,
) {
    companion object {
        private val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        fun read(content: String): Profile = format.decodeFromString<Profile>(content).also {
            require(it.sidebar.space.kind == "space" && it.sidebar.layout.kind == "layout")
        }
    }

    fun encode(): String = format.encodeToString(this)

    fun moveTab(id: String, shelf: Shelf, owner: String = sidebar.current, folder: String? = null): Sidebar {
        val tab = sidebar.items[id] ?: return sidebar
        if (shelf == Shelf.TAB && tab.pinned && !preferences.includeRegular && checkpoint != null) {
            // An explicit unpin removes the shared pin. Give the local tab its
            // own ID so subsequent browsing can never modify the shared record.
            val page = sidebar.page(tab)
            if (!sidebar.canRemove(id) || sidebar.items[owner]?.kind != "space" ||
                Address.web(page.url) == null || folder != null) return sidebar
            val opened = sidebar.remove(id).open(page.url, owner, tab.container)
            return opened.navigate(opened.active!!.id, page.url, page.title)
        }
        return sidebar.move(id, shelf, owner, folder)
    }

    fun visit(page: Page): Profile {
        if (!preferences.rememberHistory || Address.web(page.url) == null) return this
        return copy(history = listOf(page) + history.asSequence().filterNot { it.url == page.url }.take(499).toList())
    }

    fun toggleBookmark(page: Page): Profile = copy(
        bookmarks = if (bookmarks.any { it.url == page.url }) bookmarks.filterNot { it.url == page.url }
        else listOf(page) + bookmarks,
    )

    fun suggestions(text: String): List<Suggestion> {
        val query = text.trim()
        if (query.isBlank()) return emptyList()
        fun Page.matches() = title.contains(query, true) || url.contains(query, true)
        val tabs = sidebar.items.values.asSequence().filter { it.isTab }.map {
            Suggestion(sidebar.page(it), tabId = it.id)
        }
        val saved = bookmarks.asSequence().map { Suggestion(it, bookmark = true) }
        val recent = history.asSequence().map { Suggestion(it) }
        return (tabs + saved + recent).filter { it.page.matches() && Address.web(it.page.url) != null }
            .distinctBy { it.page.url }.take(10).toList()
    }
}

data class Suggestion(val page: Page, val tabId: String? = null, val bookmark: Boolean = false)
