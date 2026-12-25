package app.mellowbrowser.upgrade

import android.credentials.ClearCredentialStateException
import android.credentials.CreateCredentialException
import android.credentials.GetCredentialException
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.service.credentials.*
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue

/** Checks loopback origin, relying party and hash length. Never creates or returns a key. */
class FixturePasskeys : CredentialProviderService() {
    data class Target(val app: String, val origin: String)

    companion object {
        @Volatile var target: Target? = null
        val received = LinkedBlockingQueue<String>()
    }

    private fun verify(caller: CallingAppInfo?, type: String, data: Bundle, create: Boolean) {
        val expected = target ?: return
        if (Build.HARDWARE !in setOf("ranchu", "goldfish") || caller?.packageName != expected.app) return
        val result = when {
            type != "androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL" -> "wrong type"
            caller.origin != expected.origin -> "wrong origin"
            data.getByteArray("androidx.credentials.BUNDLE_KEY_CLIENT_DATA_HASH")?.size != 32 -> "missing client data hash"
            else -> {
                val json = runCatching { JSONObject(data.getString("androidx.credentials.BUNDLE_KEY_REQUEST_JSON").orEmpty()) }
                    .getOrNull()
                val party = if (create) json?.optJSONObject("rp")?.optString("id") else json?.optString("rpId")
                when {
                    party != "localhost" -> "wrong relying party"
                    create -> "create"
                    else -> "get"
                }
            }
        }
        received.offer(result)
    }

    override fun onBeginCreateCredential(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        verify(request.callingAppInfo, request.type, request.data, true)
        callback.onResult(BeginCreateCredentialResponse.Builder().build())
    }

    override fun onBeginGetCredential(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        request.beginGetCredentialOptions.forEach {
            verify(request.callingAppInfo, it.type, it.candidateQueryData, false)
        }
        callback.onResult(BeginGetCredentialResponse.Builder().build())
    }

    override fun onClearCredentialState(
        request: ClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void, ClearCredentialStateException>,
    ) = callback.onResult(null)
}
