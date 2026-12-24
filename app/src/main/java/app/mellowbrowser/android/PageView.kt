package app.mellowbrowser.android

import android.content.Context
import android.util.SparseArray
import android.view.View
import android.view.ViewStructure
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

/**
 * Leave web form handling to Gecko's Android Autofill delegate. Reject stale
 * responses if a tab or document changed after the provider saw its fields.
 */
internal class PageView(context: Context) : GeckoView(context) {
    private var owner: LiveTab? = null
    private var issuedFor: Any? = null
    private val current get() = owner?.document ?: session

    init { setViewBackend(BACKEND_TEXTURE_VIEW) }

    override fun onCreateInputConnection(outAttrs: android.view.inputmethod.EditorInfo): android.view.inputmethod.InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs)
        if (session?.settings?.usePrivateMode == true) {
            outAttrs.imeOptions = outAttrs.imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        return connection
    }

    fun bind(page: GeckoSession, tab: LiveTab?, enabled: Boolean) {
        isSaveEnabled = !page.settings.usePrivateMode
        val allow = enabled && !page.settings.usePrivateMode
        if (session !== page) unbind()
        if (autofillEnabled != allow) {
            if (!allow) cancelFill()
            autofillEnabled = allow
        }
        importantForAutofill = if (allow) View.IMPORTANT_FOR_AUTOFILL_YES else View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        owner = tab
        if (session !== page) setSession(page)
    }

    override fun onProvideAutofillVirtualStructure(structure: ViewStructure, flags: Int) {
        if (!autofillEnabled || session == null) return
        issuedFor = current
        super.onProvideAutofillVirtualStructure(structure, flags)
    }

    override fun autofill(values: SparseArray<AutofillValue>) {
        if (issuedFor != null && issuedFor === current && autofillEnabled && isAttachedToWindow) {
            super.autofill(values)
        }
    }

    private fun cancelFill() {
        if (issuedFor != null) runCatching { context.getSystemService(AutofillManager::class.java)?.cancel() }
        issuedFor = null
    }

    fun unbind() {
        cancelFill()
        owner = null
        releaseSession()
    }
}
