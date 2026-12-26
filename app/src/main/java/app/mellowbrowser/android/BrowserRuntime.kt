package app.mellowbrowser.android

import android.app.Application
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession.PermissionDelegate as Permission
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission as Grant

class MellowBrowser : Application() {
    // Gecko also creates the Application in child processes. Only an actual
    // browser window needs the runtime, and all windows must share one.
    internal val video by lazy { VideoWindow(this) }
    internal val playback by lazy { Playback(this) }
    internal val downloads by lazy { Downloads(this) }
    internal val metrics by lazy { Metrics() }
    internal val background by lazy { BackgroundWork(this) }
    internal val updates by lazy { BrowserUpdates(this) }
    internal val alerts by lazy { WebAlerts(this) }
    internal val store by lazy { ProfileStore(this) }
    internal val journal by lazy { SessionJournal(this) }
    internal val temporary by lazy {
        TemporaryContexts(this, runtime.storageController::clearDataForSessionContext)
    }
    internal val library by lazy { FirefoxLibrary(this) }

    // Both clients acquire and release on the main thread. A cold sync never needs Gecko.
    private var sync: SyncCoordinator? = null
    private var syncClients = 0
    internal val backgroundSuspended get() = recoveryRequested || sync?.suspended == true

    internal fun acquireSync(): SyncCoordinator {
        val current = sync ?: SyncCoordinator(this).also { sync = it }
        syncClients++
        return current
    }

    internal fun releaseSync(current: SyncCoordinator) {
        check(current === sync)
        if (--syncClients == 0) {
            sync = null
            current.close()
        }
    }

    val runtime: GeckoRuntime by lazy {
        val protection = ContentBlocking.Settings.Builder()
            .antiTracking(ContentBlocking.AntiTracking.STRICT)
            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
            .enhancedTrackingProtectionCategory(ContentBlocking.EtpCategory.STRICT)
            .queryParameterStrippingEnabled(true)
            .queryParameterStrippingPrivateBrowsingEnabled(true)
            // Keep one known click identifier covered even before Remote Settings first loads.
            .queryParameterStrippingStripList("fbclid")
            .build()
        GeckoRuntime.create(this, GeckoRuntimeSettings.Builder()
            .contentBlocking(protection)
            .consoleOutput(false)
            .debugLogging(false)
            .build()).also { engine ->
            engine.webNotificationDelegate = alerts
            // A process can die before a one-time grant is returned to prompt.
            val storage = engine.storageController
            storage.allPermissions.accept({ list ->
                list.orEmpty().filter {
                    it.permission in setOf(Permission.PERMISSION_GEOLOCATION,
                        Permission.PERMISSION_DESKTOP_NOTIFICATION) &&
                        it.value == Grant.VALUE_ALLOW
                }.forEach { storage.setPermission(it, Grant.VALUE_PROMPT) }
            }, {})
        }
    }
}
