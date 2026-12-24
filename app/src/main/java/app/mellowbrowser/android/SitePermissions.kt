package app.mellowbrowser.android

import android.Manifest.permission.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.*
import app.mellowbrowser.core.Address
import org.mozilla.geckoview.*
import org.mozilla.geckoview.GeckoSession.PermissionDelegate as Delegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission as Grant

internal enum class Access(val label: String) {
    CAMERA("camera"), MICROPHONE("microphone"), LOCATION("location"), NOTIFICATIONS("notifications");

    val permissions: List<String> get() = when (this) {
        CAMERA -> listOf(android.Manifest.permission.CAMERA)
        MICROPHONE -> listOf(RECORD_AUDIO)
        LOCATION -> listOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION)
        NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) listOf(POST_NOTIFICATIONS) else emptyList()
    }

    fun available(context: Context) = permissions.isEmpty() || permissions.any {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }
}

private fun Grant.access() = when (permission) {
    Delegate.PERMISSION_GEOLOCATION -> Access.LOCATION
    Delegate.PERMISSION_DESKTOP_NOTIFICATION -> Access.NOTIFICATIONS
    else -> null
}

internal class SiteRequest(
    val tab: LiveTab,
    val origin: String,
    val needs: Set<Access>,
    val androidOnly: Boolean,
    val content: Grant? = null,
    val finish: (Boolean?) -> Unit,
) {
    val document = tab.document
}

