package app.mellowbrowser.core

import kotlin.test.*

class MemoryBudgetTest {
    @Test fun anUnansweredCheckGetsAnotherChanceOnlyIfTheDocumentChangedOrFinishedLoading() {
        val retry = MemoryBudget.FormDecision.RECHECK
        val keep = MemoryBudget.FormDecision.KEEP
        assertEquals(retry, MemoryBudget.afterFormCheck(null, sameDocument = true, finishedDuringCheck = true))
        assertEquals(keep, MemoryBudget.afterFormCheck(null, sameDocument = true, finishedDuringCheck = false))
        for (finished in listOf(false, true)) {
            assertEquals(keep, MemoryBudget.afterFormCheck(true, true, finished))
            assertEquals(MemoryBudget.FormDecision.UNLOAD, MemoryBudget.afterFormCheck(false, true, finished))
            for (answer in listOf(true, false, null)) {
                assertEquals(retry, MemoryBudget.afterFormCheck(answer, false, finished))
            }
        }
    }

    @Test fun liveSessionBudgetShrinksAsOsPressureIncreases() {
        assertEquals(1, MemoryBudget.sessions(16384, 7500, false, true))
        assertEquals(1, MemoryBudget.sessions(16384, 256, false, false))
        assertEquals(2, MemoryBudget.sessions(8192, 4096, true, false))
        assertEquals(6, MemoryBudget.sessions(8192, 4500, false, false))
        assertEquals(12, MemoryBudget.sessions(16384, 7500, false, false))
        val growing = (0L..8000L step 100).map { MemoryBudget.sessions(16384, it, false, false) }
        assertEquals(growing.sorted(), growing)
    }
}
