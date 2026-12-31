package com.proboo.app.tasks

import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.*
import com.proboo.app.ui.permissions
import com.proboo.app.ui.DailyMotivation
import com.proboo.app.ui.ReminderWindow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import dagger.hilt.android.EntryPointAccessors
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
        require(android.os.Build.MODEL.contains("sdk", true) && kind in listOf("task","habit","focus","break","pair","quote","optout"))
        if (kind == "quote" || kind == "optout") {
            check(access.alerts)
            runBlocking {
                DailyMotivation.ensureDefault(ctx)
                if (kind == "optout") {
                    assertNull(DailyMotivation.setting(ctx).first())
                    DailyMotivation.schedule(ctx, ReminderWindow.MORNING, true)
                    return@runBlocking
                }
                assertEquals(ReminderWindow.MORNING, DailyMotivation.setting(ctx).first())
                val morning = java.time.ZonedDateTime.now().withHour(8).withMinute(15)
                fun count() = manager.activeNotifications.count { it.tag == DailyMotivation.CHANNEL }
                DailyMotivation.deliver(ctx, morning.withHour(5))
                assertEquals(0, count())
                DailyMotivation.deliver(ctx, morning)
                delay(1200)
                assertEquals(1, count())
                val firstPost=manager.activeNotifications.single { it.tag==DailyMotivation.CHANNEL }
                assertEquals(com.proboo.app.ui.ReadingShelf.at(morning).display,
                    firstPost.notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
                manager.cancel(DailyMotivation.CHANNEL, 12031)
                delay(800)
                DailyMotivation.deliver(ctx, morning.plusHours(1))
                delay(800)
                assertEquals(0, count())
                assertTrue(DailyMotivation.twiceDaily(ctx).first())
                val pm=morning.plusHours(12)
                DailyMotivation.deliver(ctx, pm)
                delay(1200)
                assertEquals(1,count())
                val posted=manager.activeNotifications.single { it.tag==DailyMotivation.CHANNEL }
                assertEquals(com.proboo.app.ui.ReadingShelf.at(pm).display,
                    posted.notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
                manager.cancel(DailyMotivation.CHANNEL,12031)
                delay(800)
                DailyMotivation.deliver(ctx,pm.plusMinutes(30))
                delay(800)
                assertEquals(0,count())
                DailyMotivation.schedule(ctx, null)
            }
            return
        }
        check(access.alarms && access.alerts && access.full) { "Review the emulator's alarm permissions" }
        val app = EntryPointAccessors.fromApplication(ctx, HabitEntry::class.java)
        val tasks = app.tasks()
        val db = app.database()
        val now = System.currentTimeMillis()
        // Leave room for an update in place before the notification-only lead.
        val at = if (kind == "pair") (now / 60_000L + 7L) * 60_000L else now + 35_000L
        runBlocking {
            if (kind == "focus" || kind == "break") {
                val timer = (ctx.applicationContext as com.proboo.app.ProBoo).focus
                val mode = if (kind == "focus") "Work" else "Break"
                timer.start(mode, 1, "Read a chapter", null, null, "", true)
                assertEquals(mode, db.focus().open()?.kind)
                return@runBlocking
            }
            suspend fun scheduleHabit(time: Long): Plan {
                val local = java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault())
                val date = local.toLocalDate()
                val name = "Stretch for two minutes"
                val habit = db.habits().insert(Habit(name = name, period = "Anytime"))
                val key = "$habit/$date"
                if (kind == "pair") {
                    // Persist the planner entry too, so a package update can reconstruct it.
                    db.habits().save(HabitAlert(habit, null, true, true))
                    db.habits().save(HabitPlan(habit, date.toString(), local.hour * 60 + local.minute))
                    HabitCoordinator(db, tasks).refresh()
                } else tasks.syncHabit(key, name, time, true, true)
                return checkNotNull(db.tasks().findHabit(key))
            }
            val item = if (kind == "task" || kind == "pair") {
                tasks.save(Plan(TaskOccurrenceEntity(title = "Review study notes", start = at, due = at,
                    description = "Read the summary and finish the checklist."),
                    listOf(SubtaskEntity(0,0,"Read the summary"),SubtaskEntity(0,1,"Write three questions")),
                    ReminderEntity(0,at), AlarmEntity(0,at)))
            } else scheduleHabit(at)
            if (kind == "pair") {
                val next = scheduleHabit(at + 60_000L)
                assertEquals(at + 60_000L, next.alarm?.time)
                assertNull(next.alarm?.problem)
            }
            assertNotNull(item.alarm)
            assertNull(item.alarm?.problem)
            assertEquals(at, item.alarm?.time)
        }
    }
}
