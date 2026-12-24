package app.mellowbrowser.android

import android.content.Context
import androidx.compose.runtime.*
import app.mellowbrowser.core.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mozilla.appservices.places.BookmarkRoot
import mozilla.appservices.places.uniffi.*
import mozilla.appservices.remotetabs.RemoteTab
import mozilla.appservices.remotetabs.TabsStore
import mozilla.appservices.sync15.DeviceType
import mozilla.appservices.sync15.EngineChoicesModel
import mozilla.appservices.syncmanager.*
import org.json.JSONObject

internal fun Preferences.firefoxEngines() = buildList {
    if (syncBookmarks) add("bookmarks")
    if (syncHistory) add("history")
    if (syncTabs) add("tabs")
}

internal data class FirefoxBookmark(val guid: String, val page: Page)
internal data class DeviceTabs(val device: String, val tabs: List<Page>)
internal data class LibrarySnapshot(
    val bookmarks: List<FirefoxBookmark> = emptyList(),
    val history: List<Page> = emptyList(),
    val devices: List<DeviceTabs> = emptyList(),
)

internal fun firefoxParams(
    credentials: SyncCredentials,
    device: String,
    preferences: Preferences,
    persisted: String,
): SyncParams {
    val engines = preferences.firefoxEngines()
    require(engines.isNotEmpty())
    return SyncParams(
        reason = SyncReason.SCHEDULED,
        engines = SyncEngineSelection.Some(engines),
        // Never change global engine preferences on the user's other devices.
        engineChoicesModel = EngineChoicesModel.Account(emptyMap()),
        localEncryptionKeys = emptyMap(),
        authInfo = SyncAuthInfo(credentials.keyId, credentials.accessToken, credentials.scopedKey, credentials.tokenServer),
        persistedState = persisted,
        deviceSettings = DeviceSettings(device, "Mellow Browser", DeviceType.MOBILE, engines),
    )
}

/** These native SQLite files live in private, non-backed-up storage for one account. */
internal class FirefoxStore(root: File) : AutoCloseable {
    init {
        MozillaAccount.initServices()
        check(root.isDirectory || root.mkdirs())
    }

    private val places = placesApiNew(File(root, "places.sqlite").absolutePath)
    private val writer = places.newConnection(ConnectionType.READ_WRITE)
    private val tabs = TabsStore(File(root, "tabs.sqlite").absolutePath)
    private val manager = SyncManager()

    fun visit(page: Page) {
        val url = Address.web(page.url) ?: return
        writer.applyObservation(VisitObservation(url, title = page.title, visitType = VisitType.LINK))
    }

    fun forget(page: Page) { writer.deleteVisitsFor(page.url) }

    fun addBookmark(page: Page) {
        val url = Address.web(page.url) ?: return
        if (writer.bookmarksGetAllWithUrl(url).isEmpty()) {
            val entry = InsertableBookmark(parentGuid = BookmarkRoot.Mobile.id, position = BookmarkPosition.Append,
                url = url, title = page.label)
            writer.bookmarksInsert(InsertableBookmarkItem.Bookmark(entry))
        }
    }

    fun removeBookmark(item: FirefoxBookmark) {
        val original = writer.bookmarksGetByGuid(item.guid, false) as? BookmarkItem.Bookmark ?: return
        if (original.b.url == item.page.url) writer.bookmarksDelete(item.guid)
    }

    private fun bookmarks(): List<FirefoxBookmark> = buildList {
        val tree = writer.bookmarksGetTree(BookmarkRoot.Root.id) ?: return@buildList
        val stack = ArrayDeque(listOf(tree))
        while (stack.isNotEmpty()) {
            when (val item = stack.removeLast()) {
                is BookmarkItem.Bookmark -> {
                    val url = Address.web(item.b.url) ?: continue
                    add(FirefoxBookmark(item.b.guid, Page(url, item.b.title.orEmpty())))
                }
                is BookmarkItem.Folder -> stack.addAll(item.f.childNodes.orEmpty().asReversed())
                else -> Unit
            }
        }
    }

    fun history(): List<Page> = writer.getVisitPage(0, 500, 0).asSequence().filterNot { it.isHidden }.mapNotNull {
        Page(Address.web(it.url) ?: return@mapNotNull null, it.title.orEmpty())
    }.distinctBy { it.url }.toList()

