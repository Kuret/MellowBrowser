package app.mellowbrowser.upgrade

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.credentials.CredentialManager
import android.net.Uri
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import app.mellowbrowser.android.TestSite
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PasskeyApiTest : BrowserApkTest() {
    private val context = runner.targetContext
    private val service = ComponentName(context, FixturePasskeys::class.java)

    private fun <T> withSettingsAccess(block: () -> T): T {
        val automation = runner.uiAutomation
        automation.adoptShellPermissionIdentity(Manifest.permission.WRITE_SECURE_SETTINGS)
        return try { block() } finally { automation.dropShellPermissionIdentity() }
    }

    private fun page() = """
        <!doctype html><meta name="viewport" content="width=device-width">
        <title>WebAuthn</title>
        <style>button {display:block; padding:24px; margin:24px; font-size:20px}</style>
        <button onclick="run('get')">Test get</button>
        <button onclick="run('create')">Test create</button>
        <button onclick="pending?.abort()">Cancel request</button>
        <p id="state">Test ready</p>
        <script>
        let pending;
        async function run(method) {
            pending = new AbortController();
            const state = document.getElementById('state');
            state.innerText = 'Started ' + method;
            const publicKey = {challenge: new Uint8Array(32), timeout: 10000};
            if (method === 'create') {
                publicKey.rp = {id: 'localhost', name: 'Local fixture'};
                publicKey.user = {id: new Uint8Array(16), name: 'test', displayName: 'Fixture'};
                publicKey.pubKeyCredParams = [{type: 'public-key', alg: -7}];
            } else {
                publicKey.rpId = 'localhost';
            }
            try {
                await navigator.credentials[method]({publicKey, signal: pending.signal});
                state.innerText = 'Unexpected success';
            } catch (e) {
                state.innerText = 'Declined ' + method;
            }
        }
        </script>
    """.trimIndent()

    private fun exercise(origin: String, operation: String) {
        FixturePasskeys.received.clear()
        FixturePasskeys.target = FixturePasskeys.Target(app, origin)
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$origin/$operation"))
            .setClassName(app, "app.mellowbrowser.android.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        find(By.text("Test ready"), 45_000)
        find(By.text("Test $operation")).click()
        val received = FixturePasskeys.received.poll(20, TimeUnit.SECONDS)
        check(received == operation) { "Expected $operation, provider reported $received" }
        // A provider with no keys may leave a hardware-key or Play Services fallback pending.
        // Cancel from the page and verify that the browser can still deliver the result.
        find(By.text("Cancel request")).click()
        find(By.text("Declined $operation"), 25_000)
    }

    @Test fun androidReceivesTheBrowserOriginForBothWebAuthnOperations() {
        check(InstrumentationRegistry.getArguments().getString("providerTest") == "passkeys")
        check(version() == null)
        install("previous.apk")
        val resolver = context.contentResolver
        val settings = listOf("credential_service", "credential_service_primary")
        // Android hides these two keys from the application process, including test APKs.
        val before = settings.associateWith { key ->
            phone.executeShellCommand("settings get secure $key").trim().takeUnless { it == "null" }
        }
        try {
            withSettingsAccess {
                settings.forEach { check(Settings.Secure.putString(resolver, it, service.flattenToString())) }
            }
            val manager = context.getSystemService(CredentialManager::class.java)
            check(phone.wait({ manager.isEnabledCredentialProviderService(service) }, 8000))
            TestSite { page() }.use { server ->
                val origin = server.origin.replace("127.0.0.1", "localhost")
                exercise(origin, "get")
                exercise(origin, "create")
            }
        } finally {
            FixturePasskeys.target = null
            withSettingsAccess {
                before.forEach { (key, value) -> check(Settings.Secure.putString(resolver, key, value)) }
            }
        }
    }
}
