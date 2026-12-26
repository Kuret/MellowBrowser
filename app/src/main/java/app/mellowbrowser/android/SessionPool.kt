package app.mellowbrowser.android

import android.app.ActivityManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import app.mellowbrowser.core.*
import kotlinx.coroutines.*
import org.mozilla.geckoview.*

internal class LiveTab(val id: String, val container: String?, val session: GeckoSession, initial: Page,
    val persist: Boolean = true, val temporary: TemporaryContext? = null) {
    val durable get() = persist && temporary == null
    var storageChanges = emptyList<Long>()
    var loadStarted = 0L
    var firstPaintMs = -1L
    var document by mutableStateOf(Any())
    var readerPosition = 0 to 0
    var page by mutableStateOf(initial)
    var progress by mutableIntStateOf(100)
    var secure by mutableStateOf(false)
    var previous by mutableStateOf<List<Visit>>(emptyList())
    var back by mutableStateOf(false)
    var forward by mutableStateOf(false)
    var desktop by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var blocked by mutableIntStateOf(0)
    var fullscreen by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var inPicture by mutableStateOf(false)
    var onScreen = false
    var keepForm = false
    var eviction: Job? = null
    var crashed by mutableStateOf(false)
    var restoreOnShow = false

    var grants by mutableStateOf<Set<Access>>(emptySet())
    var temporaryPermissions = emptyList<GeckoSession.PermissionDelegate.ContentPermission>()
    var permissions by mutableStateOf<List<GeckoSession.PermissionDelegate.ContentPermission>>(emptyList())
    var desktopOverride: Pair<String, Boolean>? = null
    var protected by mutableStateOf(session.settings.useTrackingProtection)
        private set

    fun applySite(url: String, site: SiteSettings, defaultProtection: Boolean, desktopDefault: Boolean = false): Boolean {
        val domain = Address.domain(url)
        if (desktopOverride?.first != domain) desktopOverride = null
        val filtered = site.protection ?: defaultProtection
        val useDesktop = desktopOverride?.second ?: site.desktop ?: desktopDefault
        if (useDesktop == desktop && filtered == protected) return false
        protected = filtered
        session.settings.useTrackingProtection = filtered
        desktop = useDesktop
        session.settings.apply {
            userAgentMode = if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            viewportMode = if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        return true
    }
}

internal interface BrowserEvents {
    fun tabSettings(id: String): Preferences
    fun protectedTab(id: String): Boolean
    fun hiddenTab(id: String): Boolean
    fun pageChanged(id: String, page: Page, finished: Boolean)
    fun iconArrived(host: String, data: String)
    fun openWindow(opener: String, url: String, container: String?): String?
    fun pageClosed(id: String)
    val trackIdle: Boolean
    fun archiveIdle(id: String, clean: Boolean)
    fun linkRequest(tab: LiveTab, url: String): GeckoResult<AllowOrDeny>?
    fun cancelLink()
    fun linkMenu(url: String)
    fun download(response: WebResponse)
}

/** The sidebar may contain thousands of synced tabs. Only visited tabs own a GeckoSession. */
internal class SessionPool(
    private val runtime: GeckoRuntime,
    private val events: BrowserEvents,
    val prompts: WebPrompts,
    private val journal: SessionJournal,
    private val application: MellowBrowser,
    private val scope: CoroutineScope,
) {
    val containers = TabContainers(application.temporary::issue, application.temporary::retire)
    private val regular = linkedMapOf<String, LiveTab>()
    private val privateTabs = linkedMapOf<String, LiveTab>()
    private var privateContext: String? = null
    private var parkedPrivate: LiveTab? = null
    private var privateMode by mutableStateOf(false)
    private val sessions get() = if (privateMode) privateTabs else regular
    private val parked get() = if (privateMode) regular else privateTabs
    private fun owns(tab: LiveTab) = sessions[tab.id] === tab || parked[tab.id] === tab
    var recovery = false
    var preview by mutableStateOf<LiveTab?>(null)
        private set
    private var retiringPreview: LiveTab? = null
    private val previewTimeout = Runnable { finishPreview() }
    private val memory = application.getSystemService(ActivityManager::class.java)
    var limit by mutableIntStateOf(1)
        private set
    val liveCount get() = sessions.size
    var formChecks = 0
        private set
    private val main = Handler(Looper.getMainLooper())
    private var foreground = true
    var active by mutableStateOf<LiveTab?>(null)
        private set
    var visibleTabs by mutableStateOf<Map<String, LiveTab>>(emptyMap())
        private set
    val permissions = SitePermissions(application, runtime) { active?.takeIf { foreground } }
    init {
        application.alerts.allowed = { origin ->
            regular.values.none { events.protectedTab(it.id) && Address.origin(it.page.url) == origin } &&
                sessions.values.any { it.durable && Access.NOTIFICATIONS in it.grants && Address.origin(it.page.url) == origin }
        }
    }
    private val regularIcons = mutableStateMapOf<String, Bitmap>()
    private val privateIcons = mutableStateMapOf<String, Bitmap>()
    val icons get() = if (privateMode) privateIcons else regularIcons
    val protection = Protection(runtime) {
        for (tab in regular.values) attach(tab)
    }.apply { start() }

    private fun attach(tab: LiveTab) {
        if (!tab.persist) return
        protection.attach(tab.session, { tab.protected }, allowRejection = { url ->
            events.tabSettings(tab.id).rejectCookies && foreground && active === tab && preview == null && !privateMode &&
                Address.origin(url) == Address.origin(tab.page.url) && sites[Address.domain(url)]?.keepBanners != true
        }) { origin, bitmap, data ->
            val host = Address.host(origin)
            if (sessions[tab.id] === tab && host == Address.host(tab.page.url) && host.isNotEmpty()) {
                icons[host] = bitmap
                events.iconArrived(host, data)
                if (icons.size > 200) icons.remove(icons.keys.first())
            }
        }
    }

    private var sites: Map<String, SiteSettings> = emptyMap()

    fun configure(prefs: Preferences, choices: Map<String, SiteSettings>) {
        sites = choices
        if (!privateMode) {
            protection.spaceOverrides = prefs.spaces.values.any { it.protect != null && it.protect != prefs.protect }
            protection.overrides = sites.mapNotNull { (host, site) -> site.protection?.let { host to it } }.toMap()
            protection.enabled = prefs.protect
            protection.stripParameters = prefs.stripParameters
            val blocking = runtime.settings.contentBlocking
            if (blocking.queryParameterStrippingEnabled != prefs.stripParameters) {
                blocking.setQueryParameterStrippingEnabled(prefs.stripParameters)
            }
            if (blocking.queryParameterStrippingPrivateBrowsingEnabled != prefs.stripParameters) {
                blocking.setQueryParameterStrippingPrivateBrowsingEnabled(prefs.stripParameters)
            }
        }
        sessions.values.forEach { tab ->
            if (applySite(tab, tab.page.url) && tab.id in visibleTabs && tab.session.isOpen) tab.session.reload()
        }
    }

    private fun applySite(tab: LiveTab, url: String): Boolean {
        val settings = events.tabSettings(tab.id)
        return tab.applySite(url, sites[Address.domain(url)] ?: SiteSettings(), privateMode || settings.protect, settings.desktop)
    }

    fun desktopOnce(tab: LiveTab, value: Boolean?) {
        val host = Address.domain(tab.page.url) ?: return
        tab.desktopOverride = value?.let { host to it }
        if (applySite(tab, tab.page.url) && tab.session.isOpen) tab.session.reload()
    }

    /** Park the previous window without sharing its active document or prompt delegates. */
    fun usePrivate(value: Boolean) {
        if (privateMode == value) return
        finishPreview()
        // Android may have reclaimed the last parked private renderer during Glance.
        val lastPrivate = value && privateContext != null && privateTabs.values.none { it.session.isOpen }
        closePreview(resume = false, waitForPrivatePage = lastPrivate)
        prompts.dismiss()
        prompts.owner = null
        events.cancelLink()
        visibleTabs.values.forEach { activate(it, false) }
        active = null
        visibleTabs = emptyMap()
        application.video.close()
        application.playback.owner?.tab?.let(application.playback::detach)
        // Stop capture, playback and any fullscreen documents before switching windows.
        sessions.values.filter { it.grants.isNotEmpty() || it.playing || it.fullscreen }.forEach(::release)
        // Gecko drops all private cookies when its last private session closes. Keep
        // one of the user's tabs inactive while the private window is parked.
        if (value) {
            parkedPrivate?.session?.takeIf { it.isOpen }?.setPriorityHint(GeckoSession.PRIORITY_DEFAULT)
            parkedPrivate = null
        } else {
            parkedPrivate = privateTabs.values.lastOrNull { it.session.isOpen }
            parkedPrivate?.session?.setPriorityHint(GeckoSession.PRIORITY_HIGH)
        }
        if (value && privateContext == null) privateContext = "private-" + java.util.UUID.randomUUID()
        privateMode = value
    }

    fun discardPrivate() {
        check(!privateMode)
        privateTabs.values.toList().forEach(::release)
        privateIcons.clear()
        privateContext?.let(runtime.storageController::clearDataForSessionContext)
        privateContext = null
    }

    val residentIds get() = regular.keys.toSet()

    suspend fun readyToArchive(id: String): Boolean {
        if (privateMode) return false
        val tab = regular[id] ?: return true
        val source = tab.document
        fun settled() = tab.durable && tab.progress == 100 && !tab.playing && !tab.inPicture &&
            !tab.fullscreen && tab.grants.isEmpty() && tab.session.isOpen && !tab.crashed &&
            regular[id] === tab && tab.document === source
        if (!settled()) return false
        val clean = kotlinx.coroutines.withTimeoutOrNull(2500) {
            runCatching { tab.session.containsFormData().value() }.getOrNull() == false
        }
        return clean == true && settled()
    }

    fun enforceLocks(restricted: Boolean) {
        application.alerts.withdrawHidden()
        for (tab in regular.values.toList()) {
            if (!events.protectedTab(tab.id)) continue
            application.video.release(tab)
            application.playback.detach(tab)
            if (!restricted) continue
            if (tab.grants.isNotEmpty() || tab.playing || tab.fullscreen) release(tab)
            else if (tab.onScreen) activate(tab, false)
        }
    }

    fun foreground(value: Boolean) {
        foreground = value
        val glance = preview
        if (glance == null) visibleTabs.values.forEach { activate(it, value) }
        else activate(glance, value)
    }

    private fun activate(tab: LiveTab, value: Boolean) {
        if (value && events.hiddenTab(tab.id)) return
        if (value && tab.restoreOnShow && sessions[tab.id] === tab) {
            tab.restoreOnShow = false
            tab.crashed = false
            tab.failed = false
            tab.secure = false
            tab.back = false
            tab.forward = false
            tab.previous = emptyList()
            tab.progress = 1
            openSession(tab)
        }
        if (!tab.session.isOpen) return
        if (value) {
            tab.eviction?.cancel()
            tab.keepForm = false
            if (tab.durable) events.archiveIdle(tab.id, false)
        } else {
            permissions.cancel(tab)
            if (events.trackIdle && tab.durable && !tab.playing && tab.progress == 100 && !tab.inPicture) {
                val source = tab.document
                formChecks++
                tab.session.containsFormData().accept({
                    if (tab.document !== source || !owns(tab) || tab.onScreen) return@accept
                    if (!tab.playing && !tab.inPicture && !tab.fullscreen && tab.grants.isEmpty()) {
                        events.archiveIdle(tab.id, it == false)
                    }
                }, {})
            }
        }
        tab.onScreen = value
        tab.session.setActive(value || tab.inPicture)
        runtime.webExtensionController.setTabActive(tab.session, value && tab === active && tab.persist)
    }

    fun releaseStale(sidebar: Sidebar) {
        val stale = sessions.values.filter { tab ->
            val item = sidebar.items[tab.id]
            item == null || item.container != tab.container || sidebar.page(item).url != tab.page.url
        }
        stale.forEach { release(it) }
    }

    fun reconcile(sidebar: Sidebar) {
        releaseStale(sidebar)
        if (!recovery && !privateMode) {
            containers.retain(sidebar)
            for (tab in sessions.values) {
                if (applySite(tab, tab.page.url) && tab.id in visibleTabs && tab.session.isOpen) tab.session.reload()
            }
        }
        val selected = sidebar.active?.id
        val ids = if (selected in visibleTabs) visibleTabs.keys.filter(sidebar::canDisplay) else listOfNotNull(selected)
        display(sidebar, ids)
    }

    private fun obtain(sidebar: Sidebar, id: String): LiveTab {
        val record = sidebar.items.getValue(id)
        val existing = sessions.remove(id)
        val current = existing ?: create(id, record.container, sidebar.page(record))
        sessions[id] = current
        if (existing == null) openSession(current)
        return current
    }

    private fun openSession(tab: LiveTab) {
        tab.session.open(runtime)
        val saved = journal.restore(tab)
        if (saved == null) tab.session.loadUri(tab.page.url)
        else runCatching { tab.session.restoreState(saved) }.onFailure {
            journal.forget(tab.id)
            tab.session.loadUri(tab.page.url)
        }
    }

    /** All panes remain active in Gecko. Only the focused one owns prompts and the extension tab. */
    fun display(sidebar: Sidebar, ids: List<String>) {
        val selected = sidebar.active?.id?.takeUnless(events::hiddenTab)
        if (selected != null && selected !in ids) return
        val next = if (selected == null) emptyMap() else ids.distinct().filter(sidebar::canDisplay).filterNot(events::hiddenTab)
            .associateWith { obtain(sidebar, it) }
        val old = active
        val current = next[selected]
        val previous = visibleTabs
        if (old === current && previous == next) return
        if (old !== current) {
            events.cancelLink()
            prompts.dismiss()
            old?.let {
                permissions.cancel(it)
                if (it.session.isOpen) runtime.webExtensionController.setTabActive(it.session, false)
            }
        }
        active = current
        prompts.owner = current?.session
        visibleTabs = next
        previous.values.filter { next[it.id] !== it }.forEach { activate(it, false) }
        next.values.filter { it !== current && previous[it.id] !== it }.forEach { activate(it, foreground && preview == null) }
        current?.let { activate(it, foreground && preview == null) }
        trim(budget())
    }

    fun clearHistory() {
        journal.clear()
        sessions.values.filter { it.persist && it.session.isOpen }.forEach { it.session.purgeHistory() }
    }

    fun retry(tab: LiveTab) {
        if (tab.crashed) {
            tab.restoreOnShow = false
            tab.crashed = false
            if (!tab.session.isOpen) tab.session.open(runtime)
            activate(tab, foreground)
        }
        tab.failed = false
        tab.session.loadUri(tab.page.url)
    }

    fun budget(): Int {
        val info = ActivityManager.MemoryInfo()
        memory.getMemoryInfo(info)
        return MemoryBudget.sessions(info.totalMem / 1048576, info.availMem / 1048576,
            memory.isLowRamDevice, info.lowMemory)
    }

    private fun canUnload(tab: LiveTab) = tab.id !in visibleTabs && tab !== active && tab !== parkedPrivate &&
        !tab.playing && !tab.inPicture && !tab.fullscreen && tab.grants.isEmpty()

    fun trim(target: Int = 1) {
        limit = target
        val all = parked.values + sessions.values
        val remaining = all.count { it.eviction?.isActive != true } - target
        if (remaining <= 0) return
        val candidates = all.filter { it.eviction?.isActive != true && !it.keepForm && canUnload(it) }.take(remaining)
        for (tab in candidates) {
            if (!tab.session.isOpen || tab.crashed) {
                release(tab)
                continue
            }
            tab.session.flushSessionState()
            tab.eviction = scope.launch {
                // Capture the last scroll update before asking about edits in this exact document.
                delay(400)
                if (!owns(tab) || !canUnload(tab) || sessions.size + parked.size <= limit) return@launch
                val source = tab.document
                val loading = tab.progress < 100
                formChecks++
                val hasData = withTimeoutOrNull(2500) {
                    try { tab.session.containsFormData().value() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                }
                if (!owns(tab) || !canUnload(tab)) return@launch
                tab.eviction = null
                when (MemoryBudget.afterFormCheck(hasData, sameDocument = source === tab.document,
                    finishedDuringCheck = loading && tab.progress == 100)) {
                    MemoryBudget.FormDecision.KEEP -> tab.keepForm = true
                    MemoryBudget.FormDecision.UNLOAD -> if (sessions.size + parked.size > limit) release(tab)
                    MemoryBudget.FormDecision.RECHECK -> Unit
                }
                // Recheck the new or newly loaded page only if we still need the space.
                // An unanswered query on a settled page keeps it alive without polling.
                if (sessions.size + parked.size > limit) trim(limit)
            }
        }
    }

    fun memoryPressure(hidden: Boolean) {
        trim(if (hidden) minOf(2, budget()) else 1)
    }

    private fun release(tab: LiveTab) {
        tab.eviction?.cancel()
        if (tab === parkedPrivate) parkedPrivate = null
        application.video.release(tab)
        application.playback.detach(tab)
        if (regular[tab.id] === tab) regular.remove(tab.id)
        if (privateTabs[tab.id] === tab) privateTabs.remove(tab.id)
        if (visibleTabs[tab.id] === tab) visibleTabs = visibleTabs - tab.id
        permissions.leave(tab)
        if (active === tab) {
            events.cancelLink()
            prompts.dismiss()
            prompts.owner = null
            active = null
        }
        if (tab.session.isOpen) tab.session.close()
    }

    /** Glance has no sidebar record, saved state, extension icon delegate or persistent cookie jar. */
    fun preview(url: String) {
        if (recovery || Address.web(url) == null) return
        closePreview(resume = false)
        events.cancelLink()
        prompts.dismiss()
        visibleTabs.values.forEach { activate(it, false) }
        val id = "glance-" + java.util.UUID.randomUUID()
        val tab = create(id, null, Page(url), glance = true)
        preview = tab
        tab.session.open(runtime)
        activate(tab, foreground)
        tab.session.loadUri(url)
    }

    fun closePreview(resume: Boolean = true, waitForPrivatePage: Boolean = false) {
        val tab = preview ?: return
        preview = null
        finishPreview()
        retiringPreview = tab
        if (waitForPrivatePage && tab.session.isOpen) {
            // Gecko opens the destination asynchronously. Closing its last private
            // window in the meantime would erase the user's other private cookies.
            // Stop and clear Glance now, then close it once Gecko starts the new page.
            activate(tab, false)
            tab.session.stop()
            tab.session.purgeHistory()
            runtime.storageController.clearDataForSessionContext(tab.id)
            main.postDelayed(previewTimeout, 5_000)
        } else finishPreview()
        if (resume) visibleTabs.values.forEach { activate(it, foreground) }
    }

    private fun finishPreview() {
        val tab = retiringPreview ?: return
        retiringPreview = null
        main.removeCallbacks(previewTimeout)
        if (tab.session.isOpen) tab.session.close()
        runtime.storageController.clearDataForSessionContext(tab.id)
    }

    fun unloadAll() {
        finishPreview()
        closePreview(resume = false)
        prompts.dismiss()
        sessions.values.toList().forEach(::release)
    }

    fun close() {
        if (privateMode) usePrivate(false)
        discardPrivate()
        unloadAll()
        containers.close()
        application.alerts.allowed = null
        protection.release()
        main.removeCallbacksAndMessages(null)
    }

    private fun create(id: String, container: String?, page: Page, glance: Boolean = false,
        opener: String? = null): LiveTab {
        val regularTab = !recovery && !glance && !privateMode
        val temporary = if (regularTab) containers.acquire(id, page.url, opener) else null
        if (temporary != null) journal.forget(id)
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(!regularTab || temporary?.privateFallback == true)
            .contextId(when {
                glance -> id
                privateMode -> checkNotNull(privateContext)
                temporary != null -> temporary.id
                else -> container?.let { "zen-$it" }
            })
            .useTrackingProtection(privateMode || protection.enabled)
            .build()
        val session = GeckoSession(settings)
        val tab = LiveTab(id, container, session, page, persist = regularTab, temporary = temporary)
        applySite(tab, page.url)
        val delegate = Delegates(tab)
        session.navigationDelegate = delegate
        session.historyDelegate = delegate
        session.progressDelegate = delegate
        session.contentDelegate = delegate
        session.contentBlockingDelegate = delegate
        session.mediaSessionDelegate = delegate
        if (!recovery && !glance) {
            session.promptDelegate = prompts
            session.permissionDelegate = permissions
        }
        attach(tab)
        return tab
    }

    // Gecko's context ID is immutable once a session opens. Retire the old document before
    // issuing a new top-level load, without forwarding POST data, a referrer or any history.
    private fun replaceStorage(tab: LiveTab, url: String) {
        if (sessions[tab.id] !== tab || events.hiddenTab(tab.id)) return
        val now = android.os.SystemClock.elapsedRealtime()
        val previous = tab.storageChanges.filter { now - it < 15_000 }
        if (previous.size >= 8) {
            tab.failed = true
            tab.progress = 100
            return
        }
        val focused = active === tab
        val shown = visibleTabs[tab.id] === tab
        release(tab)
        journal.forget(tab.id)
        val page = Page(url)
        events.pageChanged(tab.id, page, false)
        val replacement = create(tab.id, tab.container, page)
        replacement.storageChanges = previous + now
        sessions[tab.id] = replacement
        replacement.session.open(runtime)
        if (focused) {
            active = replacement
            prompts.owner = replacement.session
        }
        if (shown) visibleTabs = visibleTabs + (tab.id to replacement)
        activate(replacement, shown && foreground && preview == null)
        replacement.session.loadUri(url)
    }

    private fun attachWindow(child: LiveTab, opener: LiveTab) {
        if (sessions[child.id] !== child || events.hiddenTab(child.id)) return
        if (!child.session.isOpen) {
            sessions.remove(child.id)
            events.pageClosed(child.id)
            return
        }
        if (active === opener) {
            prompts.dismiss()
            visibleTabs.values.forEach { activate(it, false) }
            visibleTabs = mapOf(child.id to child)
            active = child
            prompts.owner = child.session
            activate(child, foreground)
            trim(budget())
        }
    }

    private inner class Delegates(private val tab: LiveTab) : GeckoSession.NavigationDelegate,
        GeckoSession.ProgressDelegate, GeckoSession.HistoryDelegate, GeckoSession.ContentDelegate, ContentBlocking.Delegate, MediaSession.Delegate {

        private val live get() = !events.hiddenTab(tab.id) && (sessions[tab.id] === tab || preview === tab)
        private val visible get() = live && preview == null && active === tab

        private fun changed(finished: Boolean = false) {
            if (live && preview !== tab) events.pageChanged(tab.id, tab.page, finished)
        }

        override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
            if (!live) {
                if (events.hiddenTab(tab.id)) mediaSession.pause()
                return
            }
            tab.playing = true
            if (!events.protectedTab(tab.id) && (foreground || application.playback.owner?.tab === tab)) {
                application.playback.playing(tab, mediaSession)
            }
        }

        override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
            tab.playing = false
            application.playback.paused(tab)
        }

        private fun stopMedia() {
            tab.playing = false
            application.playback.detach(tab)
        }

        override fun onStop(session: GeckoSession, mediaSession: MediaSession) = stopMedia()
        override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) = stopMedia()

        override fun onLocationChange(
            session: GeckoSession,
            url: String?,
            perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
            hasUserGesture: Boolean,
        ) {
            val location = url?.let(Address::web) ?: return
            if (!live) {
                // A background redirect cannot leave an address bar showing a different origin.
                if (owns(tab) && location != tab.page.url) release(tab)
                return
            }
            if (tab.persist) containers.navigated(tab.id, location)
            applySite(tab, location)
            if (location == tab.page.url) return
            tab.page = Page(location)
            changed()
        }

        override fun onLoadRequest(session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest):
            GeckoResult<AllowOrDeny>? {
            if (!live) return GeckoResult.deny()
            val uri = request.uri
            if (uri == "about:blank" || uri.startsWith("blob:")) return null
            val url = Address.web(uri) ?: return GeckoResult.deny()
            val sameWindow = request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW
            if (preview === tab && !sameWindow) {
                if (request.hasUserGesture) main.post { if (preview === tab) tab.session.loadUri(url) }
                return GeckoResult.deny()
            }
            fun proceed(): AllowOrDeny {
                if (!live) return AllowOrDeny.DENY
                if (!sameWindow) return AllowOrDeny.ALLOW
                if (tab.persist && containers.wantsTemporary(tab.id, url) != (tab.temporary != null)) {
                    main.post { replaceStorage(tab, url) }
                    return AllowOrDeny.DENY
                }
                applySite(tab, url)
                return AllowOrDeny.ALLOW
            }
            if (visible && foreground && request.hasUserGesture && !request.isRedirect && !request.isDirectNavigation) {
                val handoff = events.linkRequest(tab, url)
                if (handoff != null) return handoff.map { decision ->
                    if (decision == AllowOrDeny.ALLOW) proceed() else AllowOrDeny.DENY
                }
            }
            return if (proceed() == AllowOrDeny.DENY) GeckoResult.deny() else null
        }

        override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
            if (!visible || recovery) return null
            val url = Address.web(uri) ?: if (uri.isEmpty() || uri == "about:blank") tab.page.url else return null
            val id = events.openWindow(tab.id, url, tab.container) ?: return null
            val child = create(id, tab.container, Page(url), opener = tab.id)
            sessions[id] = child
            // A Gecko window.open inherits its opener's origin attributes even if the supplied
            // session has a different contextId. Open across a boundary with no opener at all.
            if (child.session.settings.contextId != tab.session.settings.contextId ||
                child.session.settings.usePrivateMode != tab.session.settings.usePrivateMode) {
                main.post {
                    if (sessions[id] === child && live) {
                        child.session.open(runtime)
                        attachWindow(child, tab)
                        child.session.loadUri(url)
                    } else if (owns(child)) release(child)
                }
                return null
            }
            // Gecko opens this object itself and requires an unopened session
            // in the result. Attach its surface only on the following loop.
            val result = GeckoResult<GeckoSession>()
            main.post {
                if (sessions[id] !== child || !live) {
                    if (owns(child)) release(child)
                    result.complete(null)
                } else {
                    result.complete(child.session)
                    main.post { attachWindow(child, tab) }
                }
            }
            return result
        }

        override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) { tab.back = canGoBack }
        override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) { tab.forward = canGoForward }

        override fun onHistoryStateChange(session: GeckoSession, historyList: GeckoSession.HistoryDelegate.HistoryList) {
            if (owns(tab)) tab.previous = historyList.previous()
        }

        override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) {
            if (owns(tab) && tab.durable) journal.capture(tab, sessionState)
        }

        override fun onPageStart(session: GeckoSession, url: String) {
            if (active === tab) finishPreview()
            application.video.release(tab)
            stopMedia()
            tab.loadStarted = android.os.SystemClock.elapsedRealtime()
            tab.firstPaintMs = -1L
            tab.keepForm = false
            tab.document = Any()
            tab.readerPosition = 0 to 0
            permissions.leave(tab)
            tab.secure = false
            tab.progress = 1
            tab.blocked = 0
            tab.failed = false
        }

        override fun onProgressChange(session: GeckoSession, progress: Int) { tab.progress = progress }

        override fun onSecurityChange(session: GeckoSession, securityInfo: GeckoSession.ProgressDelegate.SecurityInformation) {
            tab.secure = securityInfo.isSecure
        }

        override fun onTitleChange(session: GeckoSession, title: String?) {
            if (!live || title.isNullOrBlank()) return
            tab.page = tab.page.copy(title = title.take(1024))
            changed()
        }

        override fun onFirstContentfulPaint(session: GeckoSession) {
            if (visible && tab.persist && tab.loadStarted > 0 && tab.firstPaintMs < 0) {
                tab.firstPaintMs = android.os.SystemClock.elapsedRealtime() - tab.loadStarted
                application.metrics.painted(tab.firstPaintMs)
            }
        }

        override fun onPageStop(session: GeckoSession, success: Boolean) {
            tab.progress = 100
            if (live && success && !tab.failed && tab.persist) session.flushSessionState()
            if (live && success && !tab.failed) changed(true)
            // Navigation can replace a page with a form while the tab remains in the background.
            if (owns(tab) && canUnload(tab) && !tab.keepForm && sessions.size + parked.size > limit) trim(limit)
        }

        override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
            if (active === tab) finishPreview()
            if (live) {
                val location = uri?.let(Address::web)
                if (location != null) {
                    tab.page = Page(location)
                    changed()
                }
                tab.failed = true
                tab.progress = 100
            }
            return null
        }

        override fun onCloseRequest(session: GeckoSession) {
            if (live && preview !== tab) main.post { if (live) events.pageClosed(tab.id) }
        }

        override fun onCrash(session: GeckoSession) {
            application.video.release(tab)
            stopMedia()
            tab.crashed = true
            tab.failed = true
            tab.fullscreen = false
            tab.progress = 100
        }

        override fun onKill(session: GeckoSession) {
            // Android can reclaim a background renderer while Glance is on top. Do not
            // reload that page until it is visible in its own window again.
            tab.restoreOnShow = owns(tab) && !tab.onScreen && !tab.inPicture && !tab.failed
            permissions.leave(tab)
            onCrash(session)
        }
        override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) { tab.fullscreen = fullScreen }
        override fun onContentBlocked(session: GeckoSession, event: ContentBlocking.BlockEvent) { tab.blocked++ }

        override fun onContextMenu(
            session: GeckoSession,
            screenX: Int,
            screenY: Int,
            element: GeckoSession.ContentDelegate.ContextElement,
        ) {
            if (visible && !recovery) (element.linkUri ?: element.srcUri)?.let(Address::web)?.let(events::linkMenu)
        }

        override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
            // Glance covers the active tab. Only the page on top can offer a download.
            if (!recovery && live && (preview ?: active) === tab) events.download(response)
            else response.body?.close()
        }
    }
}
