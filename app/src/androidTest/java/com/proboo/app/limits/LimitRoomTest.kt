package com.proboo.app.limits

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.ProDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LimitRoomTest {
    @Test fun cardAndNotificationAgreeAfterLeavingSecondOpeningAndReset() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(ctx, ProDatabase::class.java).build()
        try {
            val dao = db.limits()
            val rule = AppLimit("test.video", enabled = true, openings = 5, minutes = 5, daily = 25)
            dao.save(rule)
            val row = AppSession(pkg = rule.pkg, bucket = "2026-12-28", started = 1_000,
                elapsedStart = 100, boot = 1, budget = 1_500_000, bonus = false)
            dao.open(row)
            val current = requireNotNull(dao.live())
            dao.update(current.copy(chargedOpenings = 2, duration = 300_000))
            val notice = rule.balance(requireNotNull(dao.total(rule.pkg, row.bucket)))
            dao.update(current.finished(rule, 309_000, 308_100))
            val card = rule.balance(dao.recent(row.bucket).first().single())
            assertEquals("2/5 openings used · Next visit 15m", notice.text)
            assertEquals(notice, card)
            assertEquals(card, rule.balance(requireNotNull(dao.total(rule.pkg, row.bucket))))
            assertTrue(dao.recent("2026-12-29").first().isEmpty())
        } finally { db.close() }
    }

    @Test fun fiveOpeningsInOneVisitStaySpentAfterReload() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(ctx, ProDatabase::class.java).build()
        try {
            val dao = db.limits()
            val r = AppLimit("test.video", enabled = true, openings = 5, minutes = 5, daily = 25)
            dao.save(r)
            val row = AppSession(pkg = r.pkg, bucket = "2026-01-01", started = 1_000,
                elapsedStart = 100, boot = 1, budget = r.allowance(Totals(), false), bonus = false)
            dao.open(row)
            for (i in 1..4) {
                val active = requireNotNull(dao.live())
                val p = active.progress(r, 100L + i * 300_000L)
                dao.update(active.copy(duration = p.spent, chargedOpenings = p.charged))
                assertEquals(i + 1, dao.total(r.pkg, row.bucket)?.opens)
            }
            dao.update(requireNotNull(dao.live()).finished(r, 1_501_000, 1_500_100))
            val total = requireNotNull(dao.total(r.pkg, row.bucket))
            assertEquals(5, total.opens)
            assertEquals(1_500_000L, total.used)
            assertNotNull(r.quota(total))
            assertNull(dao.live())
        } finally { db.close() }
    }
    @Test fun editsPreserveOpeningsAndBonusDoesNotChangeQuota() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, ProDatabase::class.java).build()
        try {
            val dao = db.limits()
            val r = AppLimit("test.social", enabled = true)
            dao.save(r)
            val seed = AppSession(pkg = r.pkg, bucket = "2026-01-01", started = 1_000,
                elapsedStart = 100, boot = 1, budget = 300_000, bonus = false)
            repeat(8) {
                val id = dao.open(seed)
                assertEquals(id, dao.live()?.id)
                dao.update(seed.copy(id = id).finished(r, 121_000, 120_100))
                assertNull(dao.live())
            }
            dao.save(r.copy(category = "Social Media"))
            dao.open(seed.copy(duration = 300_000, ended = 301_000, bonus = true))
            val totals = requireNotNull(dao.total(r.pkg, seed.bucket))
            assertEquals(8, totals.opens)
            assertEquals(960_000L, totals.used)
            assertNotNull(r.quota(totals))
            assertNull(dao.total(r.pkg, "2026-01-02"))
        } finally { db.close() }
    }
}
