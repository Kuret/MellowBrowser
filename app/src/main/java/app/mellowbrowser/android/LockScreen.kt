package app.mellowbrowser.android

import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
private fun biometricAvailable(): Boolean {
    val context = LocalContext.current
    var available by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        available = UnlockPrompt.available(context)
        onPauseOrDispose { }
    }
    return available
}

@Composable
private fun EnrollBiometrics(model: BrowserModel) {
    val context = LocalContext.current
    Note("Set up a strong biometric, such as a fingerprint, in Android settings. If authentication is temporarily unavailable, try again later.", Muted)
    Option("Android security settings", Glyph.Locked) {
        val intent = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_BIOMETRIC_ENROLL)
            .putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BiometricManager.Authenticators.BIOMETRIC_STRONG)
        else Intent(Settings.ACTION_SECURITY_SETTINGS)
        runCatching { context.startActivity(intent) }
            .recoverCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
            .onFailure { model.notice("Open Android settings to check your biometrics.") }
    }
}

@Composable
internal fun LockScreen(model: BrowserModel) {
    val available = biometricAvailable()
    val locks = model.locks
    Box(Modifier.fillMaxSize().background(Ink).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Symbol(Glyph.Locked, Peach, 42.dp)
            Spacer(Modifier.height(12.dp))
            Note("Unlock to continue.", Bright)
            Primary("Unlock", enabled = available && locks.pending == null && !locks.writing) { locks.request() }
            if (!available) EnrollBiometrics(model)
            if (!model.recovering) {
                val public = model.sidebar.spaces.filterNot { model.locked(it.id) }
                if (public.isNotEmpty()) {
                    Line()
                    Section("Open an unlocked space")
                    for (space in public) {
                        Option(space.label, leading = { SpaceMark(space) }) { model.publicSpace(space.id) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SpaceLockSettings(model: BrowserModel, close: () -> Unit) {
    val available = biometricAvailable()
    val locks = model.locks
    val enabled = available && locks.pending == null && !locks.writing
    val spaces = model.sidebar.spaces
    Sheet("Space locks", close) {
        Note("One biometric check unlocks your protected spaces, Essentials, bookmarks, history and other shared data until Mellow goes into the background.")
        Note("Space names stay visible. Locking a space hides its tabs on this device. It doesn’t isolate cookies or stop Zen Sync. Downloads you save are still available outside Mellow.", Muted)
        Note("While any space has a lock, Mellow blocks screenshots. Protected tabs can’t use picture-in-picture, background playback or site notifications.", Muted)
        if (!available) EnrollBiometrics(model)
        if (locks.enabled) {
            if (locks.restricted) Option("Unlock spaces", Glyph.Locked, enabled = enabled) { locks.request() }
            else Option("Lock now", Glyph.Locked, enabled = !locks.writing) { locks.lock() }
        }
        Section("Require biometrics")
        for (space in spaces) {
            SwitchOption(space.label, space.id in locks.spaces, enabled = enabled) { locks.set(space.id, it) }
        }
        for (id in locks.spaces - spaces.map { it.id }.toSet()) {
            Option("Remove lock for a missing space", Glyph.Trash, enabled = enabled) { locks.set(id, false) }
        }
    }
}
