package com.proboo.app.limits

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class FreeHoursTest {
    private val monday = ZonedDateTime.parse("2026-12-28T19:00:00+05:30")
    private val r = AppLimit("video", enabled = true, openings = 5, minutes = 5, daily = 25,
        freeHours = true, start = 19 * 60, end = 21 * 60)

    @Test fun oldAllowedWindowIsPreservedUntilOptIn() {
        val old = r.copy(window = true, freeHours = false)
        assertTrue(old.meters(monday))
        assertFalse(old.freeNow(monday))
        assertEquals("Outside allowed hours", old.guard(monday.minusSeconds(1), false))
        assertNull(old.guard(monday, false))
    }

    @Test fun bypassesExhaustionCooldownAndStrictUntilEndForAllTimedModes() {
        val spent = Totals(opens = 5, used = 1_500_000, locked = true, last = monday.ms())
        for (mode in Mode.entries.filter { r.copy(mode = it).timed() }) {
            val rule = r.copy(mode = mode, cooldown = 180)
            assertNotNull(rule.quota(spent))
            assertTrue(rule.cooldownLeft(spent, monday.ms()) > 0)
            assertTrue(rule.freeNow(monday))
            assertFalse(rule.meters(monday))
            assertNull(rule.guard(monday, false))
            assertTrue(rule.meters(monday.minusSeconds(1)))
            assertTrue(rule.freeNow(monday.plusHours(2).minusSeconds(1)))
            assertFalse(rule.freeNow(monday.plusHours(2)))
            assertTrue(rule.meters(monday.plusHours(2)))
        }
    }

    @Test fun endIsRecheckedWithoutReopeningApp() {
        assertEquals(monday, r.nextBoundary(monday.minusSeconds(1)))
        assertEquals(monday.plusHours(2), r.nextBoundary(monday))
        assertEquals(monday.plusHours(2), r.nextBoundary(monday.plusMinutes(87)))
    }

    @Test fun optionalOutsideBlockAndActiveFocusRemainIndependent() {
        val exclusive = r.copy(window = true, focusBlock = true)
        assertEquals("Outside allowed hours", exclusive.guard(monday.plusHours(2), false))
        assertEquals("Focus is active", exclusive.guard(monday, true))
        assertNull(exclusive.guard(monday, false))
        assertFalse(exclusive.meters(monday))
        assertNull(r.guard(monday.plusHours(2), false))
        assertFalse(r.blockAllDay().freeHours)
        assertEquals("Scheduled block", r.blockAllDay().guard(monday, false))
    }

    @Test fun overnightAndAllDayUseLocalSelectedDays() {
        val night = r.copy(start = 22*60, end = 6*60, weekdays = 3)
        assertTrue(night.freeNow(monday.withHour(22)))
        assertTrue(night.freeNow(monday.plusDays(1).withHour(5)))
        assertTrue(night.meters(monday.plusDays(1).withHour(6)))
        assertFalse(night.freeNow(monday.plusDays(2).withHour(5)))
        assertFalse(night.meters(monday.plusDays(2).withHour(5)))
        val full = r.copy(end = r.start)
        repeat(24) { assertTrue(full.freeNow(monday.withHour(it))) }
    }

    @Test fun delayedCallbackStopsChargingAtWindowStart() {
        val start = monday.withZoneSameLocal(java.time.ZoneId.systemDefault())
        val row = AppSession(pkg = r.pkg, bucket = r.bucket(start), started = start.ms() - 298_000,
            elapsedStart = 50_000, boot = 1, budget = 1_500_000, bonus = false)
        val ended = row.finished(r, start.ms() + 7_000, row.elapsedStart + 305_000)
        assertEquals(298_000, ended.duration)
        assertEquals(1, ended.chargedOpenings)
    }
}
