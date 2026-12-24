package app.mellowbrowser.android

import androidx.core.net.toUri
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.*

internal class AccountPage(
    private val runtime: GeckoRuntime,
    private val url: String,
    private val onCode: (String, String) -> Unit,
    private val onFailure: () -> Unit,
) : WebExtension.MessageDelegate {
    private val context = "mellow-login"
    private val expectedState = requireNotNull(url.toUri().getQueryParameter("state"))
    val session = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(true).contextId(context).build())
    private var active = true
    private var submitted = false
    var webChannelReady = false
        private set

    fun start() {
        require(isAccountOrigin(url) && expectedState.isNotBlank())
        session.open(runtime)
        runtime.webExtensionController.ensureBuiltIn(
            "resource://android/assets/extensions/account/", EXTENSION,
        ).accept({ extension ->
            if (!active) return@accept
            if (extension == null) return@accept onFailure()
            session.navigationDelegate = object : GeckoSession.NavigationDelegate {
                override fun onLoadRequest(
                    session: GeckoSession,
                    request: GeckoSession.NavigationDelegate.LoadRequest,
                ) = if (isAccountOrigin(request.uri)) GeckoResult.allow() else GeckoResult.deny()

                override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
                    if (active && !submitted) onFailure()
                    return null
                }
            }
            session.webExtensionController.setMessageDelegate(extension, this, "mellowLogin")
            session.loadUri(url)
        }, { if (active) onFailure() })
    }

    override fun onMessage(nativeApp: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any>? {
        if (!active || submitted || nativeApp != "mellowLogin" || sender.session !== session ||
            sender.webExtension.id != EXTENSION || !sender.isTopLevel || !isAccountOrigin(sender.url) ||
            message !is JSONObject) return null
        return when (message.optString("command")) {
            "fxaccounts:fxa_status" -> {
                webChannelReady = true
                GeckoResult.fromValue(JSONObject()
                    .put("signedInUser", JSONObject.NULL)
                    .put("capabilities", JSONObject().put("engines", JSONArray()).put("can_link_account_uid", true)))
            }
            "fxaccounts:can_link_account" -> GeckoResult.fromValue(JSONObject().put("ok", true))
            "fxaccounts:oauth_login" -> {
                val state = message.optString("state")
                val code = message.optString("code")
                if (state == expectedState && code.length in 1..4096) {
                    submitted = true
                    onCode(code, state)
                }
                null
            }
            else -> null
        }
    }

    fun close() {
        active = false
        if (session.isOpen) session.close()
        runtime.storageController.clearDataForSessionContext(context)
    }

    companion object {
        const val EXTENSION = "account@mellowbrowser.app"
        fun isAccountOrigin(value: String) = runCatching {
            val uri = URI(value)
            uri.scheme == "https" && uri.host == "accounts.firefox.com" && uri.userInfo == null &&
                (uri.port == -1 || uri.port == 443)
        }.getOrDefault(false)
    }
}
