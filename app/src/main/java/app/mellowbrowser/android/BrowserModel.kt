package app.mellowbrowser.android

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.mellowbrowser.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebResponse

internal sealed interface Panel {
    data object Menu : Panel
    data object Sync : Panel
    data object SyncPreview : Panel
    data object Diagnostics : Panel
    class Reader(val tab: LiveTab, val document: Any = tab.document, val url: String = tab.page.url) : Panel
    data class Document(val uri: Uri) : Panel
    data object Downloads : Panel
    data object Updates : Panel
    data object Settings : Panel
    data class SettingsPage(val section: SettingsSection) : Panel
    data object Locks : Panel
    data object Rules : Panel
    data object GlanceSettings : Panel
    data object Controls : Panel
    data class Transfer(val file: SettingsFile? = null) : Panel
    data class RouteEditor(val domain: String = "", val old: String? = null, val url: String? = null) : Panel
    data object Search : Panel
    class Scan : Panel
    class Scanned(val url: String?) : Panel
    data class EngineEditor(val engine: Engine? = null) : Panel
    data object Toolbar : Panel
    data object Split : Panel
    class Appearance(val space: String) : Panel {
        var imported by mutableStateOf<MellowMod?>(null, neverEqualPolicy())
    }
    data class Defaults(val space: String) : Panel
    data object Passwords : Panel
    data object Protection : Panel
    data object Site : Panel
    data object DesktopSites : Panel
    data object Containers : Panel
    data object Extensions : Panel
    data object Shortcuts : Panel
    data object Catalog : Panel
    data class AddonDetails(val item: Addon, val catalog: Boolean) : Panel
    data object Devices : Panel
    data object Received : Panel
    data class Send(val id: String, val page: Page) : Panel
    data object Bookmarks : Panel
    data class TabHistory(val tab: LiveTab) : Panel
    data object History : Panel
    data object Closed : Panel
    data object Archive : Panel
    data class RestoreArchive(val item: ArchivedTab) : Panel
    data class Reopen(val entry: ClosedTab) : Panel
    data object About : Panel
    class PickSpace(val url: String, val external: Boolean = false, val decision: LinkDecision? = null) : Panel
    data class Actions(val id: String) : Panel
    data class Bulk(val id: String? = null) : Panel
    data class Link(val url: String) : Panel
    data class Space(val id: String? = null) : Panel
    data class Move(val id: String, val toFolder: Boolean = false) : Panel
    data class LiveFolder(val id: String) : Panel
    data class Label(val id: String? = null, val parent: String? = null) : Panel
    class Confirm(val message: String, val label: String, val action: () -> Unit) : Panel
}

internal class Undo(val label: String, val action: () -> Unit)

internal class Finder(val value: String, val editId: String? = null)

internal class BrowserModel(application: Application) : AndroidViewModel(application), BrowserEvents {
    private val runtime = (application as MellowBrowser).runtime
    private val store = (application as MellowBrowser).store
    private var foreground = false
    private var reconcileOnResume = false
    private val pendingIntents = ArrayDeque<BrowserRequest>()
    var ready by mutableStateOf(false)
        private set
    var startupIssue by mutableStateOf<StartupIssue?>(null)
        private set
    val storageError get() = startupIssue != null || store.failed
    val sync = (application as MellowBrowser).acquireSync()
    private var regular by sync.profile.regular
    private var ephemeral by mutableStateOf<Profile?>(null)
    var privateMode by mutableStateOf(false)
        private set
    val hasPrivate get() = ephemeral != null
    val privateCount get() = ephemeral?.sidebar?.items?.values?.count { it.isTab } ?: 0
    var profile: Profile
        get() = if (privateMode) checkNotNull(ephemeral) else regular
        private set(value) {
            if (privateMode) ephemeral = value else regular = value
        }
    val sidebar get() = profile.sidebar
    val prefs get() = profile.preferences
    val spacePrefs get() = prefs.forSpace(sidebar.current)
    override fun tabSettings(id: String) = profile.tabPreferences(id)
    val locks = SpaceLocks(application, viewModelScope, ::accessChanged, ::notice)
    val restricted get() = !privateMode && locks.restricted
    override fun protectedTab(id: String): Boolean {
        val tab = regular.sidebar.items[id] ?: return false
        return locks.enabled && (tab.essential || tab.space in locks.spaces)
    }
    override fun hiddenTab(id: String) = locks.restricted && (protectedTab(id) || recovering)
    fun locked(id: String?) = restricted && id != null && (id in locks.spaces || protectedTab(id))
    val shielded get() = restricted && (recovering || locked(sidebar.current) || locked(sidebar.active?.id) ||
        sync.signingIn != null || addons.popup != null || panel?.let(::sensitive) == true)
    val publicSidebar by derivedStateOf {
        if (!restricted) sidebar else sidebar.copy(items = sidebar.items.filterValues {
            it.kind == "space" || !it.essential && it.space !in locks.spaces
        })
    }
    private val publicLibrary by derivedStateOf { profile.publicSearch(locks.spaces) }

