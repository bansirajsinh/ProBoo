package com.proboo.app.tasks

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class TaskRulesTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(day: String, hour: Int = 9) = LocalDate.parse(day).atTime(hour, 0).millis(zone)
    private fun plan(day: String, cycle: String): Plan {
        val start = at(day)
        return Plan(
            TaskOccurrenceEntity(id = 4L, taskId = 1L, title = "Review notes", cycle = cycle,
                start = start, zone = zone.id, actual = 45),
            listOf(SubtaskEntity(4, 0, "Outline", true)), ReminderEntity(4, start - 60000, true),
            AlarmEntity(4, start, delivered = true, snooze = start + 300000L)
        )
    }

    @Test fun oneOffsAndReopenedOccurrencesNeverSpawnDuplicates() {
        val once = plan("2026-01-30", "Once")
        assertNull(once.next(0, zone))
        assertNull(once.copy(item = once.item.copy(cycle = "Daily", spawned = true)).next(0, zone))
    }

    @Test fun dailyPreservesLocalHourAndResetsSnoozeAtDstBoundary() {
        val old = plan("2026-03-07", "Daily")
        val next = old.next(old.item.due, zone)!!
        val start = at("2026-03-08")
        assertEquals(23L * 3600000, start - old.item.start)
        assertEquals(start, next.item.start)
        assertEquals(0, next.item.actual)
        assertEquals(1L, next.item.taskId)
        assertEquals(1, next.item.ordinal)
        assertEquals(start, next.alarm!!.trigger())
        assertNull(next.alarm.snooze)
        assertFalse(next.alarm.delivered)
        assertEquals(start - 60000, next.reminder!!.time)
        assertFalse(next.steps.single().done)
        assertTrue(old.steps.single().done)
    }

    @Test fun monthlyReturnsTo31stAfterFebruary() {
        val jan = plan("2028-01-31", "Monthly")
        val feb = jan.next(0, zone)!!
        assertEquals(at("2028-02-29"), feb.item.start)
        assertEquals(at("2028-03-31"), feb.next(0, zone)!!.item.start)
    }

    @Test fun skipsWeekendAndMissedDeadlines() {
        val friday = plan("2026-04-03", "Weekdays")
        assertEquals(at("2026-04-06"), friday.next(friday.item.due, zone)!!.item.start)
        assertEquals(at("2026-04-07"), friday.next(at("2026-04-06", 10), zone)!!.item.start)
    }

    @Test fun weeklyIntervalSelectedAndEmptyDays() {
        val p = plan("2026-04-03", "Weekly")
        assertEquals(at("2026-04-10"), p.next(0, zone)!!.item.start)
        val alternate = p.copy(item = p.item.copy(cycle = "Interval", interval = 2))
        assertEquals(at("2026-04-05"), alternate.next(0, zone)!!.item.start)
        val selected = p.copy(item = p.item.copy(cycle = "Selected days"))
        assertNull(selected.next(0, zone))
        val wed = selected.copy(item = selected.item.copy(weekdays = DayOfWeek.WEDNESDAY.bit()))
        assertEquals(at("2026-04-08"), wed.next(0, zone)!!.item.start)
    }

    @Test fun timeZoneChangePreservesWallTime() {
        val india = ZoneId.of("Asia/Kolkata")
        val sample = at("2026-05-06")
        assertEquals(sample.local(zone), sample.inNewZone(zone, india).local(india))
    }

    @Test fun notificationAndExactAccessAreIndependent() {
        val now = at("2026-02-10")
        assertNotNull(scheduleProblem(now + 1, now, false, true, true))
        assertNotNull(scheduleProblem(now + 1, now, true, false, true))
        assertNull(scheduleProblem(now + 1, now, true, false, false))
        assertNotNull(scheduleProblem(now + 1, now, false, true, false))
        assertNull(scheduleProblem(now + 1, now, true, true, true))
        assertNotNull(scheduleProblem(now, now, true, true, true))
    }
}