    private fun devices(): List<DeviceTabs> = tabs.getAll().map { device ->
        DeviceTabs(device.clientName, device.remoteTabs.mapNotNull { tab ->
            val url = tab.urlHistory.firstOrNull()?.let(Address::web) ?: return@mapNotNull null
            Page(url, tab.title)
        })
    }.filter { it.tabs.isNotEmpty() }

    fun read(prefs: Preferences) = LibrarySnapshot(
        bookmarks = if (prefs.syncBookmarks) bookmarks() else emptyList(),
        history = if (prefs.syncHistory) history() else emptyList(),
        devices = if (prefs.syncTabs) devices() else emptyList(),
    )

    fun register(prefs: Preferences, sidebar: Sidebar) {
        if (prefs.syncBookmarks || prefs.syncHistory) places.registerWithSyncManager()
        if (prefs.syncTabs) {
            tabs.registerWithSyncManager()
            val now = System.currentTimeMillis()
            tabs.setLocalTabs(sidebar.items.values.asSequence().filter { it.isTab }.mapNotNull { tab ->
                val page = sidebar.page(tab)
                val url = Address.web(page.url) ?: return@mapNotNull null
                RemoteTab(page.label, listOf(url), null, now, pinned = tab.pinned)
            }.take(500).toList())
        }
    }

    fun sync(params: SyncParams) = manager.sync(params)

    override fun close() {
        manager.close()
        tabs.closeConnection()
        tabs.close()
        writer.close()
        places.close()
    }
}

/**
 * Serialize database operations with sign-out and sync. The UI sees a snapshot
 * and can keep browsing while the native engines are working.
 */
internal class FirefoxLibrary(context: Context) {
    private val root = File(context.noBackupFilesDir, "firefox")
    private val state = Vault(context, "firefox-state")
    private val mutex = Mutex()
    private var db: FirefoxStore? = null
    var snapshot by mutableStateOf(LibrarySnapshot())
        private set
    var problem by mutableStateOf(false)
        private set

    private suspend fun operate(action: () -> Unit) {
        mutex.withLock {
            try {
                withContext(Dispatchers.IO) { action() }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                problem = true
            }
        }
    }

    private fun database(account: String): FirefoxStore {
        val owner = state.load()?.let(::JSONObject)?.getString("owner")
        if (owner == null) {
            check(!root.exists() && db == null)
            state.save(JSONObject().put("owner", account).toString())
        } else check(owner == account)
        return db ?: FirefoxStore(root).also { db = it }
    }

    suspend fun load(account: String, prefs: Preferences) {
        if (prefs.firefoxEngines().isEmpty()) return
        operate { snapshot = database(account).read(prefs) }
    }

    suspend fun edit(account: String, prefs: Preferences, historyOnly: Boolean, change: (FirefoxStore) -> Unit) {
        operate {
            val store = database(account)
            change(store)
            snapshot = if (historyOnly) snapshot.copy(history = store.history()) else store.read(prefs)
        }
    }

    suspend fun synchronize(account: SyncCredentials, device: String, profile: Profile) {
        val prefs = profile.preferences
        if (prefs.firefoxEngines().isEmpty()) return
        operate {
            val store = database(account.keyId)
            val previous = JSONObject(checkNotNull(state.load()))
            if (previous.optLong("retry") > System.currentTimeMillis()) return@operate
            store.register(prefs, profile.sidebar)
            val result = store.sync(firefoxParams(account, device, prefs, previous.optString("state")))
            state.save(previous.put("state", result.persistedState)
                .put("retry", result.nextSyncAllowedAt?.toEpochMilli() ?: 0L).toString())
            snapshot = store.read(prefs)
            problem = result.status != ServiceStatus.OK || result.failures.isNotEmpty() ||
                !result.successful.containsAll(prefs.firefoxEngines())
        }
    }

    suspend fun disconnect() {
        mutex.withLock {
            snapshot = LibrarySnapshot()
            withContext(Dispatchers.IO) {
                db?.close()
                db = null
                check(root.deleteRecursively())
                state.clear()
            }
            problem = false
        }
    }
}
