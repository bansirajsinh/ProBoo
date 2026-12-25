package com.proboo.app.limits

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class LimitRulesTest {
    private val start = ZonedDateTime.parse("2026-01-19T12:00:00+05:30[Asia/Kolkata]")
    private val app = AppLimit("com.instagram.android", enabled = true)
    private fun row(r: AppLimit = app, sum: Totals = Totals(), bonus: Boolean = false) =
        AppSession(pkg = r.pkg, bucket = r.bucket(start), started = start.ms(),
            elapsedStart = 100L, boot = 1, budget = r.allowance(sum, bonus), bonus = bonus)

    @Test fun eightShortOpeningsThenBlockNinth() {
        var totals = Totals()
        repeat(8) {
            assertNull(app.quota(totals))
            val session = row(sum = totals)
            val done = session.finished(app, start.ms() + 120_000, 120_100)
            assertEquals(120_000L, done.duration)
            assertEquals(300_000L, session.budget)
            totals = totals.copy(opens = totals.opens + 1, used = totals.used + done.duration)
        }
        assertEquals("All 8 openings used", app.quota(totals))
        assertEquals(16 * 60_000L, totals.used)
    }

    @Test fun visitTimeoutAndShortLeaveUseMonotonicTime() {
        assertEquals(120_000L, row().finished(app, start.ms() - 86_400_000, 120_100).duration)
        val done = row().finished(app, start.ms() + 500, 300_101)
        assertEquals(300_000L, done.duration)
        assertFalse(done.locked)
    }

    @Test fun strictFirstTimeoutPersistsLock() {
        val r = app.copy(mode = Mode.STRICT)
        assertFalse(row(r).finished(r, start.ms(), 300_099).locked)
        assertTrue(row(r).finished(r, start.ms(), 300_100).locked)
        assertNotNull(r.quota(Totals(opens = 1, used = 300_000L, locked = true)))
        assertFalse(r.bonusAllowed())
        assertFalse(app.copy(strict = true).bonusAllowed())
    }

    @Test fun dailyOnlyIgnoresOpeningsAndCombinedHonorsEarliestLimit() {
        val nearly = Totals(opens = 100, used = 39 * 60_000L)
        val duration = app.copy(mode = Mode.DURATION)
        assertNull(duration.quota(nearly))
        assertEquals(60_000L, duration.allowance(nearly, false))
        assertEquals(60_000L, app.allowance(nearly.copy(opens = 1), false))
        assertNotNull(duration.quota(nearly.copy(used = 40 * 60_000L)))
    }

    @Test fun bonusIsBoundedSeparatelyAndDoesNotUnlock() {
        val used = Totals(opens = 8, used = 40 * 60_000L)
        assertNotNull(app.quota(used))
        assertEquals(0L, app.allowance(used, false))
        assertEquals(300_000L, row(sum = used, bonus = true).finished(app, start.ms(), 900_000L).duration)
        assertNotNull(app.quota(used))
    }

    @Test fun midnightAndCustomResetUseLocalCalendarBoundaries() {
        val midnight = start.toLocalDate().plusDays(1).atStartOfDay(start.zone)
        assertEquals(midnight, app.nextReset(start))
        assertNotEquals(app.bucket(midnight.minusNanos(1)), app.bucket(midnight))
        val r = app.copy(reset = 4 * 60)
        assertEquals(r.bucket(start), r.bucket(midnight))
        assertNotEquals(r.bucket(midnight), r.bucket(midnight.plusHours(4)))
        val dst = ZonedDateTime.parse("2026-03-08T00:00:00-05:00[America/New_York]")
        assertEquals(23 * 3_600_000L, app.nextReset(dst).ms() - dst.ms())
    }

    @Test fun scheduledOvernightAndWeekdaysAreHalfOpen() {
        val r = app.copy(mode = Mode.SCHEDULE, start = 22 * 60, end = 6 * 60, weekdays = 1)
        assertFalse(r.outside(start.withHour(21)))
        assertTrue(r.outside(start.withHour(22)))
        assertTrue(r.outside(start.withHour(5)))
        assertFalse(r.outside(start.withHour(6)))
        assertNull(r.guard(start.plusDays(1).withHour(22), false))
        assertNotNull(r.guard(start.withHour(22), false))
        assertEquals(start.withHour(22), r.nextBoundary(start))
    }

    @Test fun essentialAlwaysAllowedAndFocusOnlyDuringFocus() {
        val r = app.copy(mode = Mode.FOCUS)
        assertNull(r.guard(start, false))
        assertNotNull(r.guard(start, true))
        assertNull(r.copy(category = "Essential").guard(start, true))
    }

    @Test fun cooldownCannotExceedSettingWhenClockChanges() {
        val r = app.copy(cooldown = 3)
        val totals = Totals(last = start.ms())
        assertEquals(180_000L, r.cooldownLeft(totals, start.minusHours(1).ms()))
        assertEquals(60_000L, r.cooldownLeft(totals, start.plusMinutes(2).ms()))
        assertEquals(0L, r.cooldownLeft(totals, start.plusMinutes(3).ms()))
    }
}
