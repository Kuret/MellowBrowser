package app.mellowbrowser.android

import android.app.Activity
import android.content.Intent
import app.mellowbrowser.core.Address
import org.mozilla.geckoview.GeckoResult
import java.util.concurrent.CancellationException

/**
 * Gecko handles WebAuthn, origins and verification. Only the fallback requiring Android's
 * activity result crosses this bridge. Never persist or interpret the provider's extras.
 */
internal class PasskeyRequest(private val document: () -> Any?) {
    private class Pending(val source: Any, val result: GeckoResult<Intent>)
    private var waiting: Pending? = null

    fun start(launch: () -> Unit): GeckoResult<Intent> {
        val source = document()
        if (source == null || waiting != null) return GeckoResult.fromException(CancellationException())
        val pending = Pending(source, GeckoResult())
        waiting = pending
        try {
            launch()
        } catch (_: RuntimeException) {
            finish(Activity.RESULT_CANCELED, null)
        }
        return pending.result
    }

    fun finish(code: Int, data: Intent?) {
        val pending = waiting ?: return
        waiting = null
        if (pending.source === document() && code == Activity.RESULT_OK && data != null) {
            pending.result.complete(data)
        } else pending.result.completeExceptionally(CancellationException())
    }
}

internal fun relatedWebOrigin(page: String, origin: String?, relyingParty: String?): Pair<String, String>? {
    val site = Address.origin(origin ?: return null)?.takeIf { it.startsWith("https://") } ?: return null
    if (Address.origin(page) != site) return null
    val party = Address.siteKey(relyingParty ?: return null) ?: return null
    return site to party
}
