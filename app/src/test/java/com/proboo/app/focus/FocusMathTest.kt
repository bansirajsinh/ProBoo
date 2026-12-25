package com.proboo.app.focus

import org.junit.Assert.*
import org.junit.Test

class FocusMathTest {
    @Test fun switchingAwayLockingAndResumingCountsOnlyForegroundTime() {
        val target = 25 * FocusMath.MIN
        var elapsed = 0L
        var now = 1_500_000L
        var since: Long? = null
        fun transition(pkg: String?, bonus: Boolean = false, paused: Boolean = false) {
            elapsed = FocusMath.duration(elapsed, since, now, target)
            since = if (FocusMath.tracking("study", pkg, bonus, paused)) now else null
        }
        transition("study")
        now += 4 * FocusMath.MIN
        transition("study") // Duplicate window change.
        now += 6 * FocusMath.MIN
        transition("other")
        now += 5 * FocusMath.MIN
        transition(null) // Lock.
        now += 2 * FocusMath.MIN
        transition("study", bonus = true)
        now += 5 * FocusMath.MIN
        transition("study", paused = true)
        now += 3 * FocusMath.MIN
        transition("study")
        assertEquals(10 * FocusMath.MIN, elapsed)
        now += 15 * FocusMath.MIN
        transition(null)
        assertEquals(target, elapsed)
        assertEquals(5, FocusMath.award(elapsed, 25, 5, 0, 30))
    }

    @Test fun creditOnlyForWholeWorkBlocks() {
        assertEquals(0, FocusMath.award(25 * FocusMath.MIN - 1, 25, 5, 0, 30))
        assertEquals(5, FocusMath.award(25 * FocusMath.MIN, 25, 5, 0, 30))
        assertEquals(10, FocusMath.award(50 * FocusMath.MIN, 25, 5, 0, 30))
        assertEquals(20, FocusMath.award(100 * FocusMath.MIN, 25, 5, 0, 30))
    }

    @Test fun configuredCapCountsAllEarnedMinutesEvenAfterSpending() {
        assertEquals(3, FocusMath.award(25 * FocusMath.MIN, 10, 4, 27, 30))
        assertEquals(0, FocusMath.award(25 * FocusMath.MIN, 10, 4, 30, 25))
        assertEquals(8, FocusMath.award(25 * FocusMath.MIN, 10, 4, 0, 15))
    }

    @Test fun monotonicSegmentsHandleOldTicksAndLateDelivery() {
        assertEquals(900L, FocusMath.duration(900, 100, 50, 1_000))
        assertEquals(1_000L, FocusMath.duration(900, 100, 200_000, 1_000))
        assertEquals(200_800L, FocusMath.duration(900, 100, 200_000, 0))
        assertEquals(900L, FocusMath.duration(900, null, 200_000, 0))
    }
}
