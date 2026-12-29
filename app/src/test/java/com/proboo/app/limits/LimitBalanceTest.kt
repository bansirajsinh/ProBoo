package com.proboo.app.limits

import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class LimitBalanceTest {
    private val rule = AppLimit("video", enabled = true, openings = 5, minutes = 5, daily = 25)
    private val start = ZonedDateTime.parse("2026-12-28T10:00:00+05:30")

    @Test fun fiveByFiveDistinguishesLiveTimeFromNextVisit() {
        val row = AppSession(pkg = rule.pkg, bucket = rule.bucket(start), started = start.ms(),
            elapsedStart = 100, boot = 1, budget = 1_500_000L, bonus = false)
        for (i in 0..5) {
            val p = row.progress(rule, 100L + i * 300_000L)
            val used = minOf(i + 1, 5)
            val summary = rule.balance(Totals(opens = p.charged, used = p.spent))
            assertEquals((5 - i) * 300_000L, p.remaining)
            assertEquals((5 - used) * 300_000L, summary.next)
            assertEquals("$used/5 openings used · Next visit ${span(summary.next)}", summary.text)
            assertEquals(used == 5, summary.reason != null)
        }
    }

    @Test fun leavingEarlyAndReopeningNeverRefundsPartialOpenings() {
        val after = Totals(opens = 2, used = 306_000)
        assertEquals("2/5 openings used · Next visit 15m", rule.balance(after).text)
        assertEquals(0.4f, rule.progressFraction(after), 0.0001f)
        assertEquals("3/5 openings used · Next visit 10m", rule.balance(after.copy(opens = 3)).text)
        assertEquals(300_000L, rule.copy(continuous = false).balance(after).next)
        assertEquals(300_000L, rule.copy(cooldown = 1).balance(after).next)
    }

    @Test fun sameEarlierCapControlsDisplayAndAdmission() {
        val cap = rule.copy(daily = 7)
        val now = Totals(opens = 2, used = 306_000)
        assertEquals("2/5 openings used · Next visit 1m 54s", cap.balance(now).text)
        assertEquals(306f / 420f, cap.progressFraction(now), 0.0001f)
        val done = now.copy(used = 420_000)
        assertEquals(0L, cap.balance(done).next)
        assertEquals(1f, cap.progressFraction(done), 0f)
        assertEquals(900_000L, cap.copy(mode = Mode.SESSION).balance(done).next)
        assertEquals("7m used · 0s left", cap.copy(mode = Mode.DURATION).balance(done).text)
    }

    @Test fun strictLockAndReducedCountNeverAdvertiseAnotherVisit() {
        val done = Totals(opens = 1, used = 300_000, locked = true)
        for (r in listOf(rule.copy(mode = Mode.STRICT), rule.copy(strict = true),
            rule.copy(mode = Mode.SESSION, openings = 1, continuous = false))) {
            assertEquals(0L, r.balance(done).next)
            assertEquals(1f, r.progressFraction(done), 0f)
            assertNotNull(r.balance(done).reason)
        }
    }

    @Test fun cooldownIsExactToTheLastSecond() {
        val r = rule.copy(cooldown = 1)
        val t = Totals(opens = 1, last = start.ms() + 59_500L)
        assertEquals("1s", span(r.cooldownLeft(t, start.ms() + 119_499L)))
        assertEquals(0L, r.cooldownLeft(t, start.ms() + 119_500L))
    }

    @Test fun focusAndScheduleUseTheEnforcementReason() {
        val schedule = rule.copy(mode = Mode.SCHEDULE)
        assertEquals("Scheduled block", schedule.guard(start, false))
        assertNull(schedule.guard(start.withHour(17), false))
        assertEquals("Outside allowed hours", rule.copy(window = true).guard(start.withHour(17), false))
        assertEquals("Focus is active", rule.copy(mode = Mode.FOCUS).guard(start, true))
        assertNull(rule.copy(mode = Mode.FOCUS).guard(start, false))
    }

    @Test fun nextVisitMatchesActualAdmissionAcrossModesAndEdits() {
        for (mode in Mode.entries) for (roll in listOf(true, false)) {
            val r = rule.copy(mode = mode, continuous = roll, daily = 13)
            if (!r.timed()) continue
            for (n in 0..6) for (ms in listOf(0L, 12_345L, 779_999L, 780_000L, 900_000L)) {
                val t = Totals(opens = n, used = ms)
                val b = r.balance(t)
                assertEquals(r.quota(t), b.reason)
                assertEquals(if (r.quota(t) == null) r.allowance(t, false) else 0L, b.next)
                assertTrue(r.progressFraction(t) in 0f..1f)
            }
        }
    }
}
