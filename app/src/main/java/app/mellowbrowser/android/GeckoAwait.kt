package app.mellowbrowser.android

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.mozilla.geckoview.GeckoResult

internal suspend fun <T> GeckoResult<T>.value(): T? = suspendCancellableCoroutine { continuation ->
    accept({ if (continuation.isActive) continuation.resume(it) },
        { if (continuation.isActive) continuation.resumeWithException(it ?: IllegalStateException()) })
}
