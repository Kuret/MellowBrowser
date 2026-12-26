package app.mellowbrowser.android

import android.app.Activity
import android.content.Intent
import android.os.Binder
import android.os.Bundle

/**
 * Android can replay a task's first intent after an update, even without the
 * history flag. Finish the incoming intent here so the browser task starts
 * without a URL, shared text, clip data or URI permission grants.
 */
class LinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
            val request = BrowserRequest.parse(intent)
            if (request !is BrowserRequest.Open && request !is BrowserRequest.Find) return
            startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtras(Bundle().apply { putBinder(LINK, Delivery(request)) }))
        } finally {
            finish()
        }
    }

    // Both activities run in the same process. Android stores only a reference
    // to the binder. It cannot reproduce the request after delivery or process death.
    private class Delivery(private var request: BrowserRequest?) : Binder() {
        fun take() = request.also { request = null }
    }

    companion object {
        private const val LINK = "app.mellowbrowser.android.LINK"

        internal fun take(intent: Intent): BrowserRequest? = try {
            (intent.extras?.getBinder(LINK) as? Delivery)?.take()
        } catch (_: RuntimeException) {
            // The launcher is public. Ignore malformed extras from other apps.
            null
        }
    }
}
