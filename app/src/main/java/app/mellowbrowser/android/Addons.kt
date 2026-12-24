package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.Addon
import app.mellowbrowser.core.AddonCatalog
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.mozilla.geckoview.*

internal class ExtensionPrompt(
    val name: String, val permissions: List<String>, val update: Boolean = false, accept: (Boolean) -> Unit,
) {
    private var pending = true
    val answer: (Boolean) -> Unit = {
        if (pending) {
            pending = false
            accept(it)
        }
    }
}
internal class ExtensionPage(val id: String, val title: String, val session: GeckoSession, val action: Boolean)

/** Install on demand from Mozilla's catalog. Gecko verifies the downloaded XPI. */
internal class Addons(private val runtime: GeckoRuntime, private val scope: CoroutineScope) :
    WebExtensionController.PromptDelegate, WebExtension.ActionDelegate, WebExtension.TabDelegate,
    WebExtensionController.AddonManagerDelegate {
    private val controller = runtime.webExtensionController
    var installed by mutableStateOf<List<WebExtension>>(emptyList())
        private set
    var busy by mutableStateOf(true)
        private set
    var error by mutableStateOf(false)
        private set
    var updateIssue by mutableStateOf<String?>(null)
        private set
    var prompt by mutableStateOf<ExtensionPrompt?>(null)
        private set
    var popup by mutableStateOf<ExtensionPage?>(null)
        private set
    val postponed = mutableStateMapOf<String, String>()
    private var expected: Addon? = null
    private var closed = false
    private var privateMode = false
    private var disabled = false
    private val blocked get() = disabled || privateMode

    fun usePrivate(private: Boolean) {
        privateMode = private
        if (private) {
            closePopup()
            prompt?.answer?.invoke(false)
        }
    }
    val buttons = mutableStateMapOf<String, WebExtension.Action>()
    val anchors = mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>()

    init {
        controller.promptDelegate = this
        controller.setAddonManagerDelegate(this)
        refresh()
    }

    override fun onReady(extension: WebExtension) {
        if (closed || busy || extension.isBuiltIn) return
        val older = installed.find { it.id == extension.id } ?: return
        if (older.metaData.version == extension.metaData.version) return
        busy = true
        refresh()
    }

    private fun refresh() {
        if (closed) return
        controller.list().accept({ entries ->
            if (closed) return@accept
            installed = entries.orEmpty().filterNot { it.isBuiltIn }
            buttons.keys.retainAll(installed.filter { it.metaData.enabled }.map { it.id }.toSet())
            postponed.keys.retainAll(installed.filter { postponed[it.id] == it.metaData.version }.map { it.id }.toSet())
            installed.forEach { extension ->
                extension.setActionDelegate(this)
                extension.tabDelegate = this
            }
            busy = false
        }, { failed() })
    }

    /** APP and USER are distinct Gecko flags. Recovery never enables a user-disabled extension. */
    suspend fun recovery(disable: Boolean, keepOff: Set<String> = emptySet()): Boolean {
        disabled = true
        closePopup()
        prompt?.answer?.invoke(false)
        snapshotFlow { busy }.first { !it }
        busy = true
        error = false
        return try {
            val source = WebExtensionController.EnableSource.APP
            val extensions = checkNotNull(controller.list().value()).filterNot { it.isBuiltIn }
            for (item in extensions) {
                val held = item.metaData.disabledFlags and WebExtension.DisabledFlags.APP != 0
                if (disable && item.metaData.enabled) controller.disable(item, source).value()
                if (!disable && held) {
                    if (item.id in keepOff) controller.disable(item, WebExtensionController.EnableSource.USER).value()
                    controller.enable(item, source).value()
                }
            }
            val after = checkNotNull(controller.list().value()).filterNot { it.isBuiltIn }
            if (disable) check(after.none { it.metaData.enabled })
            else check(after.none { it.id in keepOff && it.metaData.enabled })
            disabled = disable
            refresh()
            true
        } catch (e: Exception) {
            failed()
            if (e is CancellationException) throw e
            false
        }
    }

    fun install(input: String) = install {
        AddonCatalog(Https, ENGINE_VERSION).lookup(input)
    }

    fun install(listing: Addon) = install { listing }

    private fun install(resolve: () -> Addon) {
        if (busy || blocked || closed) return
        busy = true
        error = false
        scope.launch {
            try {
                val listing = withContext(Dispatchers.IO) { resolve() }
                require(!blocked && !closed && installed.none { it.id == listing.id })
                expected = listing
                controller.install(listing.file, WebExtensionController.INSTALLATION_METHOD_MANAGER).accept({
                    expected = null
                    refresh()
                }, { if (expected === listing) failed() })
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failed()
            }
        }
    }

    fun setEnabled(item: WebExtension, enabled: Boolean) {
        if (busy || blocked || closed || item.isBuiltIn) return
        busy = true
        error = false
        val source = WebExtensionController.EnableSource.USER
        val action = if (enabled) controller.enable(item, source) else controller.disable(item, source)
        action.accept({ refresh() }, { failed() })
    }

    fun remove(item: WebExtension) {
        if (busy || blocked || closed || item.isBuiltIn) return
        busy = true
        error = false
        controller.uninstall(item).accept({ refresh() }, { failed() })
    }

    fun update(item: WebExtension) {
        if (item.id in postponed || busy || blocked || closed || item.isBuiltIn) return
        busy = true
        error = false
        updateIssue = null
        controller.update(item).accept({ refresh() }, {
            updateResult(item, it)
            refresh()
        })
    }

    /** Gecko stages an update when an extension listens for runtime.onUpdateAvailable. */
    private fun updateResult(item: WebExtension, cause: Throwable?) {
        val code = (cause as? WebExtension.InstallException)?.code
        when (code) {
            WebExtension.InstallException.ErrorCodes.ERROR_POSTPONED -> postponed[item.id] = item.metaData.version
            WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED -> Unit
            else -> {
                updateIssue = code?.let { "GeckoView $it" } ?: cause?.javaClass?.simpleName
                error = true
            }
        }
    }

    suspend fun checkUpdates(keepGoing: () -> Boolean): Int {
        if (busy || blocked || closed) return 0
        busy = true
        error = false
        var changed = 0
        updateIssue = null
        try {
            for (item in installed) {
                if (blocked || closed || !keepGoing()) break
                if (item.isBuiltIn || !item.metaData.enabled || item.id in postponed) continue
                try {
                    if (controller.update(item).value() != null) changed++
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    updateResult(item, e)
                    if (item.id in postponed) changed++
                }
            }
        } finally { refresh() }
        return changed
    }

    private fun failed() {
        busy = false
        error = true
        expected = null
    }

    override fun onInstallPromptRequest(
        extension: WebExtension, permissions: Array<String>, origins: Array<String>, dataCollectionPermissions: Array<String>,
    ): GeckoResult<WebExtension.PermissionPromptResponse>? {
        val listing = expected ?: return null
        if (blocked || closed || extension.id != listing.id || extension.metaData.version != listing.version ||
            prompt != null) return null
        val result = GeckoResult<WebExtension.PermissionPromptResponse>()
        prompt = ExtensionPrompt(extension.metaData.name ?: extension.id,
            (permissions + origins + dataCollectionPermissions).distinct()) { accept ->
            prompt = null
            if (!accept) {
                expected = null
                busy = false
            }
            result.complete(WebExtension.PermissionPromptResponse(accept, false, false))
        }
        return result
    }

    override fun onUpdatePrompt(
        extension: WebExtension, newPermissions: Array<String>, newOrigins: Array<String>, newDataCollectionPermissions: Array<String>,
    ): GeckoResult<AllowOrDeny>? {
        if (blocked || closed || prompt != null || installed.none { it.id == extension.id }) return null
        val result = GeckoResult<AllowOrDeny>()
        prompt = ExtensionPrompt(extension.metaData.name ?: extension.id,
            (newPermissions + newOrigins + newDataCollectionPermissions).distinct(), update = true) { accept ->
            prompt = null
            result.complete(if (accept) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
        }
        return result
    }

    override fun onBrowserAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
        if (session == null && !extension.isBuiltIn) buttons[extension.id] = action
    }

    private fun makePage(extension: WebExtension, open: Boolean, action: Boolean = false): GeckoSession {
        closePopup()
        val session = GeckoSession()
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCloseRequest(session: GeckoSession) {
                if (session === popup?.session) closePopup()
            }
        }
        if (open) session.open(runtime)
        popup = ExtensionPage(extension.id, extension.metaData.name ?: extension.id, session, action)
        return session
    }

    override fun onTogglePopup(extension: WebExtension, action: WebExtension.Action): GeckoResult<GeckoSession>? =
        if (blocked || closed) null else GeckoResult.fromValue(makePage(extension, true, action = true))

    override fun onOpenPopup(extension: WebExtension, action: WebExtension.Action) = onTogglePopup(extension, action)

    override fun onNewTab(source: WebExtension, createDetails: WebExtension.CreateTabDetails): GeckoResult<GeckoSession>? {
        if (blocked || closed || createDetails.url?.startsWith("moz-extension://") != true) return null
        return GeckoResult.fromValue(makePage(source, false))
    }

    override fun onOpenOptionsPage(source: WebExtension) {
        if (blocked || closed) return
        val uri = source.metaData.optionsPageUrl ?: return
        if (uri.startsWith("moz-extension://")) makePage(source, true).loadUri(uri)
    }

    fun closePopup() {
        popup?.session?.takeIf { it.isOpen }?.close()
        popup = null
    }

    fun close() {
        closed = true
        closePopup()
        prompt?.answer?.invoke(false)
        installed.forEach { it.setActionDelegate(null); it.tabDelegate = null }
        controller.promptDelegate = null
        controller.setAddonManagerDelegate(null)
    }
}
