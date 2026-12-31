package com.proboo.app.ui

import com.proboo.app.tasks.TaskStat
import com.proboo.app.widgets.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class ReleaseSixTest {
    @Test fun completeLocalMonthsAcrossWeekStarts() {
        for (year in 2024..2032) for (month in 1..12) for (start in 1..7) {
            val target=YearMonth.of(year,month)
            val days=calendarGrid(target,start)
            assertEquals(start,days.first().dayOfWeek.value)
            assertEquals(0,days.size%7)
            assertTrue(days.size in 28..42)
            assertEquals(target.lengthOfMonth(),days.count { YearMonth.from(it)==target })
            assertTrue(days.zipWithNext().all { (a,b)-> a.plusDays(1)==b })
        }
    }
    @Test fun routeIsRestrictedToRealDates() {
        assertEquals(LocalDate.of(2028,2,29),widgetDay("tasks/2028-02-29"))
        listOf(null,"tasks","tasks/2029-02-29","tasks/999999999","home/2026-12-04","tasks/2029-03-02/other").forEach {
            assertNull(widgetDay(it))
        }
    }
    @Test fun marksRespectLocalDayAndCompletion() {
        val due=Instant.parse("2026-12-31T20:30:00Z").toEpochMilli()
        val list=listOf(TaskStat(1,"A",due,null),TaskStat(2,"B",due,due))
        assertEquals(DayMark(2,1),taskMarks(list,ZoneId.of("Asia/Kolkata"))[LocalDate.of(2027,1,1)])
        assertEquals(DayMark(2,1),taskMarks(list,ZoneOffset.UTC)[LocalDate.of(2026,12,31)])
    }
    @Test fun staleHabitTapsCannotMarkTomorrow() {
        val day=LocalDate.of(2026,12,31)
        assertTrue(dayActionAllowed(day.toString(),day))
        assertFalse(dayActionAllowed(day.toString(),day.plusDays(1)))
    }
    @Test fun smallWidgetsAdaptAndLargeWidgetsShowMore() {
        assertFalse(WidgetSize(135,110).month)
        assertTrue(WidgetSize(300,310).month)
        assertTrue(WidgetSize(365,450).rows>WidgetSize(200,210).rows)
        assertEquals(1,WidgetSize(0,0).rows)
    }
    @Test fun readingsUniqueAndSourced() {
        val readings=ReadingShelf.entries
        assertTrue(readings.size >= 100)
        assertEquals(readings.size,readings.distinctBy { it.body }.size)
        assertTrue(readings.filter { it.excerpt }.all { it.source?.startsWith("https://")==true })
        assertTrue(readings.count { it.excerpt }>=28)
        assertTrue(readings.any { it.book.contains("Atomic Habits") })
        assertTrue(readings.any { it.author=="Alexander the Great" && it.book.contains("Plutarch") })
    }
    @Test fun readingRotatesAtEightAndTwentyAcrossDst() {
        for (zone in listOf("Asia/Kolkata","America/New_York","Europe/London")) {
            val start=LocalDate.of(2026,1,1).atStartOfDay(ZoneId.of(zone))
            for (i in 0L..365L) {
                val eight=start.plusDays(i).withHour(8)
                val evening=eight.withHour(20)
                assertNotEquals(ReadingShelf.at(eight.minusSeconds(1)),ReadingShelf.at(eight))
                assertEquals(ReadingShelf.at(eight),ReadingShelf.at(evening.minusSeconds(1)))
                assertEquals(evening,ReadingShelf.next(eight))
                assertEquals(eight.plusDays(1),ReadingShelf.next(evening))
                assertEquals(ReadingShelf.at(evening),ReadingShelf.at(eight.plusDays(1).minusSeconds(1)))
            }
        }
    }
    @Test fun duplicateRetryDoesNotRepeatOrSuppressSecondSlot() {
        val morning=ZonedDateTime.parse("2026-12-31T08:00:00+05:30")
        val today=morning.toLocalDate().toEpochDay()
        val am=ReadingShelf.slot(morning)
        val w=ReminderWindow.MORNING
        assertFalse(shouldDeliver(morning.minusMinutes(1),w,true,null,null))
        assertTrue(shouldDeliver(morning,w,true,null,null))
        assertFalse(shouldDeliver(morning.plusMinutes(90),w,true,today,am))
        assertFalse(shouldDeliver(morning.plusHours(6),w,true,null,null))
        assertTrue(shouldDeliver(morning.plusHours(12),w,true,today,am))
        assertFalse(shouldDeliver(morning.plusHours(12),w,false,today,am))
        assertFalse(shouldDeliver(morning.plusHours(13),w,true,today,am+1))
    }
}
