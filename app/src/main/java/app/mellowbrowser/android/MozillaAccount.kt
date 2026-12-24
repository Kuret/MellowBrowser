package app.mellowbrowser.android

import android.content.Context
import app.mellowbrowser.core.SyncBlocked
import app.mellowbrowser.core.SyncCredentials
import mozilla.appservices.RustComponentsInitializer
import mozilla.appservices.fxaclient.*
import mozilla.appservices.sync15.DeviceType
import mozilla.appservices.viaduct.RustHttpConfig
import mozilla.components.lib.fetch.httpurlconnection.HttpURLConnectionClient

/**
 * Runs on a worker thread. Use Mozilla's OAuth and scoped-key implementation.
 * The application never asks for a password or a general account session token.
 */
internal class MozillaAccount(context: Context) {
    private val vault = Vault(context, "mozilla-account")
    private val device = DeviceConfig("Mellow Browser", DeviceType.MOBILE, emptyList())
    private var client: FxaClient? = null

    fun connected() = vault.exists()

    @Synchronized
    fun begin(): String {
        check(!connected())
        initServices()
        client?.close()
        val account = FxaClient(FxaConfig(FxaServer.Release, CLIENT_ID, REDIRECT_URI))
        client = account
        account.processEvent(FxaEvent.Initialize(device))
        val state = account.processEvent(
            FxaEvent.BeginOAuthFlow("sync", listOf("profile", SCOPE), "mellow-browser"),
        )
        return (state as? FxaState.Authenticating)?.oauthUrl ?: throw SyncBlocked(SyncBlocked.Reason.AUTH)
    }

    @Synchronized
    fun finish(code: String, state: String) {
        val account = checkNotNull(client)
        val result = account.processEvent(FxaEvent.CompleteOAuthFlow(code, state))
        if (result != FxaState.Connected) throw SyncBlocked(SyncBlocked.Reason.AUTH)
        vault.save(account.toJSONString())
    }

    @Synchronized
    fun credentials(refresh: Boolean): SyncCredentials {
        val account = restore()
        if (refresh) account.clearAccessTokenCache()
        val token = account.getAccessToken(SCOPE, useCache = !refresh)
        val key = token.key ?: throw SyncBlocked(SyncBlocked.Reason.AUTH)
        vault.save(account.toJSONString())
        return SyncCredentials(account.getTokenServerEndpointURL(), key.kid, token.token, key.k)
    }

    @Synchronized
    fun deviceId(): String = restore().getCurrentDeviceId()

    private fun restore(): FxaClient {
        client?.let { return it }
        initServices()
        val account = FxaClient.fromJSONString(checkNotNull(vault.load()))
        val state = account.processEvent(FxaEvent.Initialize(device))
        if (state != FxaState.Connected) {
            account.close()
            throw SyncBlocked(SyncBlocked.Reason.AUTH)
        }
        client = account
        return account
    }

    @Synchronized
    fun disconnect() {
        try {
            if (connected()) runCatching { restore().disconnect() }
        } finally {
            vault.clear()
            close()
        }
    }

    @Synchronized
    fun close() {
        client?.close()
        client = null
    }

    companion object {
        // Firefox for Android's public WebChannel OAuth configuration.
        private const val CLIENT_ID = "a2270f727f45f648"
        private const val REDIRECT_URI = "urn:ietf:wg:oauth:2.0:oob:oauth-redirect-webchannel"
        private const val SCOPE = "https://identity.mozilla.com/apps/oldsync"

        private val services by lazy {
            RustComponentsInitializer.init()
            RustHttpConfig.setClient(lazy { HttpURLConnectionClient() })
        }

        fun initServices() = services
    }
}
