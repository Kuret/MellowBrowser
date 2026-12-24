package app.mellowbrowser.android

import android.app.Application
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

class MellowBrowser : Application() {
    // Gecko also creates the Application in child processes. Only an actual
    // browser window needs the runtime, and all windows must share one.
    internal val journal by lazy { SessionJournal(this) }
    internal val library by lazy { FirefoxLibrary(this) }

    val runtime: GeckoRuntime by lazy {
        val protection = ContentBlocking.Settings.Builder()
            .antiTracking(ContentBlocking.AntiTracking.STRICT)
            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
            .enhancedTrackingProtectionCategory(ContentBlocking.EtpCategory.STRICT)
            .queryParameterStrippingEnabled(true)
            .build()
        GeckoRuntime.create(this, GeckoRuntimeSettings.Builder()
            .contentBlocking(protection)
            .consoleOutput(false)
            .build())
    }
}
