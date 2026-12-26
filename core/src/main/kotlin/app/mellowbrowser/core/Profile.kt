package app.mellowbrowser.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class GlanceAction { TAB, PIN, BACKGROUND }

@Serializable
data class GlanceOptions(
    val crossSite: Boolean = false,
    val tapOutside: Boolean = true,
    val swipeDown: Boolean = true,
    val returnToSource: Boolean = true,
    val action: GlanceAction = GlanceAction.TAB,
)

@Serializable
data class Preferences(
    val rightSide: Boolean = true,
    val reduceMotion: Boolean = false,
    val readerSize: Int = 19,
    val archiveDays: Int = 0,
    val toolbar: List<BarAction> = emptyList(),
    val railWidth: Int = 260,
    val wideSidebar: WideSidebar = WideSidebar.OPEN,
    val hideBottomToolbar: Boolean = false,
    val extensionShortcuts: List<String>? = null,
    val search: SearchEngine = SearchEngine.DUCK,
    val engineKey: String? = null,
    val customEngines: List<Engine> = emptyList(),
    val suggestKey: String? = null,
    val autofill: Boolean = true,
    val rememberHistory: Boolean = true,
    val askForSpace: Boolean = true,
    val glanceFirst: Boolean = false,
    val glance: GlanceOptions = GlanceOptions(),
    val controls: Controls = Controls(),
    val separateEssentials: Boolean = true,
    val includeRegular: Boolean = false,
    val syncMode: SyncMode = SyncMode.DOWNLOAD,
    val backgroundSync: Boolean = true,
    val syncBookmarks: Boolean = false,
    val syncHistory: Boolean = false,
    val syncTabs: Boolean = false,
    val protect: Boolean = true,
    val desktop: Boolean = false,
    val spaces: Map<String, SpacePreferences> = emptyMap(),
    val stripParameters: Boolean = true,
    val rejectCookies: Boolean = false,
    val containers: ContainerRules = ContainerRules(),
    val tints: Map<String, Tint> = emptyMap(),
    val mod: MellowMod = MellowMod(),
) {
    fun colors(space: ZenRecord) = SpaceColors.from(space, tints[space.id] ?: Tint.DESKTOP)
    fun withTint(id: String, tint: Tint) = copy(tints = if (tint == Tint.DESKTOP) tints - id else tints + (id to tint))
}

@Serializable
data class SiteSettings(
    // null asks, the empty string stays in Mellow, otherwise an explicit package.
    val linkApp: String? = null,
    val protection: Boolean? = null,
    val desktop: Boolean? = null,
    val keepBanners: Boolean = false,
)

@Serializable
data class Profile(
    val sidebar: Sidebar = Sidebar.fresh(),
    val preferences: Preferences = Preferences(),
    val sites: Map<String, SiteSettings> = emptyMap(),
    val routes: Map<String, LinkRule> = emptyMap(),
    val history: List<Page> = emptyList(),
    val bookmarks: List<Page> = emptyList(),
    val closed: List<ClosedTab> = emptyList(),
    val archived: List<ArchivedTab> = emptyList(),
    val idleTabs: Map<String, Long> = emptyMap(),
    // Only the isolation choice may survive a restart, never the temporary storage identifier.
    val temporaryTabs: Set<String> = emptySet(),
    val icons: Map<String, String> = emptyMap(),
    val checkpoint: Checkpoint? = null,
    val syncedAt: Long = 0,
    val retryAfter: Long = 0,
    val layouts: Map<String, SpaceLayout> = emptyMap(),
) {
    companion object {
        private val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        fun read(content: String): Profile = format.decodeFromString<Profile>(content).also {
            require(it.sidebar.space.kind == "space" && it.sidebar.layout.kind == "layout")
        }.retainLayouts()
    }

    fun withSite(host: String, settings: SiteSettings): Profile {
        val key = Address.siteKey(host) ?: return this
        return copy(sites = if (settings == SiteSettings()) sites - key else sites + (key to settings))
    }

    fun site(url: String): SiteSettings = sites[Address.domain(url)] ?: SiteSettings()

    fun encode(): String {
        if (icons.isEmpty()) return format.encodeToString(this)
        val sites = sidebar.items.values.asSequence().filter { it.isTab }.map { Address.host(it.url) }.toSet()
        return format.encodeToString(copy(icons = icons.filterKeys(sites::contains)))
    }

    /** Retain only small, locally captured icons. No remote favicon service. */
    fun withIcon(host: String, data: String): Profile {
        if (host.isBlank() || data.length > 24_000 || !data.startsWith("data:image/png;base64,") ||
            icons[host] == data) return this
        val updated = (icons - host) + (host to data)
        return copy(icons = if (updated.size > 120) updated - updated.keys.first() else updated)
    }

    fun separateOnUnpin(id: String) =
        checkpoint != null && !preferences.includeRegular && sidebar.items[id]?.pinned == true

    fun moveTab(id: String, shelf: Shelf, owner: String = sidebar.current, folder: String? = null): Sidebar {
        val tab = sidebar.items[id] ?: return sidebar
        if (shelf == Shelf.TAB && separateOnUnpin(id)) {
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

    fun suggestions(text: String) = FinderIndex(this).search(text)
}
