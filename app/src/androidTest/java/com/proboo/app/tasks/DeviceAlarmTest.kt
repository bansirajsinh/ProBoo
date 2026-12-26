package com.proboo.app.tasks

import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.*
import com.proboo.app.ui.permissions
import dagger.hilt.android.EntryPointAccessors
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Manual companion to the isolated tests. Only an explicit argument on an
 * emulator creates a real test record and a scheduled alarm. */
class DeviceAlarmTest {
    @Test fun verifyAlarmAccessAndOptionallyScheduleProbe() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val access = ctx.permissions()
        val manager = ctx.getSystemService(android.app.NotificationManager::class.java)
        assertEquals(manager.areNotificationsEnabled(), access.alerts)
        if (android.os.Build.VERSION.SDK_INT >= 34) assertEquals(manager.canUseFullScreenIntent(), access.full)
        val kind = InstrumentationRegistry.getArguments().getString("alarmProbe") ?: return
        require(android.os.Build.MODEL.contains("sdk", true) && kind in listOf("task","habit","focus","break"))
        check(access.alarms && access.alerts && access.full) { "Review the emulator's alarm permissions" }
        val app = EntryPointAccessors.fromApplication(ctx, HabitEntry::class.java)
        val tasks = app.tasks()
        val db = app.database()
        val now = System.currentTimeMillis()
        val at = now + 35000L
        runBlocking {
            if (kind == "focus" || kind == "break") {
                val timer = (ctx.applicationContext as com.proboo.app.ProBoo).focus
                val mode = if (kind == "focus") "Work" else "Break"
                timer.start(mode, 1, "Read a chapter", null, null, "", true)
                assertEquals(mode, db.focus().open()?.kind)
                return@runBlocking
            }
            val item = if (kind == "task") {
                tasks.save(Plan(TaskOccurrenceEntity(title = "Review study notes", start = at, due = at,
                    description = "Read the summary and finish the checklist."),
                    listOf(SubtaskEntity(0,0,"Read the summary"),SubtaskEntity(0,1,"Write three questions")),
                    ReminderEntity(0,at), AlarmEntity(0,at)))
            } else {
                val date = ZonedDateTime.now().plusSeconds(35).toLocalDate()
                val habit = db.habits().insert(Habit(name = "Stretch · ${now%10000}", period = "Morning"))
                val key = "$habit/$date"
                tasks.syncHabit(key, "Stretch for two minutes", at, true, true)
                checkNotNull(db.tasks().findHabit(key))
            }
            assertNotNull(item.alarm)
            assertNull(item.alarm?.problem)
            assertEquals(at, item.alarm?.time)
        }
    }
}
