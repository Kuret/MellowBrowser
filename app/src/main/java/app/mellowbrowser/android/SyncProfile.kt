package app.mellowbrowser.android

import androidx.compose.runtime.mutableStateOf
import app.mellowbrowser.core.Profile
import app.mellowbrowser.core.retainLayouts
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The window and the worker share the same regular profile, including edits not yet on disk. */
internal class SyncProfile(private val store: ProfileStore) {
    val regular = mutableStateOf(Profile())
    private val opening = Mutex()
    var loaded = false
        private set
    var window: ((Profile) -> Unit)? = null

    // Serialize the initial disk read only. Opening a window never waits for the network.
    suspend fun open(replacement: (suspend () -> Profile)? = null, allowed: () -> Boolean = { false }) =
        opening.withLock {
            if (loaded) return@withLock OpenedProfile(regular.value)
            store.open(replacement, allowed).also {
                regular.value = it.profile
                loaded = true
            }
        }

    fun save(next: Profile) {
        check(loaded)
        val publish = window
        if (publish != null) return publish(next)
        if (regular.value == next) return
        regular.value = next.retainTabs()
        store.write(regular.value)
    }
}

internal fun Profile.retainTabs(): Profile {
    val updated = if (temporaryTabs.any { sidebar.items[it]?.isTab != true }) {
        copy(temporaryTabs = temporaryTabs.filterTo(mutableSetOf()) { sidebar.items[it]?.isTab == true })
    } else this
    return updated.retainLayouts()
}