    private val journal = (application as MellowBrowser).journal
    val pool = SessionPool(runtime, this, WebPrompts(), journal, application as MellowBrowser, viewModelScope)
    val feeds = FeedCache()
    val glances = Glances(this)
    val panes = Panes(this)
    val metrics = (application as MellowBrowser).metrics
    var switchStarted = 0L
    val downloads = (application as MellowBrowser).downloads
    val updates = (application as MellowBrowser).updates
    val links = AppLinks(application, { profile.site(it).linkApp }, { url, target ->
        Address.domain(url)?.let { setSite(it, profile.site(url).copy(linkApp = target)) }
    }, ::notice)
    val routing = LinkRouter(this)
    val addons = Addons(runtime, viewModelScope)
    val catalog = ExtensionCatalog(viewModelScope)
    val addonUpdates = AddonUpdates(application, addons, viewModelScope)
    val library = (application as MellowBrowser).library
    val passkeys = PasskeyRequest(::credentialDocument)
    var undo by mutableStateOf<Undo?>(null)
    var preserved by mutableStateOf<Profile?>(null)
        private set
    var recoveryBusy by mutableStateOf(false)
        private set
    var recoveryFailed by mutableStateOf(false)
        private set
    val recovering get() = preserved != null || recoveryBusy
    private val regularPositions = SidebarPositions()
    private var privatePositions = SidebarPositions()
    val sidebarPositions get() = if (privateMode) privatePositions else regularPositions
    var drawerOnRight by mutableStateOf<Boolean?>(null)
        private set
    var drawer: Boolean
        get() = drawerOnRight != null
        set(value) { drawerOnRight = if (value) drawerOnRight ?: prefs.rightSide else null }
    fun openDrawer(right: Boolean) { drawerOnRight = right }

    var docked by mutableStateOf(false)
    var railVisible = false
    private val panels = PanelHistory()
    val panelEntry get() = panels.current
    var panel: Panel?
        get() = panelEntry?.panel
        set(value) = showPanel(value, nested = false)

    fun child(value: Panel) = showPanel(value, nested = true)

    fun backPanel() {
        val parent = panelEntry?.parent?.panel
        if (parent != null && restricted && sensitive(parent)) panels.show(null)
        else panels.back()
    }

    fun finishEditor(fallback: Panel) {
        if (panelEntry?.parent != null) backPanel() else panel = fallback
    }

    private fun showPanel(value: Panel?, nested: Boolean) {
        if (value != null && restricted && sensitive(value)) {
            val previous = panelEntry
            locks.request { if (panelEntry === previous && !privateMode) panels.show(value, nested) }
        } else panels.show(value, nested)
    }

    var pageSearch by mutableStateOf<PageSearch?>(null)
    var finder by mutableStateOf<Finder?>(null)
    val documents = PendingDocument(this, viewModelScope)
    var file by mutableStateOf<WebResponse?>(null)
        private set

    init { openProfile() }

    fun retryOpen(backup: Snapshot?) {
        val problem = startupIssue ?: return
        if (ready) return
        if (backup != null) {
            if (problem == StartupIssue.LOCKS || backup !in sync.snapshots) return
            if (locks.restricted) return locks.request { retryOpen(backup) }
        }
        openProfile(backup)
    }

