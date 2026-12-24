package app.mellowbrowser.upgrade

import android.app.assist.AssistStructure
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.*
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import java.util.concurrent.LinkedBlockingQueue

/** Debug test APK only. No account, field value collection or persistent storage. */
class FixtureAutofill : AutofillService() {
    companion object {
        @Volatile var target: String? = null
        val offered = LinkedBlockingQueue<String>()
        val saved = LinkedBlockingQueue<String>()
    }

    private data class Form(val host: String, val user: AutofillId, val password: AutofillId)

    private fun AssistStructure.ViewNode.fields(): List<AssistStructure.ViewNode> =
        listOf(this) + (0 until childCount).flatMap { getChildAt(it).fields() }

    private fun form(structure: AssistStructure): Form? {
        if (Build.HARDWARE !in setOf("ranchu", "goldfish") || target == null ||
            structure.activityComponent?.packageName != target) return null
        val fields = (0 until structure.windowNodeCount).flatMap {
            structure.getWindowNodeAt(it).rootViewNode.fields()
        }
        fun field(id: String) = fields.singleOrNull { node ->
            node.htmlInfo?.attributes?.any { it.first == "id" && it.second == id } == true
        }
        val user = field("fixture-user") ?: return null
        val password = field("fixture-password") ?: return null
        val host = user.webDomain?.takeIf { it == "127.0.0.1" || it == "localhost" } ?: return null
        if (password.webDomain != host || password.autofillHints?.contains(View.AUTOFILL_HINT_PASSWORD) != true) return null
        return Form(host, user.autofillId ?: return null, password.autofillId ?: return null)
    }

    @Suppress("DEPRECATION")
    override fun onFillRequest(request: FillRequest, signal: CancellationSignal, callback: FillCallback) {
        if (signal.isCanceled) return
        val form = form(request.fillContexts.last().structure) ?: return callback.onSuccess(null)
        offered.offer(form.host)
        val choice = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, "Example · ${form.host}")
        }
        val dataset = Dataset.Builder(choice)
            .setValue(form.user, AutofillValue.forText("demo-${form.host}"))
            .setValue(form.password, AutofillValue.forText("test-only")).build()
        val save = SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD or SaveInfo.SAVE_DATA_TYPE_USERNAME,
            arrayOf(form.user, form.password)).build()
        callback.onSuccess(FillResponse.Builder().addDataset(dataset).setSaveInfo(save).build())
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        form(request.fillContexts.last().structure)?.let { saved.offer(it.host) }
        callback.onSuccess()
    }
}
