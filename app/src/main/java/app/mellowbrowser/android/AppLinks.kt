package app.mellowbrowser.android

import android.content.*
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.*
import app.mellowbrowser.core.Address
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult

internal data class AppTarget(val component: ComponentName, val name: String)
internal class AppChoice(
    val url: String,
    val targets: List<AppTarget>,
    val result: GeckoResult<AllowOrDeny>?,
    val remember: Boolean,
)

internal class AppLinks(
    private val context: Context,
    private val selected: (String) -> String?,
    private val save: (String, String) -> Unit,
    private val notice: (String) -> Unit,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    var pending by mutableStateOf<AppChoice?>(null)
        private set
    private var sent: Pair<String, Long>? = null

    private fun intent(url: String) = Intent(Intent.ACTION_VIEW, url.toUri())
        .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Consider only explicit domain handlers. A catch-all browser would create a handoff loop. */
    @Suppress("DEPRECATION")
    fun targets(url: String): List<AppTarget> {
        val safe = Address.web(url)?.takeIf { it.startsWith("https://", true) } ?: return emptyList()
        val manager = context.packageManager
        val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_RESOLVED_FILTER
        return runCatching {
            manager.queryIntentActivities(intent(safe), flags).mapNotNull { match ->
                val info = match.activityInfo ?: return@mapNotNull null
                val filter = match.filter ?: return@mapNotNull null
                if (!info.exported || !info.enabled || info.packageName == context.packageName ||
                    (0 until filter.countDataAuthorities()).none {
                        filter.getDataAuthority(it).host.trim('*', '.').isNotEmpty()
                    }) return@mapNotNull null
                AppTarget(ComponentName(info.packageName, info.name), info.applicationInfo.loadLabel(manager).toString())
            }.distinctBy { it.component.packageName }
        }.getOrDefault(emptyList())
    }

    /** Called only for a user gesture, never for a redirect, typed address or background navigation. */
    fun request(url: String, canRemember: Boolean): GeckoResult<AllowOrDeny>? {
        if (pending != null || bounced(url)) return null
        val choice = if (canRemember) selected(url) else null
        if (choice == "") return null
        val apps = targets(url)
        if (apps.isEmpty()) return null
        if (choice != null) {
            val target = apps.firstOrNull { it.component.packageName == choice } ?: return null
            return if (launch(url, target)) GeckoResult.deny() else null
        }
        val result = GeckoResult<AllowOrDeny>()
        pending = AppChoice(url, apps, result, canRemember)
        return result
    }

    fun manual(url: String, canRemember: Boolean) {
        cancel()
        val apps = targets(url)
        if (apps.isEmpty()) notice("No installed app handles this link")
        else pending = AppChoice(url, apps, null, canRemember)
    }

    fun bounced(url: String): Boolean {
        val (domain, at) = sent ?: return false
        return clock() - at in 0..15_000 && Address.domain(url) == domain
    }

    fun launch(url: String, target: AppTarget): Boolean {
        val domain = Address.domain(url) ?: return false
        if (targets(url).none { it.component == target.component }) return false
        val link = intent(url).setComponent(target.component)
        if (Build.VERSION.SDK_INT >= 30) link.addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
        return runCatching {
            context.startActivity(link)
            sent = domain to clock()
            true
        }.getOrDefault(false)
    }

    fun decide(choice: AppChoice, target: AppTarget?, remember: Boolean) {
        if (pending !== choice) return
        pending = null
        val opened = target != null && target in choice.targets && launch(choice.url, target)
        if (target != null && !opened) notice("Couldn’t open that app")
        if (choice.remember && remember && (target == null || opened)) {
            save(choice.url, target?.component?.packageName.orEmpty())
        }
        choice.result?.complete(if (opened) AllowOrDeny.DENY else AllowOrDeny.ALLOW)
    }

    fun cancel() {
        val old = pending
        pending = null
        old?.result?.complete(AllowOrDeny.DENY)
    }
}

@Composable
internal fun AppLinkSheet(links: AppLinks, choice: AppChoice) {
    var remember by remember(choice) { mutableStateOf(false) }
    Sheet("Open link", links::cancel) {
        Note(Address.origin(choice.url).orEmpty(), Bright)
        if (choice.remember) SwitchOption("Remember for this site", remember) { remember = it }
        choice.targets.forEach { target ->
            Option(target.name, Glyph.Out, hint = target.component.packageName) {
                links.decide(choice, target, remember)
            }
        }
        Option("Stay in Mellow Browser", Glyph.Globe) { links.decide(choice, null, remember) }
    }
}
