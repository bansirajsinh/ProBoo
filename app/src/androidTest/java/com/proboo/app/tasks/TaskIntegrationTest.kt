package com.proboo.app.tasks

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.proboo.app.data.ProDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TaskIntegrationTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: ProDatabase
    private lateinit var repo: TaskRepository

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, ProDatabase::class.java).build()
        repo = TaskRepository(db, context)
    }

    @After fun close() = db.close()

    @Test fun habitAlarmChecksInWithoutNotificationTap() {
        val at=System.currentTimeMillis()
        val habit=runBlocking { db.habits().insert(com.proboo.app.data.Habit(name="Review study plan",period="Morning")) }
        val day=java.time.LocalDate.now().toString()
        val plan=runBlocking {
            repo.save(Plan(TaskOccurrenceEntity(title="Review study plan",habitKey="$habit/$day",start=at,due=at)))
        }
        compose.setContent { com.proboo.app.ui.ProTheme("Dark") { TaskAlarmPrompt(repo) } }
        repo.ringing.value=listOf(Ring(plan.item,AlarmEntity(plan.item.id,at),at))
        compose.waitUntil(15000) {compose.onAllNodesWithText("Swipe to check in").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Review study plan").assertExists()
        compose.onNodeWithTag("alarm-swipe").performScrollTo().performClick()
        compose.onNodeWithText("Check in & stop alarm").performScrollTo().performClick()
        compose.waitUntil(15000) { repo.ringing.value.isEmpty() }
        assertTrue(runBlocking {db.tasks().habitComplete(habit,day)})
    }

    @Test fun notificationOnlyLeadPreservesMainEvenForOldRingingIntent() = runBlocking {
        val dao=db.tasks()
        val series=dao.create(TaskEntity())
        val item=TaskOccurrenceEntity(taskId=series,title="Morning")
        val id=dao.insert(item)
        val time=System.currentTimeMillis()+LEAD
        val alarm=AlarmEntity(id,time)
        dao.save(alarm)
        repo.trigger(id, time-LEAD, sound=true, before=true)
        repo.remind(id, time-LEAD, before=true)
        assertTrue(repo.ringing.value.isEmpty())
        val saved = dao.find(id)!!.alarm!!
        assertTrue(saved.beforeDelivered || saved.problem != null)
        assertFalse(saved.delivered)
        assertTrue(validTrigger(time,saved.delivered,saved.beforeDelivered,null,time,false,time))
        repo.ringing.value=listOf(Ring(item.copy(id=id),saved,time))
        repo.silence(id,at=time-LEAD)
        assertEquals(time,repo.ringing.value.single().at)
        repo.silence(id,at=time)
        assertTrue(repo.ringing.value.isEmpty())
        repo.delete(dao.find(id)!!)
        Unit
    }

    @Test fun habitLeadWithBothOptionsDoesNotStartAlarmPlayback() = runBlocking {
        val dao = db.tasks()
        val time = System.currentTimeMillis() + LEAD
        val id = dao.insert(TaskOccurrenceEntity(taskId = dao.create(TaskEntity()),
            habitKey = "42/2026-12-27", title = "Take a walk", due = time))
        dao.save(AlarmEntity(id, time))
        dao.save(ReminderEntity(id, time))
        repo.remind(id, time - LEAD, before = true)
        val after = dao.find(id)!!
        assertTrue(repo.ringing.value.isEmpty())
        assertFalse(after.alarm!!.delivered)
        assertFalse(after.reminder!!.delivered)
        assertTrue(after.alarm!!.beforeDelivered || after.alarm!!.problem != null)
        assertEquals(after.alarm!!.beforeDelivered, after.reminder!!.beforeDelivered)
        repo.delete(after)
        Unit
    }

    @Test fun crudAndSingleSuccessorOnConcurrentCompletion() = runBlocking {
        val step = SubtaskEntity(0, 0, "Outline")
        val p = repo.save(Plan(TaskOccurrenceEntity(title = "Study", cycle = "Daily",
            eligible = true, priority = 1), listOf(step)))
        val id = p.item.id
        assertTrue(db.tasks().schedules().isEmpty())
        val edited = repo.save(p.copy(item = p.item.copy(title = "Study Room")))
        repo.step(edited.steps.single())
        coroutineScope { repeat(6) { launch(Dispatchers.IO) { repo.setDone(id, true) } } }
        assertEquals(2, repo.stats.first().size)
        val previous = db.tasks().find(id)!!
        assertTrue(previous.steps.single().done)
        assertNotNull(previous.item.completed)
        repo.setDone(id, false)
        assertNull(db.tasks().find(id)!!.item.completed)
        repo.setDone(id, true)
        assertEquals(2, repo.stats.first().size)
        assertEquals(5, db.focus().history().first().single().minutes)
        val current = db.tasks().find(id)!!
        repo.delete(current)
        assertNull(db.tasks().find(id))
        repo.undo(current)
        assertEquals(current, db.tasks().find(id))
        assertEquals("Study Room", repo.stats.first().first { it.id == id }.title)
    }

    @Test fun independentAlarmAndReminderRowsCascadeWithTheirOccurrence() = runBlocking {
        val p = repo.save(Plan(TaskOccurrenceEntity(title = "Class")))
        val dao = db.tasks()
        val id = p.item.id
        dao.save(ReminderEntity(id, p.item.due))
        assertNull(dao.find(id)!!.alarm)
        dao.save(AlarmEntity(id, p.item.due))
        assertNotNull(dao.find(id)!!.alarm)
        assertNotNull(dao.find(id)!!.reminder)
        dao.delete(id)
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
            assertEquals(0, cursor.count)
        }
    }

    @Test fun oldAlarmCannotStartAfterEditCompletionOrDeletion() = runBlocking {
        // Insert directly in the isolated Room DB. No PendingIntent is scheduled.
        val dao = db.tasks()
        val group = dao.create(TaskEntity())
        val id = dao.insert(TaskOccurrenceEntity(taskId = group, title = "Practice"))
        val past = System.currentTimeMillis() - 120000L
        dao.save(AlarmEntity(id, past))
        val edited = AlarmEntity(id, past + 60000L)
        dao.save(edited)
        repo.trigger(id, past, true)
        assertEquals(edited, dao.find(id)!!.alarm)
        dao.update(dao.find(id)!!.item.copy(completed = past))
        repo.trigger(id, edited.time, true)
        assertEquals(edited, dao.find(id)!!.alarm)
        dao.delete(id)
        repo.trigger(id, edited.time, true)
        assertTrue(repo.ringing.value.isEmpty())
    }

    @Test fun createAndCheckFromTasksTab() {
        compose.setContent {
            MaterialTheme {
                TasksScreen(repo, false, {}, { _, _ -> error("Unexpected focus") }, { error("Unexpected setup") })
            }
        }
        compose.onAllNodesWithText("Add task").onFirst().performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction() and hasText("Task title")).performTextInput("Review plans")
        compose.onNodeWithText("Review plans").assertExists()
        compose.onNodeWithContentDescription("Enable reminder").performScrollTo().assertIsOn().performClick()
        compose.onNodeWithContentDescription("Enable reminder").assertIsOff()
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("Complete Review plans").fetchSemanticsNodes().isNotEmpty() }
        // A late-night default can fall tomorrow, in which case Calendar is correct.
        val savedDay = runBlocking { repo.stats.first().single().due.local().toLocalDate() }
        if (savedDay == java.time.LocalDate.now()) {
            compose.onNodeWithContentDescription("Previous day").assertDoesNotExist()
        }
        compose.onNodeWithContentDescription("Complete Review plans").performClick()
        compose.waitUntil(15000) { runBlocking { repo.stats.first().single().completed != null } }
        compose.waitForIdle()
    }

    @Test fun hiddenHabitRefreshPreservesEarlyDeliveryAndPrimarySnooze() = runBlocking {
        // Insert a row directly so no AlarmManager registration or playback is needed.
        val habits = db.habits()
        val habitId = habits.insert(com.proboo.app.data.Habit(name = "Walk", period = "Evening"))
        val day = "2026-04-04"
        val key = "$habitId/$day"
        val dao = db.tasks()
        val time = System.currentTimeMillis() - 120000L
        val id = dao.insert(TaskOccurrenceEntity(taskId = dao.create(TaskEntity()), habitKey = key,
            title = "Walk", start = time, due = time))
        dao.save(ReminderEntity(id, time, delivered = true, beforeDelivered = true))
        val alarm = AlarmEntity(id, time, beforeDelivered = true, snooze = time + 300000L)
        dao.save(alarm)
        repo.syncHabit(key, "Walk", time, remind = true, ring = true)
        assertEquals(alarm, dao.findHabit(key)!!.alarm)
        assertEquals(listOf(key), dao.existingHabitKeys())
        assertTrue(repo.plans.first().isEmpty())
        assertTrue(repo.stats.first().isEmpty())
        repo.setDone(id, true)
        assertEquals(day, habits.checkins().first().single().day)
        repo.syncHabit(key, "Walk", time, remind = true, ring = true)
        assertNull(dao.findHabit(key))
    }

    @Test fun foregroundAlarmOpensAndCompletesWithoutNotificationTap() {
        val plan = runBlocking {
            repo.save(Plan(TaskOccurrenceEntity(title = "Stretch"),
                listOf(SubtaskEntity(0, 0, "Stand up", true))))
        }
        compose.setContent { MaterialTheme { TaskAlarmPrompt(repo) } }
        compose.onNodeWithTag("alarm-swipe").assertDoesNotExist()
        // Inject a verified queue entry only. No Android alarm, vibration or sound.
        val at = System.currentTimeMillis()
        repo.ringing.value = listOf(Ring(plan.item, AlarmEntity(plan.item.id, at), at))
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("1 of 1 steps complete").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Stretch").assertExists()
        compose.onNodeWithTag("alarm-swipe").performScrollTo().performTouchInput {
            swipe(androidx.compose.ui.geometry.Offset(width * .09f, centerY),
                androidx.compose.ui.geometry.Offset(width * .96f, centerY), 500)
        }
        compose.waitUntil(5000) { repo.ringing.value.isEmpty() }
        assertNotNull(runBlocking { db.tasks().find(plan.item.id)!!.item.completed })
    }
}

