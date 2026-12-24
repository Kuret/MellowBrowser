package app.mellowbrowser.android

import android.util.SparseArray
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.mozilla.geckoview.Autofill

/** Dummy form data only. No credential provider or account is required. */
@RunWith(AndroidJUnit4::class)
class AutofillTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun fields(node: Autofill.Node): List<Autofill.Node> =
        listOf(node).filter { it.tag.equals("input", true) } + node.children.flatMap(::fields)

    @Test fun geckoLabelsLoginFieldsWithTheActiveSite() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { """<title>Sign in</title><form method="post">
            <input id="user" autocomplete="username">
            <input id="secret" type="password" autocomplete="current-password">
            <button type="submit">Continue</button></form>
            <script>setInterval(() => {
                if (document.querySelector("#user").value === "fixture" &&
                    document.querySelector("#secret").value === "sample") document.title = "Filled";
            }, 200)</script>""" }.use { site ->
            try {
                for (host in listOf("127.0.0.1", "localhost")) {
                    ui.runOnIdle { model.open(site.origin.replace("127.0.0.1", host) + "/login") }
                    ui.waitUntil(15_000) { model.pool.active?.page?.title == "Sign in" }
                    val session = model.pool.active!!.session
                    ui.waitUntil(12_000) {
                        ui.runOnUiThread { fields(session.autofillSession.root).size >= 2 }
                    }
                    ui.runOnIdle {
                        assertNotNull(session.autofillDelegate)
                        val form = session.autofillSession
                        val inputs = fields(form.root)
                        assertTrue(inputs.all { it.domain.contains(host) })
                        val values = SparseArray<CharSequence>()
                        values.put(form.dataFor(inputs.first { it.getAttribute("id") == "user" }).id, "fixture")
                        values.put(form.dataFor(inputs.first { it.getAttribute("id") == "secret" }).id, "sample")
                        form.autofill(values)
                    }
                    ui.waitUntil(10_000) { model.pool.active?.page?.title == "Filled" }
                }
                ui.runOnIdle { model.configure(model.prefs.copy(autofill = false)) }
                ui.runOnIdle { assertNull(model.pool.active!!.session.autofillDelegate) }
            } finally {
                ui.runOnIdle {
                    model.configure(model.prefs.copy(autofill = true))
                    model.dismiss()
                    model.change(original)
                    model.forget()
                }
            }
        }
    }
}
