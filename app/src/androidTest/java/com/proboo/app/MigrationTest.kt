package com.proboo.app

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.ProDatabase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MigrationTest {
    @get:Rule val helper=MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),ProDatabase::class.java)
    @Test fun preservesSeriesAndAddsHabits() {
        helper.createDatabase("migration-test",1).apply {
            execSQL("INSERT INTO tasks (taskId,created) VALUES(1,123)")
            close()
        }
        helper.runMigrationsAndValidate("migration-test",3,true).apply {
            query("SELECT created FROM tasks WHERE taskId=1").use { assertTrue(it.moveToFirst());assertEquals(123L,it.getLong(0)) }
            execSQL("INSERT INTO habits(id,name,period) VALUES(1,'Test','Morning')")
            query("PRAGMA integrity_check").use {assertTrue(it.moveToFirst());assertEquals("ok",it.getString(0))}
            close()
        }
    }
}
