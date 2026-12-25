package app.mellowbrowser.core

/** Soft target in live sessions. Visible pages stay live regardless of this target. */
object MemoryBudget {
    enum class FormDecision { KEEP, RECHECK, UNLOAD }

    /** A query started during navigation can lose its reply as Gecko switches documents. */
    fun afterFormCheck(hasData: Boolean?, sameDocument: Boolean, finishedDuringCheck: Boolean): FormDecision = when {
        !sameDocument -> FormDecision.RECHECK
        hasData == false -> FormDecision.UNLOAD
        hasData == null && finishedDuringCheck -> FormDecision.RECHECK
        else -> FormDecision.KEEP
    }

    fun sessions(totalMiB: Long, availableMiB: Long, lowEnd: Boolean, pressure: Boolean): Int {
        if (pressure || availableMiB < 400) return 1
        val hardware = when {
            lowEnd || totalMiB < 3000 -> 2
            totalMiB < 5500 -> 4
            totalMiB < 8500 -> 6
            totalMiB < 13000 -> 9
            else -> 12
        }
        // Leave headroom for the OS, other apps and a newly opened page.
        val headroom = 1 + (availableMiB - 320) / 280
        return headroom.coerceIn(1L, hardware.toLong()).toInt()
    }
}
