package com.proboo.app.limits

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.ProDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LimitRoomTest {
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
