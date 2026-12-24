package app.mellowbrowser.android

import android.app.SearchManager
import android.content.Intent
import app.mellowbrowser.core.Address

/** Retain only the validated text needed to complete a request after startup or unlock. */
internal sealed interface BrowserRequest {
    data class Open(val url: String) : BrowserRequest
    data class Find(val text: String) : BrowserRequest
    data class Player(val owner: String) : BrowserRequest
    data class Transfers(val key: String) : BrowserRequest
    data class Alert(val key: String) : BrowserRequest
    data object Recovery : BrowserRequest

    companion object {
        private fun text(value: CharSequence?): String? = value?.takeIf { it.length in 1..16_384 }
            ?.toString()?.trim()?.takeIf(String::isNotBlank)

        fun parse(intent: Intent): BrowserRequest? = try {
            fun Intent.key(name: String) = getStringExtra(name)?.takeIf { it.length in 1..96 }
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.dataString?.let(Address::web)?.let(::Open)
                Intent.ACTION_SEND, Intent.ACTION_WEB_SEARCH -> {
                    val shared = if (intent.action == Intent.ACTION_SEND) {
                        if (intent.type?.substringBefore(';')?.equals("text/plain", ignoreCase = true) == false) null
                        else text(intent.getCharSequenceExtra(Intent.EXTRA_TEXT))
                    } else text(intent.getStringExtra(SearchManager.QUERY))
                    shared?.let { Address.web(it)?.let(::Open) ?: Find(it) }
                }
                WebAlerts.OPEN -> intent.key("key")?.let(::Alert)
                OPEN_DOWNLOADS -> intent.key("key")?.let(::Transfers)
                OPEN_PLAYER -> intent.key("owner")?.let(::Player)
                RECOVER -> Recovery
                else -> null
            }
        } catch (_: RuntimeException) {
            // A malformed parcel from another app must not prevent startup.
            null
        }
    }
}
