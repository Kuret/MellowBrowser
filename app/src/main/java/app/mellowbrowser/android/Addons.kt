package app.mellowbrowser.android

import androidx.compose.runtime.*
import java.net.URI
import kotlinx.coroutines.*
import org.json.JSONObject
import org.mozilla.geckoview.*

internal class ExtensionPrompt(val name: String, val permissions: List<String>, val answer: (Boolean) -> Unit)
internal class ExtensionPage(val id: String, val title: String, val session: GeckoSession, val action: Boolean)

/** Install on demand from Mozilla's catalog. Gecko verifies the downloaded XPI. */
internal class Addons(private val runtime: GeckoRuntime, private val scope: CoroutineScope) :
    WebExtensionController.PromptDelegate, WebExtension.ActionDelegate, WebExtension.TabDelegate {
    private val controller = runtime.webExtensionController
    var installed by mutableStateOf<List<WebExtension>>(emptyList())
        private set
    var busy by mutableStateOf(true)
        private set
    var error by mutableStateOf(false)
        private set
    var prompt by mutableStateOf<ExtensionPrompt?>(null)
        private set
    var popup by mutableStateOf<ExtensionPage?>(null)
        private set
    private var expected: String? = null
    val buttons = mutableStateMapOf<String, WebExtension.Action>()
    val anchors = mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>()

    init {
        controller.promptDelegate = this
        refresh()
    }

    private fun refresh() {
        controller.list().accept({ entries ->
            installed = entries.orEmpty().filterNot { it.isBuiltIn }
            buttons.keys.retainAll(installed.filter { it.metaData.enabled }.map { it.id }.toSet())
            installed.forEach { extension ->
                extension.setActionDelegate(this)
                extension.tabDelegate = this
            }
            busy = false
        }, { failed() })
    }

    /** APP and USER are distinct Gecko flags. Recovery never enables a user-disabled extension. */
    suspend fun recovery(disable: Boolean, keepOff: Set<String> = emptySet()): Boolean {
        closePopup()
        prompt?.answer?.invoke(false)
        while (busy) delay(50)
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
            refresh()
            true
        } catch (e: Exception) {
            failed()
            if (e is CancellationException) throw e
            false
        }
    }

    fun install(input: String) {
        if (busy) return
        busy = true
        error = false
        scope.launch {
            try {
                val (guid, download) = withContext(Dispatchers.IO) { resolve(input) }
                require(installed.none { it.id == guid })
                expected = guid
                controller.install(download, WebExtensionController.INSTALLATION_METHOD_MANAGER).accept({
                    expected = null
                    refresh()
                }, { if (expected != null) failed() })
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failed()
            }
        }
    }

    fun setEnabled(item: WebExtension, enabled: Boolean) {
        if (busy || item.isBuiltIn) return
        busy = true
        error = false
        val source = WebExtensionController.EnableSource.USER
        val action = if (enabled) controller.enable(item, source) else controller.disable(item, source)
        action.accept({ refresh() }, { failed() })
    }

    fun remove(item: WebExtension) {
        if (busy || item.isBuiltIn) return
        busy = true
        error = false
        controller.uninstall(item).accept({ refresh() }, { failed() })
    }

    fun update(item: WebExtension) {
        if (busy || item.isBuiltIn) return
        busy = true
        error = false
        controller.update(item).accept({ refresh() }, { failed() })
    }

    private fun failed() {
        busy = false
        error = true
        expected = null
    }

    override fun onInstallPromptRequest(
        extension: WebExtension, permissions: Array<String>, origins: Array<String>, dataCollectionPermissions: Array<String>,
    ): GeckoResult<WebExtension.PermissionPromptResponse>? {
        if (extension.id != expected || prompt != null) return null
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
        if (prompt != null || installed.none { it.id == extension.id }) return null
        val result = GeckoResult<AllowOrDeny>()
        prompt = ExtensionPrompt(extension.metaData.name ?: extension.id,
            (newPermissions + newOrigins + newDataCollectionPermissions).distinct()) { accept ->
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

    override fun onTogglePopup(extension: WebExtension, action: WebExtension.Action): GeckoResult<GeckoSession> =
        GeckoResult.fromValue(makePage(extension, true, action = true))

    override fun onOpenPopup(extension: WebExtension, action: WebExtension.Action) = onTogglePopup(extension, action)

    override fun onNewTab(source: WebExtension, createDetails: WebExtension.CreateTabDetails): GeckoResult<GeckoSession>? {
        if (createDetails.url?.startsWith("moz-extension://") != true) return null
        return GeckoResult.fromValue(makePage(source, false))
    }

    override fun onOpenOptionsPage(source: WebExtension) {
        val uri = source.metaData.optionsPageUrl ?: return
        if (uri.startsWith("moz-extension://")) makePage(source, true).loadUri(uri)
    }

    fun closePopup() {
        popup?.session?.takeIf { it.isOpen }?.close()
        popup = null
    }

    fun close() {
        closePopup()
        prompt?.answer?.invoke(false)
        installed.forEach { it.setActionDelegate(null); it.tabDelegate = null }
        controller.promptDelegate = null
    }

    companion object {
        private fun resolve(input: String): Pair<String, String> {
            val value = input.trim().trimEnd('/')
            val slug = if (value.startsWith("https://addons.mozilla.org/") && "/addon/" in value) {
                URI(value).path.substringAfter("/addon/").substringBefore('/')
            } else value
            require(Regex("[a-zA-Z0-9._-]{1,120}").matches(slug) && slug != "." && slug != "..")
            val url = URI("https://addons.mozilla.org/api/v5/addons/addon/$slug/")
            val response = Https.request(url, mapOf("Accept" to "application/json"), null)
            require(response.status == 200)
            val item = JSONObject(response.body)
            val version = item.getJSONObject("current_version")
            require(item.getString("type") == "extension" && version.getJSONObject("compatibility").has("android"))
            val download = URI(version.getJSONObject("file").getString("url"))
            require(download.scheme == "https" && download.host == "addons.mozilla.org" && download.userInfo == null &&
                download.path.startsWith("/firefox/downloads/file/") && download.path.endsWith(".xpi"))
            val id = item.getString("guid")
            if (slug == "ublock-origin") require(id == "uBlock0@raymondhill.net")
            return id to download.toASCIIString()
        }
    }
}
