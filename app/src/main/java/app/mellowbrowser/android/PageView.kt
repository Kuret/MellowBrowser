package app.mellowbrowser.android

import android.annotation.SuppressLint
import android.content.Context
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import android.view.ViewStructure
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PanZoomController

/**
 * Leave web form handling to Gecko's Android Autofill delegate. Reject stale
 * responses if a tab or document changed after the provider saw its fields.
 */
internal class PageView(context: Context) : GeckoView(context) {
    private var owner: LiveTab? = null
    private var pull: PagePull? = null
    private var pendingCancel: MotionEvent? = null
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

    fun bind(page: GeckoSession, tab: LiveTab?, enabled: Boolean, refresh: PagePull? = null) {
        isSaveEnabled = !page.settings.usePrivateMode
        val allow = enabled && !page.settings.usePrivateMode
        if (session !== page) unbind()
        if (autofillEnabled != allow) {
            if (!allow) cancelFill()
            autofillEnabled = allow
        }
        importantForAutofill = if (allow) View.IMPORTANT_FOR_AUTOFILL_YES else View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        owner = tab
        if (pull !== refresh) pull?.cancel()
        pull = refresh
        if (session !== page) setSession(page)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (!hasWindowFocus) cancelTouch()
        super.onWindowFocusChanged(hasWindowFocus)
    }

    // Compose can replace Android's CANCEL with a new event whose downTime is "now".
    // Gecko's PanZoomController ignores it unless downTime matches the original press,
    // leaving a long press running on the link underneath the sidebar.
    private fun cancelTouch(event: MotionEvent? = null): Boolean {
        pull?.cancel()
        val cancel = pendingCancel ?: return false
        pendingCancel = null
        return try {
            super.onTouchEvent(if (event?.downTime == cancel.downTime) event else cancel)
        } finally { cancel.recycle() }
    }

    // This observes drags only. Gecko still handles clicks and accessibility for web content.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelTouch()
                pendingCancel = MotionEvent.obtainNoHistory(event).apply { action = MotionEvent.ACTION_CANCEL }
            }
            MotionEvent.ACTION_CANCEL -> return cancelTouch(event)
            MotionEvent.ACTION_UP -> {
                pendingCancel?.recycle()
                pendingCancel = null
            }
        }
        val gesture = pull ?: return super.onTouchEvent(event)
        val tab = owner
        if (tab == null || tab.document !== gesture.document || !tab.onScreen || !tab.session.isOpen ||
            tab.progress < 100 || tab.failed || tab.fullscreen || tab.inPicture ||
            event.pointerCount != 1 || event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) {
            gesture.cancel()
            return super.onTouchEvent(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val decide = gesture.begin(event.x, event.y)
                // This dispatches DOWN to Gecko. Do not send it again through onTouchEvent.
                super.onTouchEventForDetailResult(event).accept({ result ->
                    decide(result?.allowsPull() == true)
                }, { decide(false) })
                return true
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                gesture.move(event.x, event.y, event.eventTime - event.downTime)
            }
            else -> gesture.cancel()
        }
        val handled = super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && gesture.release()) tab.session.reload()
        return handled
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
        cancelTouch()
        pull = null
        cancelFill()
        owner = null
        releaseSession()
    }
}

// Respect the hit-tested scroll container, the page's touch handlers and CSS overscroll policy.
private fun PanZoomController.InputResultDetail.allowsPull() =
    handledResult() != PanZoomController.INPUT_RESULT_HANDLED_CONTENT &&
        scrollableDirections() and PanZoomController.SCROLLABLE_FLAG_TOP == 0 &&
        overscrollDirections() and PanZoomController.OVERSCROLL_FLAG_VERTICAL != 0
