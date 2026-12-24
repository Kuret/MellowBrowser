package app.mellowbrowser.android

import androidx.compose.runtime.*
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.*

internal class WebPrompts : PromptDelegate, PromptInstanceDelegate {
    var current by mutableStateOf<BasePrompt?>(null)
        private set
    private var result: GeckoResult<PromptResponse>? = null
    var owner: GeckoSession? = null

    private fun offer(session: GeckoSession, prompt: BasePrompt): GeckoResult<PromptResponse>? {
        if (current != null || owner !== session) return null
        prompt.delegate = this
        current = prompt
        return GeckoResult<PromptResponse>().also { result = it }
    }

    fun respond(prompt: BasePrompt, response: () -> PromptResponse) {
        if (prompt !== current || prompt.isComplete) return
        val completion = result
        current = null
        result = null
        completion?.complete(response())
    }

    override fun onPromptDismiss(prompt: BasePrompt) {
        if (current === prompt) dismiss()
    }

    fun dismiss() {
        val prompt = current ?: return
        if (!prompt.isComplete) respond(prompt) { prompt.dismiss() }
        current = null
        result = null
    }

    override fun onWebAuthnRelatedOriginPrompt(session: GeckoSession, prompt: WebAuthnRelatedOriginPrompt) =
        offer(session, prompt)

    override fun onAlertPrompt(session: GeckoSession, prompt: AlertPrompt) = offer(session, prompt)
    override fun onButtonPrompt(session: GeckoSession, prompt: ButtonPrompt) = offer(session, prompt)
    override fun onTextPrompt(session: GeckoSession, prompt: TextPrompt) = offer(session, prompt)
    override fun onChoicePrompt(session: GeckoSession, prompt: ChoicePrompt) = offer(session, prompt)
    override fun onFilePrompt(session: GeckoSession, prompt: FilePrompt) = offer(session, prompt)
    override fun onBeforeUnloadPrompt(session: GeckoSession, prompt: BeforeUnloadPrompt) = offer(session, prompt)
    override fun onPopupPrompt(session: GeckoSession, prompt: PopupPrompt) = offer(session, prompt)
}
