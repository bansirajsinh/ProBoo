package com.proboo.app.data

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class RoutineTest {
    private val today = LocalDate.parse("2026-03-07")
    private val tomorrow = today.plusDays(1)
    private val wake = Habit(1, "Wake up", "Morning")
    private val meal = Habit(2, "Breakfast", "Morning")
    private val routine = Routine(
        listOf(meal, wake),
        listOf(HabitAlert(1, 9 * 60, true, true), HabitAlert(2, null, true, false)),
        listOf(HabitPlan(2, tomorrow.toString(), 9 * 60 + 30))
    )

    @Test fun tomorrowOrdersNineAndNineThirtyWithoutEditingToday() {
        assertEquals(listOf(1L), routine.schedule(today).map { it.habit.id })
        val plan = routine.schedule(tomorrow)
        assertEquals(listOf(wake, meal), plan.map { it.habit })
        assertEquals(listOf(540, 570), plan.map { it.minute })
        assertTrue(plan.first().alert.ring)
        assertFalse(plan.last().alert.ring)
        assertTrue(plan.last().alert.remind)
    }

    @Test fun overridesReplaceTheDailyTimeForOnlyOneDate() {
        val change = HabitPlan(1, tomorrow.toString(), 18 * 60)
        val moved = routine.copy(plans = listOf(change))
        assertEquals(540, moved.minute(1, today))
        assertEquals(1080, moved.minute(1, tomorrow))
        assertEquals(540, moved.minute(1, tomorrow.plusDays(1)))
        assertEquals(1, moved.pending(today).count { it.key == "1/$tomorrow" })
        val skip = moved.copy(plans = listOf(change.copy(minute = null)))
        assertNull(skip.minute(1, tomorrow))
        assertFalse(skip.pending(today).any { it.key == "1/$tomorrow" })
    }

    @Test fun dailyScheduleDoesNotDependOnYesterdayBeingCompleted() {
        val before = routine.pending(today).filter { it.habit == wake }
        assertEquals(3, before.size)
        val done = routine.copy(checks = listOf(Checkin(1, today.toString())))
        val after = done.pending(today).filter { it.habit == wake }
        assertEquals(before.drop(1), after)
    }

    @Test fun explicitFutureDateAndLastSlotAreIncludedOnce() {
        val far = today.plusMonths(1)
        val override = HabitPlan(2, far.toString(), 47 * 30)
        val records = routine.copy(plans = listOf(override)).pending(today).filter { it.habit == meal }
        assertEquals("2/$far", records.single().key)
        assertEquals(1410, records.single().minute)
    }

    @Test fun dailyWallTimeSurvivesDaylightSavingChange() {
        val zone = ZoneId.of("America/New_York")
        val visits = routine.pending(today).filter { it.habit == wake }
        val times = visits.map { it.at(zone) }
        assertEquals(23 * 3_600_000L, times[1] - times[0])
        assertTrue(times.all { Instant.ofEpochMilli(it).atZone(zone).hour == 9 })
    }
}
