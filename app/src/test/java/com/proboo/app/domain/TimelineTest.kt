package com.proboo.app.domain

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class TimelineTest {
    private fun open(at: Long, name: String = "learn") = UsageChange(at, Transition.RESUME, name)
    private fun pause(at: Long, name: String = "learn") = UsageChange(at, Transition.PAUSE, name)
    @Test fun internalActivitiesAndDuplicateStartsMerge() {
        assertEquals(listOf(Interval("learn", 0, 120000)),
            timeline(sequenceOf(open(0), open(50), pause(100), open(101)), 120000))
    }
    @Test fun switchThenStalePauseIsDisjoint() {
        val spans = timeline(sequenceOf(open(0), open(5,"play"), pause(6), open(9)), 12)
        assertEquals(listOf(5L,4L,3L), spans.map { it.end-it.start })
    }
    @Test fun lockAndRestartCloseOwners() {
        val spans = timeline(sequenceOf(open(0), UsageChange(4, Transition.OFF), open(5),
            UsageChange(9, Transition.ON), open(10), UsageChange(11, Transition.RESET)), 50)
        assertEquals(5L, spans.sumOf { it.end - it.start })
    }
    @Test fun noNegativeOrFutureUsageAfterClockChange() {
        assertEquals(listOf(Interval("learn", 20, 25)), timeline(sequenceOf(open(20), pause(13), pause(30)), 25))
    }
    @Test fun dstAndMidnight() {
        val zone = ZoneId.of("America/New_York")
        for ((day, len) in listOf("2026-03-08" to 23, "2026-11-01" to 25)) {
            val date = LocalDate.parse(day)
            val parts = Interval("a", date.midnight(zone), date.plusDays(1).midnight(zone)).hours(zone)
            assertEquals(len, parts.size)
            assertEquals(1, parts.sumOf { it.opens })
            assertEquals(3600000L*len, parts.sumOf { it.ms })
        }
    }
    @Test fun missingComponentsRenormalize() {
        assertEquals(100, score(0,0,10,10,null,10,null,7).value)
        assertEquals(0, score(0,0,0,0,null,0,null,0).value)
        assertEquals(75, score(1,1,0,1,1,1,0,7).value)
    }
    @Test fun streakCanContinueThroughYesterday() {
        val today = LocalDate.of(2026,3,20)
        assertEquals(2 to 3, streaks(listOf(1L,2L,4L,5L,6L).map { today.minusDays(it) }.toSet(),today))
    }
}
