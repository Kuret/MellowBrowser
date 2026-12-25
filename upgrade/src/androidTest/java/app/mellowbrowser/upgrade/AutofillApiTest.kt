package app.mellowbrowser.upgrade

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.mellowbrowser.android.TestSite
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith

/** Real Android Autofill, limited to a disposable managed emulator and two loopback origins. */
@RunWith(AndroidJUnit4::class)
class AutofillApiTest : BrowserApkTest() {
    private val context = runner.targetContext
    private val resolver = context.contentResolver
    private val service = ComponentName(context, FixtureAutofill::class.java).flattenToString()

    private fun select(provider: String?) {
        val ui = runner.uiAutomation
        ui.adoptShellPermissionIdentity(Manifest.permission.WRITE_SECURE_SETTINGS)
        try {
            check(Settings.Secure.putString(resolver, "autofill_service", provider))
        } finally { ui.dropShellPermissionIdentity() }
    }

    private fun page(path: String) = if (path == "/complete") "<!doctype html><title>Done</title><p>Submitted</p>" else """
        <!doctype html><meta name="viewport" content="width=device-width">
        <title>Form $path</title>
        <style>input,button{display:block;font-size:20px;margin:12px;padding:8px}
          input,button {height:80px} body {padding-top:24px}</style>
        <form action="/complete" method="post">
          <input id="fixture-user" autocomplete="username" placeholder="Example user">
          <input id="fixture-password" type="password" autocomplete="current-password">
          <button type="submit">Submit form</button>
        </form>
        <p id="status">Opening</p>
        <script>
          const user = document.getElementById("fixture-user");
          const secret = document.getElementById("fixture-password");
          const status = document.getElementById("status");
          // Gecko registers new virtual Autofill fields asynchronously after the first paint.
          window.addEventListener("load", () => setTimeout(() => {status.innerText = "Ready $path"}, 1500));
          const filled = setInterval(() => {
            if (user.value === "demo-" + location.hostname && secret.value === "test-only") {
              clearInterval(filled);
              status.innerText = "Filled " + location.hostname;
            }
          }, 100);
          const edited = setInterval(() => {
            if (user.value === "updated-example") {
              clearInterval(edited);
              status.innerText = "Edited";
            }
          }, 100);
        </script>
    """.trimIndent()

    private fun visit(origin: String, path: String) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(origin + path))
            .setClassName(app, "app.mellowbrowser.android.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        find(By.text("Ready $path"), 45_000)
    }

    private fun fill(host: String) {
        FixtureAutofill.offered.clear()
        val fields = By.clazz("android.widget.EditText")
        val choice = By.text("Example · $host")
        // Android can dismiss a dropdown while the keyboard resizes the window.
        find(fields).click()
        if (!phone.wait(Until.hasObject(choice), 5_000)) {
            phone.findObjects(fields).last().click()
        }
        find(choice, 20_000).click()
        find(By.text("Filled $host"), 35_000)
        check(FixtureAutofill.offered.toSet() == setOf(host))
    }

    @Test fun androidSeesTheCurrentHostWhenFillingAndSaving() {
        check(InstrumentationRegistry.getArguments().getString("providerTest") == "autofill")
        check(version() == null)
        install("previous.apk")
        val previous = Settings.Secure.getString(resolver, "autofill_service")
        try {
            FixtureAutofill.target = app
            select(service)
            val manager = context.getSystemService(AutofillManager::class.java)
            check(phone.wait({ manager.hasEnabledAutofillServices() }, 8_000)) { "Android did not enable the test service" }
            TestSite(page = ::page).use { server ->
                visit(server.origin, "/first")
                fill("127.0.0.1")
                visit(server.origin.replace("127.0.0.1", "localhost"), "/next")
                fill("localhost")
                find(By.clazz("android.widget.EditText")).text = "updated-example"
                find(By.text("Edited"))
                find(By.text("Submit form")).click()
                find(By.res("android", "autofill_save_yes"), 20_000).click()
                check(FixtureAutofill.saved.poll(8, TimeUnit.SECONDS) == "localhost")
                find(By.text("Submitted"))
            }
        } finally {
            FixtureAutofill.target = null
            select(previous)
        }
    }
}
