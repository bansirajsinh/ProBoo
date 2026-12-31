package com.proboo.app

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.ProDatabase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MigrationTest {
    @Test fun existingHabitsSurviveAddingNotes() {
        helper.createDatabase("notes-upgrade",6).apply {
            execSQL("INSERT INTO habits(id,name,period,description) VALUES(2,'Study','Morning','Chapter 4')")
            execSQL("INSERT INTO checkins(habit,day) VALUES(2,'2026-12-31')")
            close()
        }
        helper.runMigrationsAndValidate("notes-upgrade",7,true).apply {
            query("SELECT name,day FROM habits JOIN checkins ON habits.id=checkins.habit").use {
                assertTrue(it.moveToFirst())
                assertEquals("Study",it.getString(0))
                assertEquals("2026-12-31",it.getString(1))
            }
            query("SELECT COUNT(*) FROM notes").use { assertTrue(it.moveToFirst()); assertEquals(0,it.getInt(0)) }
            close()
        }
    }

    @Test fun versionFiveAllowedHoursAndExhaustedCountsSurviveFreeHoursUpgrade() {
        helper.createDatabase("free-hours-upgrade",5).apply {
            execSQL("INSERT INTO app_limits VALUES('video','Entertainment',1,'COMBINED',5,5,25,0,30,0,127,1,540,1020,1,0,0,1)")
            execSQL("INSERT INTO app_sessions VALUES(1,'video','2026-12-28',100,100,1,1500000,0,1500000,1500100,0,5)")
            close()
        }
        helper.runMigrationsAndValidate("free-hours-upgrade",6,true).apply {
            query("SELECT `window`, start, end, freeHours, continuous, duration, chargedOpenings FROM app_limits JOIN app_sessions USING(pkg)").use {
                assertTrue(it.moveToFirst())
                assertEquals(listOf(1,540,1020,0,1,1500000,5), (0..6).map(it::getInt))
            }
            close()
        }
    }
    @Test fun existingOpeningCountsAndFiveMinuteLimitsSurviveUpgrade() {
        helper.createDatabase("limit-progress-test",4).apply {
            execSQL("INSERT INTO app_limits VALUES('video','Entertainment',1,'COMBINED',5,5,25,0,30,0,127,0,540,1020,1,0,0)")
            execSQL("INSERT INTO app_sessions VALUES(1,'video','2026-12-28',100,100,1,300000,0,120000,120100,0)")
            close()
        }
        helper.runMigrationsAndValidate("limit-progress-test",5,true).apply {
            query("SELECT openings,minutes,daily,continuous,duration,chargedOpenings FROM app_limits JOIN app_sessions USING(pkg)").use {
                assertTrue(it.moveToFirst())
                assertEquals(listOf(5,5,25,1,120000,1), (0..5).map(it::getInt))
            }
            close()
        }
    }
    @get:Rule val helper=MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),ProDatabase::class.java)
    @Test fun preservesSeriesAndAddsHabits() {
        helper.createDatabase("migration-test",1).apply {
            execSQL("INSERT INTO tasks (taskId,created) VALUES(1,123)")
            close()
        }
        helper.runMigrationsAndValidate("migration-test",4,true).apply {
            query("SELECT created FROM tasks WHERE taskId=1").use { assertTrue(it.moveToFirst());assertEquals(123L,it.getLong(0)) }
            execSQL("INSERT INTO habits(id,name,period) VALUES(1,'Test','Morning')")
            query("PRAGMA integrity_check").use {assertTrue(it.moveToFirst());assertEquals("ok",it.getString(0))}
            close()
        }
    }

    @Test fun existingHabitsKeepTheirHistoryAndAlerts() {
        helper.createDatabase("habit-description-test",3).apply {
            execSQL("INSERT INTO habits(id,name,period) VALUES(5,'Reflect','Evening')")
            execSQL("INSERT INTO habit_alerts(habit,minute,remind,ring) VALUES(5,1290,1,0)")
            execSQL("INSERT INTO checkins(habit,day) VALUES(5,'2026-12-27')")
            close()
        }
        helper.runMigrationsAndValidate("habit-description-test",4,true).apply {
            query("SELECT name,description,minute,day FROM habits h JOIN habit_alerts a ON a.habit=h.id JOIN checkins c ON c.habit=h.id").use {
                assertTrue(it.moveToFirst())
                assertEquals("Reflect", it.getString(0))
                assertEquals("", it.getString(1))
                assertEquals(1290, it.getInt(2))
                assertEquals("2026-12-27", it.getString(3))
            }
            close()
        }
    }
}
