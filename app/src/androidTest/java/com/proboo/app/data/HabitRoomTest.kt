package com.proboo.app.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HabitRoomTest {
    @Test fun reschedulingIsScopedToOneDateAndAlarmCompletionIsIdempotent() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, ProDatabase::class.java).build()
        try {
            val dao = db.habits()
            val day = "2026-12-01"
            val id = dao.insert(Habit(name = "Practice", period = "Anytime"))
            dao.save(HabitAlert(id, 540, true, false))
            dao.save(HabitPlan(id, day, 600))
            dao.save(HabitPlan(id, day, 630))
            assertEquals(630, dao.plans().first().single().minute)
            dao.complete("$id/$day")
            dao.complete("$id/$day")
            assertEquals(listOf(Checkin(id, day)), dao.checkins().first())
            dao.reset(id, day)
            assertTrue(dao.plans().first().isEmpty())
            assertEquals(540, dao.alerts().first().single().minute)
            dao.save(HabitPlan(id, day, null))
            dao.remove(dao.list().first().single())
            dao.complete("$id/$day")
            assertTrue(dao.alerts().first().isEmpty())
            assertTrue(dao.plans().first().isEmpty())
            assertTrue(dao.checkins().first().isEmpty())
        } finally {
            db.close()
        }
    }
}
