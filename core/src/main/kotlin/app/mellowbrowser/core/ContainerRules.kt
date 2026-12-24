package app.mellowbrowser.core

import kotlinx.serialization.Serializable

enum class TemporaryMode { OFF, ALLOWLIST, BLOCKLIST }
enum class StorageOnce { DEFAULT, TEMPORARY, PERSISTENT }

/** Local, exact-host policies. Switching modes must never invert an existing list. */
@Serializable
data class ContainerRules(
    val mode: TemporaryMode = TemporaryMode.OFF,
    val allowed: Set<String> = emptySet(),
    val blocked: Set<String> = emptySet(),
) {
    val listed get() = if (mode == TemporaryMode.ALLOWLIST) allowed else blocked

    fun listed(site: String, include: Boolean): ContainerRules {
        val domain = Address.siteKey(site) ?: return this
        val next = if (include) listed + domain else listed - domain
        return when (mode) {
            TemporaryMode.OFF -> this
            TemporaryMode.ALLOWLIST -> copy(allowed = next)
            TemporaryMode.BLOCKLIST -> copy(blocked = next)
        }
    }

    fun temporary(url: String): Boolean {
        if (mode == TemporaryMode.OFF) return false
        val domain = Address.domain(url) ?: return false
        return (domain in listed) == (mode == TemporaryMode.BLOCKLIST)
    }
}
