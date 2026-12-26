package app.mellowbrowser.android

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect

private enum class BrowserChoice { CURRENT, REQUEST, SETTINGS }

@Suppress("DEPRECATION")
private fun browserChoice(context: Context): BrowserChoice {
    if (Build.VERSION.SDK_INT >= 29) {
        runCatching {
            val roles = context.getSystemService(RoleManager::class.java)
            if (roles?.isRoleAvailable(RoleManager.ROLE_BROWSER) == true) {
                return if (roles.isRoleHeld(RoleManager.ROLE_BROWSER)) BrowserChoice.CURRENT else BrowserChoice.REQUEST
            }
        }
    }
    // Resolve a generic web address locally. Never send the current tab to a chooser.
    val web = Intent(Intent.ACTION_VIEW, "https://example.invalid/".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    val handler = runCatching {
        context.packageManager.resolveActivity(web, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }.getOrNull()
    return if (handler == context.packageName) BrowserChoice.CURRENT else BrowserChoice.SETTINGS
}

@Composable
internal fun DefaultBrowserOption(notice: (String) -> Unit) {
    val context = LocalContext.current
    var choice by remember(context) { mutableStateOf(BrowserChoice.SETTINGS) }
    var requested by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        choice = browserChoice(context)
        onPauseOrDispose { }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        choice = browserChoice(context)
        // Android can silently decline repeated requests. Offer Settings on the next tap.
        requested = true
    }
    val current = choice == BrowserChoice.CURRENT
    val ask = choice == BrowserChoice.REQUEST && !requested
    val hint = when {
        current -> "Mellow Browser"
        ask -> "Set Mellow Browser as default"
        else -> "Choose in Android settings"
    }
    Option("Default browser", Glyph.Globe, hint, trailing = {
        if (current) Symbol(Glyph.Check, Peach, 18.dp) else Symbol(Glyph.Out, Muted, 16.dp)
    }) {
        if (ask && Build.VERSION.SDK_INT >= 29) {
            val started = runCatching {
                val roles = context.getSystemService(RoleManager::class.java)
                request.launch(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
            }
            if (started.isSuccess) return@Option
        }
        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            .onFailure { notice("Couldn’t open Android’s default app settings") }
    }
}