    private fun openProfile(backup: Snapshot? = null) {
        val application = getApplication<MellowBrowser>()
        startupIssue = null
        viewModelScope.launch {
            var issue = StartupIssue.LOCKS
            val opened = try {
                if (backup == null) {
                    locks.load()
                    issue = StartupIssue.PROFILE
                    sync.profile.open()
                } else {
                    issue = StartupIssue.RESTORE
                    sync.profile.open({ sync.startupBackup(backup) }) { !locks.restricted }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                locks.lock()
                startupIssue = issue
                return@launch
            }
            journal.load()
            if (opened.restored) {
                pendingIntents.clear()
                journal.clear()
                locks.lock()
            }
            if (application.recoveryRequested) {
                pendingIntents.clear()
                journal.retain(regular)
                sync.profile.window = ::saveSynced
                ready = true
                enterRecovery()
                return@launch
            }
            val savedIcons = regular.icons
            val icons = withContext(Dispatchers.Default) {
                savedIcons.mapNotNull { (host, data) -> decodeIcon(data)?.let { host to it } }.toMap()
            }
            // A worker can finish while the window loads. Use its latest state.
            sync.profile.window = ::saveSynced
            journal.retain(regular)
            pool.icons.putAll(icons)
            pool.containers.configure(regular)
            pool.configure(prefs, profile.sites)
            pool.reconcile(sidebar)
            ready = true
            tidyArchive()
            // A worker can briefly outlive a private window. This window opens in regular mode.
            if (sync.suspended) sync.suspendSync(false)
            while (pendingIntents.isNotEmpty()) receive(pendingIntents.removeFirst())
            val active = foreground && !privateMode && !recovering
            sync.setForeground(active)
            if (active) updates.foreground()
            addonUpdates.foreground(active)
            if (sync.connected && !sync.suspended) regular.checkpoint?.let { library.load(it.account, prefs) }
        }
    }

    private fun sensitive(value: Panel): Boolean = when (value) {
        Panel.Menu, Panel.Settings, is Panel.SettingsPage, Panel.Locks, Panel.Updates, Panel.About, Panel.Toolbar, Panel.Controls,
        Panel.GlanceSettings, is Panel.Transfer, is Panel.PickSpace -> false
        is Panel.TabHistory -> locked(value.tab.id)
        is Panel.Reader -> locked(value.tab.id)
        is Panel.Actions -> locked(value.id)
        is Panel.Defaults -> locked(value.space)
        is Panel.Appearance -> locked(value.space)
        else -> true
    }

    private fun accessChanged() {
        if (!ready) return
        pool.enforceLocks(locks.restricted)
        if (privateMode) return
        if (restricted) {
            glances.clear()
            addons.closePopup()
            undo = null
            routing.clear()
            panes.reset()
            feeds.clear()
            catalog.reset()
            val keep = panel?.takeIf { it is Panel.Transfer || it is Panel.Appearance }
            dismiss()
            panels.show(keep)
            if ((documents.request as? DocumentRequest.Download)?.response !== file) {
                file?.body?.close()
                file = null
            }
            if (preserved != null && !recoveryBusy) closeRecoveryPreview()
        }
        pool.reconcile(sidebar)
    }

    fun publicSpace(id: String) {
        if (!restricted || recovering || locked(id) || sidebar.items[id]?.kind != "space") return
        if (sync.signingIn != null) sync.cancelLogin()
        addons.closePopup()
        glances.clear()
        dismiss()
        val state = sidebar.switch(id)
        change(if (locked(state.active?.id)) state.copy(selected = state.selected - id) else state)
    }

    // An in-flight sync may finish after changing windows. It only ever sees the regular profile.
    private fun saveSynced(next: Profile) {
        if (next.checkpoint?.account != regular.checkpoint?.account) feeds.clear()
        if (!privateMode) {
            val defer = !foreground && next.sidebar != regular.sidebar
            save(next, reconcile = foreground)
            if (defer) {
                // Retire changed tabs now, but do not load a desktop URL while Mellow is hidden.
                pool.releaseStale(sidebar)
                reconcileOnResume = true
            }
            return
        }
        if (next != regular) {
            regular = next.retainTabs()
            journal.retain(regular)
            store.write(regular)
        }
    }

    fun privateTabs(newTab: Boolean = false, url: String? = null) {
        if (!ready || recovering || sync.signingIn != null) return
        if (url != null && Address.web(url) == null) return
        if (!privateMode) {
            if (ephemeral == null) ephemeral = regular.preferences.privateSession()
            switchWindow(true, openingUrl = url)
        } else if (url != null) open(url)
        if (url == null && (newTab || sidebar.active == null)) showFinder()
    }

    fun regularTabs() {
        if (!privateMode) return
        switchWindow(false)
        if (privateCount == 0) closePrivate()
    }

    fun closePrivate() {
        if (privateMode) switchWindow(false)
        pool.discardPrivate()
        downloads.forgetPrivate()
        ephemeral = null
        privatePositions = SidebarPositions()
        dismiss()
    }

    private fun switchWindow(private: Boolean, resume: Boolean = true, openingUrl: String? = null) {
        sync.suspendSync(true)
        sync.setForeground(false)
        addonUpdates.foreground(false)
        addons.usePrivate(private)
        panes.reset()
        catalog.reset()
        routing.clear()
        dismiss()
        undo = null
        file?.body?.close()
        file = null
        switchStarted = 0L
        pool.usePrivate(private)
        privateMode = private
        if (!resume) return
        if (!private) pool.containers.configure(profile)
        pool.configure(prefs, profile.sites)
        // Open the requested page directly without waking the previous private tab.
        if (openingUrl == null) pool.reconcile(sidebar) else open(openingUrl)
        glances.windowChanged()
        if (!private) {
            sync.suspendSync(false)
            sync.setForeground(foreground)
            if (foreground) updates.foreground()
            addonUpdates.foreground(foreground)
        }
    }

    fun enterRecovery() {
        if (recoveryBusy || !ready) return
        if (privateMode) switchWindow(false, resume = false)
        if (hasPrivate) closePrivate()
        val app = getApplication<MellowBrowser>()
        app.recoveryRequested = true
        recoveryBusy = true
        sync.suspendSync(true)
        sync.setForeground(false)
        addonUpdates.foreground(false)
        if (sync.signingIn != null) sync.cancelLogin()
        glances.clear()
        panes.reset()
        catalog.reset()
        routing.clear()
        dismiss()
        undo = null
        file?.body?.close()
        file = null
        pool.unloadAll()
        viewModelScope.launch {
            snapshotFlow { sync.busy }.first { !it }
            if (preserved == null) preserved = profile
            pool.recovery = true
            profile = Profile(preferences = Preferences(rememberHistory = false, syncMode = SyncMode.PAUSED))
            pool.configure(prefs, emptyMap())
            recoveryFailed = withTimeoutOrNull(20_000) { addons.recovery(true) } != true
            recoveryBusy = false
        }
    }

    fun closeRecoveryPreview() {
        if (preserved != null) change(Sidebar.fresh())
    }

    fun exitRecovery(keepOff: Set<String>, resetAppearance: Boolean, blank: Boolean) {
        val saved = preserved ?: return
        if (recoveryBusy) return
        recoveryBusy = true
        pool.unloadAll()
        viewModelScope.launch {
            if (withTimeoutOrNull(20_000) { addons.recovery(false, keepOff) } != true) {
                recoveryFailed = true
                recoveryBusy = false
                notice("Couldn’t restore your extensions. Try again.")
                return@launch
            }
            val restored = saved.copy(
                sidebar = if (blank) saved.sidebar.copy(selected = emptyMap()) else saved.sidebar,
                preferences = if (resetAppearance) saved.preferences.defaultAppearance() else saved.preferences,
            )
            getApplication<MellowBrowser>().recoveryRequested = false
            preserved = null
            pool.recovery = false
            pool.configure(restored.preferences, restored.sites)
            save(restored)
            sync.suspendSync(false)
            sync.setForeground(foreground)
            recoveryBusy = false
            if (foreground) updates.foreground()
            addonUpdates.foreground(foreground)
            if (sync.connected) restored.checkpoint?.let { library.load(it.account, prefs) }
        }
    }

    fun layout(value: SpaceLayout) = save(profile.saveLayout(value), false)

    private fun save(value: Profile, reconcile: Boolean = true) {
        if (!ready || value == profile) return
        val next = if (value.sidebar.items !== profile.sidebar.items || value.temporaryTabs !== profile.temporaryTabs)
            value.retainTabs() else value
        if (preserved != null || privateMode) {
            profile = next
            if (reconcile) pool.reconcile(next.sidebar)
            if (pageSearch?.tab !== pool.active) pageSearch = null
            return
        }
        if (profile.sidebar.items !== next.sidebar.items || profile.closed !== next.closed || profile.archived !== next.archived ||
            profile.preferences.rememberHistory != next.preferences.rememberHistory) journal.retain(next)
        val checkLocks = locks.enabled && profile.sidebar.items !== next.sidebar.items
        profile = next
        if (checkLocks) pool.enforceLocks(locks.restricted)
        pool.containers.configure(next)
        routing.retain(next.sidebar)
        store.write(next)
        if (reconcile) pool.reconcile(next.sidebar)
        if (pageSearch?.tab !== pool.active) pageSearch = null
    }

    fun change(next: Sidebar, reconcile: Boolean = true, temporaryTab: String? = null) {
        val recordsChanged = next.items != sidebar.items
        val updated = if (profile.checkpoint == null && next.removed.isNotEmpty())
            next.copy(removed = emptySet()) else next
        val isolated = if (temporaryTab == null || privateMode) profile.temporaryTabs else profile.temporaryTabs + temporaryTab
        save(profile.copy(sidebar = updated, temporaryTabs = isolated), reconcile)
        if (recordsChanged && !privateMode && !recovering) sync.edited()
    }

    fun configure(value: Preferences) {
        if (privateMode && (value.rememberHistory || value.autofill || value.suggestKey != null ||
            value.syncMode != SyncMode.PAUSED || value.syncTabs || value.syncHistory || value.syncBookmarks)) return
        if (sync.connected && (value.includeRegular != prefs.includeRegular ||
            value.firefoxEngines() != prefs.firefoxEngines())) return
        save(profile.copy(preferences = value, idleTabs = if (value.archiveLocalTabs) profile.idleTabs else emptyMap()), false)
        pool.configure(value, profile.sites)
    }

    fun setRule(rule: LinkRule, previous: String? = null) {
        save(profile.saveRule(rule, previous), false)
    }

    fun forgetRule(domain: String) {
        save(profile.copy(routes = profile.routes - domain), false)
    }

    fun setSite(host: String, settings: SiteSettings) {
        save(profile.withSite(host, settings), false)
        pool.configure(prefs, profile.sites)
    }

    fun desktopSite(tab: LiveTab, value: Boolean) {
        val host = Address.domain(tab.page.url) ?: return
        tab.desktopOverride = null
        setSite(host, profile.site(tab.page.url).copy(desktop = value.takeIf { it || tabSettings(tab.id).desktop }))
        pool.desktopOnce(tab, null)
    }

    fun clearHost(host: String) {
        if (privateMode) return
        val key = Address.siteKey(host) ?: return
        pool.icons.remove(key)
        save(profile.copy(icons = profile.icons - key), false)
        runtime.storageController.clearDataFromHost(key, StorageController.ClearFlags.SITE_DATA or
            StorageController.ClearFlags.ALL_CACHES).accept({ notice("Site data cleared") }, { notice("Couldn’t clear site data") })
    }

    val combinedLibrary: Profile
        get() {
            if (restricted) return publicLibrary
            if (privateMode || !sync.connected || profile.checkpoint == null) return profile
            val remote = library.snapshot
            return profile.copy(
                history = (remote.history + profile.history).distinctBy { it.url },
                bookmarks = (profile.bookmarks + remote.bookmarks.map { it.page }).distinctBy { it.url },
            )
        }

    private fun editLibrary(history: Boolean, change: (FirefoxStore) -> Unit) {
        val account = profile.checkpoint?.account ?: return
        if (!sync.connected || sync.disconnecting) return
        viewModelScope.launch {
            library.edit(account, prefs, history, change)
            sync.edited()
        }
    }

    fun bookmark(page: Page) {
        if (privateMode) return
        if (restricted) return locks.request { bookmark(page) }
        val own = profile.bookmarks.any { it.url == page.url }
        val remote = library.snapshot.bookmarks.firstOrNull { it.page.url == page.url }
        when {
            own || !prefs.syncBookmarks || profile.checkpoint == null -> save(profile.toggleBookmark(page), false)
            remote == null -> editLibrary(false) { it.addBookmark(page) }
            else -> panel = Panel.Confirm("Remove this bookmark from Firefox Sync?", "Remove") {
                panel = null
                editLibrary(false) { it.removeBookmark(remote) }
            }
        }
    }

    fun removeVisit(page: Page) {
        if (prefs.syncHistory && page in library.snapshot.history) {
            panel = Panel.Confirm("Remove visits to this address from Firefox Sync?", "Remove") {
                panel = null
                editLibrary(true) { it.forget(page) }
            }
        } else forget(page)
    }

    fun forget(page: Page? = null) {
        if (privateMode) return
        undo = null
        if (page == null) pool.clearHistory()
        save(profile.copy(
            history = if (page == null) emptyList() else profile.history - page,
            closed = if (page == null) emptyList() else profile.closed.filterNot {
                it.page.url == page.url || it.tab.url == page.url
            },
        ), false)
    }

    fun clearClosed() {
        undo = null
        save(profile.copy(closed = emptyList()), false)
    }

    override val trackIdle get() = ready && !privateMode && !recovering && prefs.archiveLocalTabs

    override fun archiveIdle(id: String, clean: Boolean) {
        if (!ready || privateMode || recovering || (id !in profile.idleTabs && !prefs.archiveLocalTabs)) return
        val at = if (clean && id !in sidebar.selected.values) System.currentTimeMillis() else null
        save(profile.withIdleTab(id, at), false)
    }

    private fun tidyArchive() {
        if (!ready || privateMode || recovering || profile.idleTabs.isEmpty()) return
        val next = profile.archiveIdle(System.currentTimeMillis(), pool.residentIds)
        if (next != profile) save(next)
    }

    fun archiveTab(id: String) {
        val tab = sidebar.items[id] ?: return
        if (privateMode || recovering || !profile.canArchive(id)) return
        fun apply() {
            val origin = panel
            viewModelScope.launch {
                val safe = pool.readyToArchive(id)
                if (panel !== origin || privateMode || recovering || sidebar.items[id] != tab) return@launch
                if (!safe) {
                    notice("Finish editing or playing media before archiving this tab.")
                    return@launch
                }
                val next = profile.archiveTab(id, System.currentTimeMillis())
                if (next === profile) return@launch
                dismiss()
                save(next)
                sync.edited()
                val saved = next.archived.first()
                undo = Undo("Tab archived") { restoreArchived(saved) }
            }
        }
        if (sync.connected && (prefs.includeRegular || prefs.syncTabs)) {
            panel = Panel.Confirm("Archive this tab? Sync can close it on your other devices.", "Archive", ::apply)
        } else apply()
    }

    fun restoreArchived(item: ArchivedTab, owner: String? = null) {
        if (privateMode || recovering || item !in profile.archived) return
        val next = profile.restoreArchived(item, owner, sync.busy && profile.checkpoint != null)
        if (next == null) {
            panel = Panel.RestoreArchive(item)
            return
        }
        undo = null
        dismiss()
        save(next)
        sync.edited()
    }

    fun forgetArchived(item: ArchivedTab) {
        if (privateMode || recovering || item !in profile.archived) return
        panel = Panel.Confirm("Remove this tab from the archive?", "Remove") {
            if (!privateMode && !recovering) {
                undo = null
                save(profile.copy(archived = profile.archived - item), false)
                panel = Panel.Archive
            }
        }
    }

    fun applyBatch(review: TabBatch) {
        if (recovering || restricted || panel !is Panel.Bulk) return
        val next = review.applyTo(profile)
        if (next == null) {
            panel = Panel.Bulk()
            notice("These tabs changed. Select them again.")
            return
        }
        dismiss()
        if (review.target != null) {
            applyMove(next.sidebar)
            return
        }
        save(next)
        undo = null
        if (privateMode) {
            if (privateCount == 0) closePrivate()
            return
        }
        sync.edited()
        val ids = review.ids
        val entries = next.closed.filter { it.tab.id in ids }
        if (entries.size != ids.size) return
        undo = Undo(if (entries.size == 1) "Tab closed" else "${entries.size} tabs closed") {
            var restored = profile
            for (entry in entries) {
                val reopened = restored.reopen(entry, newIdentity = sync.busy && profile.checkpoint != null)
                if (reopened == null) {
                    notice("Some tabs changed. Check Recently closed.")
                    return@Undo
                }
                restored = reopened
            }
            save(restored)
            sync.edited()
        }
    }

    private fun closeTab(id: String) {
        val next = profile.closeTab(id)
        if (next == profile) return
        save(next)
        if (privateMode) {
            undo = null
            if (privateCount == 0) closePrivate()
            return
        }
        sync.edited()
        val entry = next.closed.firstOrNull()?.takeIf { it.tab.id == id } ?: return
        undo = Undo("Tab closed") { reopen(entry) }
    }

    fun reopen(entry: ClosedTab? = profile.closed.firstOrNull(), owner: String? = null) {
        if (entry == null || entry !in profile.closed) return
        if (restricted) return locks.request { reopen(entry, owner) }
        undo = null
        val next = profile.reopen(entry, owner, newIdentity = sync.busy && profile.checkpoint != null)
        if (next == null) {
            panel = Panel.Reopen(entry)
            return
        }
        dismiss()
        save(next)
        sync.edited()
    }

    fun clearSiteData() {
        if (privateMode) return
        pool.icons.clear()
        save(profile.copy(icons = emptyMap()), false)
        runtime.storageController.clearData(StorageController.ClearFlags.SITE_DATA or
            StorageController.ClearFlags.ALL_CACHES).accept({ notice("Site data cleared") }, { notice("Couldn’t clear site data") })
    }

    fun notice(message: String) = Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()

    private fun credentialDocument(): Any? {
        if (!ready || shielded || recovering || glances.current != null || addons.popup != null || panel != null ||
            finder != null || (drawer && !docked)) return null
        return sync.signingIn ?: pool.active?.takeIf { it.session.isOpen && it.secure && !it.failed }?.document
    }

    fun foreground(value: Boolean) {
        foreground = value
        if (!value) locks.lock()
        if (value && reconcileOnResume && !privateMode && !recovering) {
            reconcileOnResume = false
            pool.reconcile(sidebar)
        }
        pool.foreground(value)
        if (privateMode) return
        if (value) tidyArchive()
        if (ready && !recovering) sync.setForeground(value)
        addonUpdates.foreground(ready && !recovering && value)
        if (ready && value && !recovering) updates.foreground()
    }

    fun findInPage() {
        val tab = pool.active?.takeIf { it.session.isOpen && !it.failed } ?: return
        dismiss()
        pageSearch = PageSearch(tab)
    }

    fun showFinder(edit: Boolean = false, initial: String? = null) {
        if (!ready || recovering || sync.signingIn != null) return
        if (shielded) return locks.request { showFinder(edit, initial) }
        val item = if (edit) sidebar.active else null
        panel = null
        drawer = false
        pageSearch = null
        finder = Finder(initial ?: item?.let { sidebar.page(it).url }.orEmpty(), item?.id)
    }

    fun submit(input: String) = submit(spacePrefs.input(input))

    fun submit(input: SearchInput) {
        val url = input.resolve()
        if (url == null) {
            if (input.query.isNotBlank()) notice("Couldn’t open that address")
            return
        }
        val current = pool.active
        val editing = finder?.editId
        if (current != null && editing == current.id && !current.crashed) {
            dismiss()
            current.failed = false
            current.session.loadUri(url)
        } else open(url)
    }

    fun receive(intent: Intent) {
        BrowserRequest.parse(intent)?.let { receive(it) }
    }

    fun receive(request: BrowserRequest) {
        val app = getApplication<MellowBrowser>()
        if (request is BrowserRequest.Recovery) {
            if (ready && !recovering && app.recoveryRequested) enterRecovery()
            return
        }
        if (recovering) return
        if (!ready) {
            if (pendingIntents.size < 24) pendingIntents.addLast(request)
            return
        }
        when (request) {
            is BrowserRequest.Alert -> if (!app.alerts.pending(request.key)) return
            is BrowserRequest.Player -> if (privateMode || app.playback.owner?.token != request.owner) return
            is BrowserRequest.Transfers -> if (downloads.notificationKey != request.key) return
            else -> Unit
        }
        if (shielded || (request is BrowserRequest.Alert && locks.restricted)) {
            locks.request { receive(request) }
            return
        }
        when (request) {
            is BrowserRequest.Alert -> {
                if (privateMode) regularTabs()
                app.alerts.consume(request.key, clicked = true)
            }
            is BrowserRequest.Player -> if (sync.signingIn == null) app.playback.owner?.let { select(it.tab.id) }
            is BrowserRequest.Transfers -> if (sync.signingIn == null) panel = Panel.Downloads
            is BrowserRequest.Open -> incoming(request.url)
            is BrowserRequest.Find -> showFinder(initial = request.text)
            BrowserRequest.Recovery -> Unit
        }
    }

    fun incoming(url: String, external: Boolean = true) = routing.incoming(url, external)

    fun pickSpace(request: Panel.PickSpace, id: String) =
        routing.choose(request, Destination.space(id), remember = false, subdomains = false)

    fun dismiss() {
        links.cancel()
        panel = null
        drawer = false
        pageSearch = null
        finder = null
    }

    fun open(url: String, owner: String = sidebar.current, background: Boolean = false,
        storage: StorageOnce = StorageOnce.DEFAULT) {
        val safe = Address.web(url) ?: return
        if (locked(owner)) return locks.request { open(safe, owner, background, storage) }
        dismiss()
        openInSidebar(sidebar.open(safe, owner), storage, background)
    }

    fun openInSidebar(opened: Sidebar, storage: StorageOnce, background: Boolean = false) {
        if (opened === sidebar) return
        val item = opened.active ?: return
        if (locked(item.space)) return
        val id = item.id
        if (!privateMode && storage == StorageOnce.PERSISTENT) pool.containers.keepForVisit(id, item.url)
        val next = if (background) opened.copy(selected = sidebar.selected, current = sidebar.current) else opened
        change(next, temporaryTab = id.takeIf { storage == StorageOnce.TEMPORARY })
        if (background) notice("Opened in background")
    }

    fun select(id: String) {
        if (locked(id)) return locks.request { select(id) }
        val item = sidebar.items[id] ?: return
        when {
            item.kind == "folder" && item.live && !recovering && !privateMode -> panel = Panel.LiveFolder(id)
            item.kind == "folder" -> change(sidebar.collapse(id))
            item.kind == "space" -> change(sidebar.switch(id))
            item.isTab && Address.web(item.url) != null -> {
                dismiss()
                if (id != pool.active?.id) switchStarted = android.os.SystemClock.elapsedRealtime()
                change(sidebar.select(id))
            }
            else -> notice("This tab needs desktop Zen")
        }
    }

    fun resetPin(id: String) {
        if (locked(id)) return locks.request { resetPin(id) }
        if (sidebar.items[id]?.pinned != true) return
        dismiss()
        if (!privateMode) journal.forget(id)
        change(sidebar.resetPin(id).select(id))
    }

    fun drop(request: Drop) {
        if (locked(request.source) || locked(request.target)) return locks.request { drop(request) }
        val after = profile.drop(request)
        if (after == sidebar) return
        if (request.source !in after.items) {
            confirmUnpin(request.source, request.target) { profile.drop(request) }
        } else applyMove(after)
    }

    fun applyMove(after: Sidebar) {
        val before = sidebar
        if (before == after) return
        val undoMove = UndoMove(before, after)
        val checkpoint = profile.checkpoint
        change(after)
        undo = Undo("Moved") {
            val restored = if (checkpoint == profile.checkpoint) undoMove.apply(sidebar) else null
            if (restored != null) change(restored)
            else notice("The sidebar changed. Move the item again to adjust its position.")
        }
    }

    fun move(id: String, shelf: Shelf, owner: String = sidebar.current, folder: String? = null) {
        if (locked(id) || locked(owner) || shelf == Shelf.ESSENTIAL && restricted) {
            return locks.request { move(id, shelf, owner, folder) }
        }
        if (shelf == Shelf.TAB && profile.separateOnUnpin(id)) {
            confirmUnpin(id, owner) { profile.moveTab(id, shelf, owner, folder) }
        } else {
            panel = null
            change(profile.moveTab(id, shelf, owner, folder))
        }
    }

    private fun confirmUnpin(id: String, target: String, resolve: () -> Sidebar) {
        val checkpoint = profile.checkpoint
        val source = sidebar.items[id] ?: return
        val anchor = sidebar.items[target] ?: return
        lateinit var confirmation: Panel.Confirm
        confirmation = Panel.Confirm("Remove this pin from Zen and keep the tab on this device?", "Unpin") {
            if (panel !== confirmation) return@Confirm
            panel = null
            if (checkpoint != profile.checkpoint || !profile.separateOnUnpin(id) ||
                locked(id) || locked(target) || source != sidebar.items[id] || anchor != sidebar.items[target]) {
                notice("The sidebar changed. Move the item again to adjust its position.")
                return@Confirm
            }
            val next = resolve()
            if (id in next.items) return@Confirm
            val replacement = (next.items.keys - sidebar.items.keys).singleOrNull() ?: return@Confirm
            undo = null
            change(next, temporaryTab = replacement.takeIf { id in profile.temporaryTabs })
        }
        panel = confirmation
    }

    fun remove(id: String) {
        if (locked(id)) return locks.request { remove(id) }
        val item = sidebar.items[id] ?: return
        if (!sidebar.canRemove(id)) return
        fun apply() {
            panel = null
            if (item.isTab) closeTab(id) else change(sidebar.remove(id))
        }
        if (item.regular) apply()
        else {
            val target = if (profile.checkpoint != null && prefs.syncMode == SyncMode.TWO_WAY) " from Zen on your other devices" else ""
            panel = Panel.Confirm("Remove “${item.label.take(80)}”$target?", "Remove", ::apply)
        }
    }

    override fun iconArrived(host: String, data: String) = save(profile.withIcon(host, data), false)

    override fun pageChanged(id: String, page: Page, finished: Boolean) {
        if (sidebar.items[id]?.isTab != true) return
        if (id in profile.idleTabs && page.url != sidebar.items[id]?.url) archiveIdle(id, false)
        change(sidebar.navigate(id, page.url, page.title), reconcile = false)
        if (finished && prefs.rememberHistory) {
            if (prefs.syncHistory && profile.checkpoint != null) editLibrary(true) { it.visit(page) }
            else save(profile.visit(page), false)
        }
    }

    override fun openWindow(opener: String, url: String, container: String?): String? {
        if (opener != sidebar.active?.id) return null
        val updated = sidebar.open(url, sidebar.current, container)
        if (updated === sidebar) return null
        change(updated, reconcile = false, temporaryTab = updated.active?.id?.takeIf { opener in profile.temporaryTabs })
        return sidebar.active?.id
    }

    override fun pageClosed(id: String) {
        val item = sidebar.items[id] ?: return
        if (item.regular && sidebar.canRemove(id)) closeTab(id)
        else if (sidebar.active?.id == id) change(sidebar.copy(selected = sidebar.selected - sidebar.current))
    }

    override fun linkRequest(tab: LiveTab, url: String): GeckoResult<AllowOrDeny>? = routing.tapped(tab, url)

    override fun cancelLink() = links.cancel()

    override fun linkMenu(url: String) {
        // Gecko may already have queued a long press when the page stopped receiving input.
        if (foreground && !drawer && finder == null && panel == null) panel = Panel.Link(url)
    }

    override fun download(response: WebResponse) {
        if (response.body == null) return notice("Download unavailable")
        if (file != null) {
            response.body?.close()
            notice("Finish choosing where to save the previous file first.")
        } else file = response
    }

    fun saveDownload(uri: Uri?) {
        val response = file ?: return
        file = null
        if (uri == null) {
            response.body?.close()
            return
        }
        if (downloads.begin(response, uri, privateMode) == null) notice("Couldn’t start the download")
        else if (!restricted) panel = Panel.Downloads
    }

    override fun onCleared() {
        passkeys.finish(android.app.Activity.RESULT_CANCELED, null)
        links.cancel()
        sync.profile.window = null
        sync.setForeground(false)
        getApplication<MellowBrowser>().releaseSync(sync)
        addons.close()
        pool.close()
        downloads.forgetPrivate()
        file?.body?.close()
    }
}
