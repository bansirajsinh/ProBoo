package com.proboo.app.tasks

import org.junit.Test
import org.junit.Assert.*

class AlarmPhaseTest {
    @Test fun sharedTimestampIdentifiesTheMatchingReminderIndependently() {
        val alarm = 600_000L
        val r = ReminderEntity(1, alarm - LEAD)
        assertEquals(false, r.phaseAt(alarm - LEAD, alarm - LEAD))
        assertEquals(true, r.copy(time = alarm + LEAD).phaseAt(alarm, alarm))
        assertNull(r.copy(delivered = true).phaseAt(alarm - LEAD, alarm))
    }

    @Test fun midnightCleanupKeepsActiveAndSnoozedHabitsOnly() {
        val a = AlarmEntity(1, 1_000L)
        assertTrue(a.carryAcrossMidnight(100_000L, true))
        assertTrue(a.copy(snooze = 110_000L).carryAcrossMidnight(100_000L, false))
        assertFalse(a.copy(snooze = 110_000L, delivered = true).carryAcrossMidnight(100_000L, false))
        assertFalse(a.carryAcrossMidnight(100_000L, false))
    }
}
