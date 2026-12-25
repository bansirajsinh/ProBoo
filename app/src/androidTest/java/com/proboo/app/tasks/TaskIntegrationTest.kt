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
        compose.onNode(hasSetTextAction() and hasText("Task title")).performTextInput("Review plans")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("Complete Review plans").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Complete Review plans").performClick()
        compose.waitUntil(5000) { runBlocking { repo.stats.first().single().completed != null } }
    }
}

