package app.mellowbrowser.android

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect

private enum class BatteryAccess { REQUEST, ALLOWED, SETTINGS }

private fun batteryAccess(context: Context): BatteryAccess = runCatching {
    // An explicit background restriction is separate from the Doze exemption.
    if (Build.VERSION.SDK_INT >= 28 && context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true) {
        return@runCatching BatteryAccess.SETTINGS
    }
    when (context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName)) {
        true -> BatteryAccess.ALLOWED
        false -> BatteryAccess.REQUEST
        null -> BatteryAccess.SETTINGS
    }
}.getOrDefault(BatteryAccess.SETTINGS)

@Composable
internal fun BatteryUsageOption(backgroundEnabled: Boolean, notice: (String) -> Unit) {
    val context = LocalContext.current
    var access by remember(context) { mutableStateOf(BatteryAccess.SETTINGS) }
    var asked by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        access = batteryAccess(context)
        onPauseOrDispose { }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // The system dialog doesn't reliably return a grant result. Read the actual setting.
        access = batteryAccess(context)
        asked = true
    }
    val allowed = access == BatteryAccess.ALLOWED
    if (!backgroundEnabled && !allowed) return
    val ask = access == BatteryAccess.REQUEST && !asked
    val hint = when {
        allowed -> "Allowed for Mellow. In app info, open Battery to change it."
        ask -> "This may reduce delays for sync and updates, but can use more battery."
        else -> "In app info, open Battery to manage background activity."
    }
    Option("Unrestricted battery use", hint = hint, trailing = {
        if (allowed) Symbol(Glyph.Check, Peach, 18.dp) else Symbol(Glyph.Out, Muted, 16.dp)
    }) {
        val app = "package:${context.packageName}".toUri()
        if (ask && batteryAccess(context) == BatteryAccess.REQUEST) {
            // This APK ships on GitHub. A Play build should link to settings instead.
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)
            if (runCatching { request.launch(intent) }.isSuccess) return@Option
        }
        runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) }
            .recoverCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            .onFailure { notice("Couldn’t open Android’s battery settings") }
    }
}
