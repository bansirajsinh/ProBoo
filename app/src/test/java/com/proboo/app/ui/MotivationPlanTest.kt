package com.proboo.app.ui

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class MotivationPlanTest {
    private val hour = 3_600_000L

    @Test fun sixHoursPerRecordedDayProjectsFifteenOfSixtyYears() {
        assertEquals(15.0, MotivationPlan.years(6L * hour * 7, 7)!!, 0.001)
        assertEquals(17.5, MotivationPlan.years(7L * hour, 1)!!, 0.001)
        assertEquals(60.0, MotivationPlan.years(25L * hour, 1)!!, 0.001)
    }

    @Test fun noProjectionForMissingOrInvalidRecords() {
        assertNull(MotivationPlan.years(hour, 0))
        assertNull(MotivationPlan.years(0L, 1))
        assertNull(MotivationPlan.years(-hour, 1))
    }

    @Test fun localDayChoosesSameQuoteAcrossScreensAndChangesTomorrow() {
        val today = LocalDate.of(2026, 12, 31)
        assertEquals(MotivationPlan.quote(today), MotivationPlan.quote(today))
        assertNotEquals(MotivationPlan.quote(today), MotivationPlan.quote(today.plusDays(1)))
        assertTrue(MotivationPlan.quote(LocalDate.of(1969, 12, 31)).isNotEmpty())
    }

    @Test fun windowsExcludeQuietHoursAndStartAtLocalClockTime() {
        val morning = ReminderWindow.MORNING
        val midnight = LocalDate.of(2026, 1, 5).atStartOfDay(ZoneId.of("Asia/Kolkata"))
        for (hourOfDay in 0L..23L) {
            assertEquals(if (hourOfDay in 8L..20L) 1 else 0,
                ReminderWindow.entries.count { it.includes(midnight.plusHours(hourOfDay)) })
        }
        assertEquals(8 * hour, morning.delay(midnight))
        assertEquals(0L, morning.delay(midnight.plusHours(11)))
        assertEquals(20 * hour, morning.delay(midnight.plusHours(12)))
    }

    @Test fun localWindowRespectsDaylightSavingBoundary() {
        val now = ZonedDateTime.of(2026, 3, 8, 0, 0, 0, 0, ZoneId.of("America/New_York"))
        assertEquals(7 * hour, ReminderWindow.MORNING.delay(now))
    }
}
