package app.mellowbrowser.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.*
import app.mellowbrowser.core.Address
import org.json.JSONObject
import org.mozilla.geckoview.*

internal class Protection(
    private val runtime: GeckoRuntime,
    private val onReady: () -> Unit,
) : WebExtension.MessageDelegate {
    var available by mutableStateOf<Boolean?>(null)
        private set
    var applied by mutableStateOf<Boolean?>(null)
        private set
    var strippingApplied by mutableStateOf<Boolean?>(null)
        private set
    var spaceOverrides = false
        set(value) {
            if (value == field) return
            field = value
            notifyBackground()
        }
    var stripParameters = true
        set(value) {
            if (value == field) return
            field = value
            notifyBackground()
        }
    private var released = false
    private var extension: WebExtension? = null
    private var port: WebExtension.Port? = null
    var overrides: Map<String, Boolean> = emptyMap()
        set(value) {
            if (value == field) return
            field = value
            notifyBackground()
        }
    var enabled = true
        set(value) {
            if (value == field) return
            field = value
            notifyBackground()
        }

    fun start() {
        runtime.webExtensionController.ensureBuiltIn("resource://android/assets/extensions/guard/", ID)
            .accept({ addon ->
                if (released) return@accept
                extension = addon
                addon?.setMessageDelegate(this, "mellowGuard")
                available = addon != null
                onReady()
            }, { available = false; onReady() })
    }

    override fun onConnect(port: WebExtension.Port) {
        if (port.sender.webExtension.id != ID || port.sender.session != null) return
        this.port = port
        port.setDelegate(object : WebExtension.PortDelegate {
            override fun onPortMessage(message: Any, port: WebExtension.Port) {
                if (port === this@Protection.port && message is JSONObject) {
                    applied = message.optBoolean("enabled")
                    strippingApplied = message.optBoolean("strip")
                }
            }

            override fun onDisconnect(port: WebExtension.Port) {
                if (port === this@Protection.port) {
                    applied = null
                    strippingApplied = null
                    this@Protection.port = null
                }
            }
        })
        notifyBackground()
    }

    private fun notifyBackground() {
        port?.postMessage(JSONObject().put("enabled", enabled).put("strip", stripParameters).put("sites", JSONObject(overrides))
            .put("spaces", spaceOverrides))
    }

    fun attach(session: GeckoSession, tracking: () -> Boolean, allowRejection: (String) -> Boolean, onIcon: (String, Bitmap, String) -> Unit) {
        val addon = extension ?: return
        session.webExtensionController.setMessageDelegate(addon, object : WebExtension.MessageDelegate {
            override fun onMessage(nativeApp: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any> {
                val valid = !released && nativeApp == "mellowProtection" && sender.session === session &&
                    session.isOpen && !session.settings.usePrivateMode && sender.isTopLevel &&
                    sender.webExtension.id == ID && Address.web(sender.url) != null
                return GeckoResult.fromValue(!valid || tracking())
            }
        }, "mellowProtection")
        session.webExtensionController.setMessageDelegate(addon, object : WebExtension.MessageDelegate {
            override fun onMessage(nativeApp: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any> {
                val url = Address.web(sender.url)
                val allowed = !released && nativeApp == "mellowConsent" && sender.session === session &&
                    session.isOpen && !session.settings.usePrivateMode && sender.isTopLevel &&
                    sender.webExtension.id == ID && url != null && allowRejection(url)
                return GeckoResult.fromValue(allowed)
            }
        }, "mellowConsent")
        session.webExtensionController.setMessageDelegate(addon, object : WebExtension.MessageDelegate {
            override fun onMessage(nativeApp: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any>? {
                if (sender.session !== session || !sender.isTopLevel || sender.webExtension.id != ID) return null
                val url = Address.web(sender.url) ?: return null
                val image = (message as? JSONObject)?.optString("png") ?: return null
                decodeIcon(image)?.let { onIcon(url, it, image) }
                return null
            }
        }, "mellowIcon")
    }

    fun release() {
        released = true
        port?.disconnect()
        extension?.setMessageDelegate(null, "mellowGuard")
        port = null
    }

    companion object {
        const val ID = "guard@mellowbrowser.app"
    }
}

internal fun decodeIcon(data: String): Bitmap? {
    if (data.length !in 24..160_000 || !data.startsWith("data:image/")) return null
    if (!data.substringBefore(',').endsWith(";base64")) return null
    return runCatching {
        val source = Base64.decode(data.substringAfter(','), Base64.DEFAULT)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(source, 0, source.size, options)
        if (options.outWidth !in 1..2048 || options.outHeight !in 1..2048) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = (maxOf(options.outWidth, options.outHeight) / 64).coerceAtLeast(1)
        BitmapFactory.decodeByteArray(source, 0, source.size, options)
    }.getOrNull()
}
