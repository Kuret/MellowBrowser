package app.mellowbrowser.android

import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

@Composable
internal fun PasswordManagers(model: BrowserModel, close: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val manager = context.getSystemService(AutofillManager::class.java)
    var available by remember { mutableStateOf(manager?.isEnabled == true) }
    DisposableEffect(view) {
        val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener {
            if (it) available = manager?.isEnabled == true
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }
    Sheet("Password managers", close) {
        SwitchOption("Use Android Autofill", model.prefs.autofill,
            "Your chosen password manager handles filling and saving. Mellow doesn’t store passwords.") {
            model.configure(model.prefs.copy(autofill = it))
        }
        Note(if (available) "Android Autofill is available." else "Choose an Autofill service in Android settings.", Muted)
        Option("Android Autofill settings", Glyph.Settings, enabled = manager != null) {
            val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, "package:${context.packageName}".toUri())
            runCatching { context.startActivity(intent) }.onFailure {
                runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }
        Line()
        Section("Passkeys")
        Note("Android handles passkey requests from websites. Your provider must recognize Mellow Browser.", Muted)
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            Option("Passkey settings", Glyph.Settings) {
                try {
                    context.startActivity(Intent(Settings.ACTION_CREDENTIAL_PROVIDER, "package:${context.packageName}".toUri()))
                } catch (_: Exception) {
                    model.notice("Passkey settings unavailable")
                }
            }
        }
        Line()
        Section("1Password")
        Note("Select 1Password in Android settings. Check the website in each suggestion before filling. If only Mellow Browser appears, open 1Password and look up the website.")
        Option("1Password Autofill guide", Glyph.Out) { model.open("https://support.1password.com/android-autofill/") }
    }
}