/** Only the visible document can make a request. A replaced prompt can never grant access. */
internal class SitePermissions(
    private val context: Context,
    private val runtime: GeckoRuntime,
    private val active: () -> LiveTab?,
) : Delegate {
    private val main = Handler(Looper.getMainLooper())
    private val storage = runtime.storageController
    var request by mutableStateOf<SiteRequest?>(null)
        private set
    var waitingForAndroid by mutableStateOf<SiteRequest?>(null)
        private set

    private var discardedPrompt = false

    private fun current(session: GeckoSession): LiveTab? =
        active()?.takeIf { it.session === session && session.isOpen && it.onScreen && !it.failed }

    private fun submit(entry: SiteRequest) {
        if (request != null || waitingForAndroid != null || discardedPrompt || !valid(entry)) entry.finish(null)
        else request = entry
    }

    fun answer(entry: SiteRequest, allow: Boolean, launch: (Array<String>) -> Unit = {}) {
        if (request !== entry) return
        request = null
        if (!valid(entry)) return entry.finish(null)
        if (!allow) return entry.finish(false)
        val missing = entry.needs.filterNot { it.available(context) }.flatMap { it.permissions }.distinct()
        if (missing.isEmpty()) return complete(entry)
        waitingForAndroid = entry
        try {
            launch(missing.toTypedArray())
        } catch (_: RuntimeException) {
            waitingForAndroid = null
            entry.finish(null)
        }
    }

    fun androidResult(grants: Map<String, Boolean>) {
        discardedPrompt = false
        val entry = waitingForAndroid ?: return
        waitingForAndroid = null
        if (grants.values.none { it }) entry.finish(null) else complete(entry)
    }

    private fun valid(entry: SiteRequest) = current(entry.tab.session) === entry.tab &&
        entry.tab.document === entry.document && Address.origin(entry.tab.page.url) == entry.origin

    private fun complete(entry: SiteRequest) {
        val ok = valid(entry) && entry.needs.all { it.available(context) }
        if (ok && !entry.androidOnly) entry.tab.grants = entry.tab.grants + entry.needs
        entry.finish(ok)
    }

    fun cancel(tab: LiveTab) {
        request?.takeIf { it.tab === tab }?.let {
            request = null
            it.finish(null)
        }
        waitingForAndroid?.takeIf { it.tab === tab }?.let {
            // Wait for this activity result before admitting a prompt from a new document.
            discardedPrompt = true
            waitingForAndroid = null
            it.finish(null)
        }
    }

    fun leave(tab: LiveTab) {
        cancel(tab)
        tab.temporaryPermissions.forEach { storage.setPermission(it, Grant.VALUE_PROMPT) }
        tab.temporaryPermissions = emptyList()
        tab.grants = emptySet()
        tab.permissions = emptyList()
    }

    fun refresh(tab: LiveTab) {
        if (!tab.session.isOpen) return
        val origin = Address.origin(tab.page.url) ?: return
        val settings = tab.session.settings
        storage.getPermissions(origin, settings.contextId, settings.usePrivateMode).accept({ stored ->
            if (Address.origin(tab.page.url) == origin) tab.permissions = stored.orEmpty().filter {
                it.access() != null && it.value != Grant.VALUE_PROMPT && Address.origin(it.uri) == origin
            }
        }, {})
    }

    fun blocked(tab: LiveTab) = tab.permissions.filter { it.value == Grant.VALUE_DENY }.mapNotNull { it.access() }

    fun revoke(tab: LiveTab, access: Access? = null) {
        cancel(tab)
        val affected = tab.grants.any { access == null || it == access }
        (tab.permissions + tab.temporaryPermissions).filter { access == null || it.access() == access }.forEach {
            storage.setPermission(it, Grant.VALUE_PROMPT)
        }
        tab.permissions = tab.permissions.filterNot { access == null || it.access() == access }
        if (affected && tab.session.isOpen) {
            tab.grants = emptySet()
            tab.session.reload()
        }
    }

    override fun onAndroidPermissionsRequest(
        session: GeckoSession, permissions: Array<out String>?, callback: Delegate.Callback,
    ) {
        val tab = current(session) ?: return callback.reject()
        val origin = Address.origin(tab.page.url) ?: return callback.reject()
        val needs = permissions.orEmpty().map { key ->
            Access.entries.firstOrNull { key in it.permissions } ?: return callback.reject()
        }.toSet()
        if (needs.isEmpty()) return callback.reject()
        if (needs.all { it.available(context) }) return callback.grant()
        // Gecko asks Android to enumerate devices before it supplies the actual requesting media origin.
        submit(SiteRequest(tab, origin, needs, androidOnly = true) { allowed ->
            if (allowed == true) callback.grant() else callback.reject()
        })
    }

    override fun onContentPermissionRequest(session: GeckoSession, perm: Grant): GeckoResult<Int> {
        val tab = current(session) ?: return GeckoResult.fromValue(Grant.VALUE_PROMPT)
        val origin = Address.origin(perm.uri) ?: return GeckoResult.fromValue(Grant.VALUE_PROMPT)
        val access = perm.access() ?: return GeckoResult.fromValue(Grant.VALUE_PROMPT)
        if (access == Access.NOTIFICATIONS && (perm.privateMode || !tab.durable)) {
            return GeckoResult.fromValue(Grant.VALUE_PROMPT)
        }
        val result = GeckoResult<Int>()
        submit(SiteRequest(tab, origin, setOf(access), androidOnly = false, perm) { allowed ->
            result.complete(when (allowed) {
                true -> Grant.VALUE_ALLOW
                false -> Grant.VALUE_DENY
                null -> Grant.VALUE_PROMPT
            })
            // Gecko persists content grants. Reset them after the pending request has been handled.
            if (allowed == true) {
                tab.temporaryPermissions = tab.temporaryPermissions + perm
                val settings = session.settings
                fun expire() = storage.getPermissions(origin, settings.contextId, settings.usePrivateMode).accept({ list ->
                    list.orEmpty().filter {
                        it.permission == perm.permission && it.value == Grant.VALUE_ALLOW && Address.origin(it.uri) == origin
                    }.forEach { storage.setPermission(it, Grant.VALUE_PROMPT) }
                }, {})
                if (access == Access.LOCATION) main.postDelayed({ expire() }, 300)
                main.postDelayed({ if (access == Access.LOCATION || perm !in tab.temporaryPermissions) expire() }, 1500)
            }
        })
        return result
    }

    override fun onMediaPermissionRequest(
        session: GeckoSession, uri: String, video: Array<out Delegate.MediaSource>?,
        audio: Array<out Delegate.MediaSource>?, callback: Delegate.MediaCallback,
    ) {
        val tab = current(session) ?: return callback.reject()
        val origin = Address.origin(uri) ?: return callback.reject()
        val camera = video?.firstOrNull { it.source == Delegate.MediaSource.SOURCE_CAMERA }
        val mic = audio?.firstOrNull { it.source == Delegate.MediaSource.SOURCE_MICROPHONE }
        if ((video != null && camera == null) || (audio != null && mic == null) ||
            (camera == null && mic == null)) return callback.reject()
        val needs = setOfNotNull(camera?.let { Access.CAMERA }, mic?.let { Access.MICROPHONE })
        submit(SiteRequest(tab, origin, needs, androidOnly = false) { allowed ->
            if (allowed == true) callback.grant(camera, mic) else callback.reject()
        })
    }
}

@androidx.annotation.OptIn(ExperimentalGeckoViewApi::class)
@Composable
internal fun SitePermissionDialog(permissions: SitePermissions) {
    val request = permissions.request ?: return
    val launcher = (LocalActivity.current as? MainActivity)?.siteAccess ?: return
    val deny = { permissions.answer(request, false) }
    val devices = request.needs.joinToString(" and ") { it.label }
    Sheet(if (request.androidOnly) "Android permission" else "Site permission", deny) {
        LaunchedEffect(request) { request.content?.notifyShown() }
        Note(request.origin, Bright)
        Note(when {
            request.androidOnly -> "Mellow Browser needs Android permission to use your $devices. The site still needs your permission."
            Access.NOTIFICATIONS in request.needs -> "Let this site show notifications on this page?"
            else -> "Let this page use your $devices?"
        })
        Primary(if (request.androidOnly) "Continue" else "Allow once") {
            permissions.answer(request, true) { launcher.launch(it) }
        }
        Option("Don’t allow", click = deny)
    }
}
