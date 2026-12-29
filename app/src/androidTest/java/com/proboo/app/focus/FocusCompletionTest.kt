package com.proboo.app.focus

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.History
import com.proboo.app.data.ProDatabase
import com.proboo.app.limits.LimitRepository
import com.proboo.app.tasks.TaskRepository
import com.proboo.app.ui.MainModel
import com.proboo.app.ui.ProTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusCompletionTest {
    @get:Rule val ui = createComposeRule()

    @Test fun workDeadlineShowsReviewAndSavesCompletion() = exercise("Work", "Focus complete")

    @Test fun breakDeadlineShowsReviewAndSavesCompletion() = exercise("Break", "Break complete")

    private fun exercise(kind: String, title: String) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "timer_test_" + SystemClock.elapsedRealtimeNanos()
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                app.getSharedPreferences(if (name == "focus_alerts") prefsName else name, mode)
        }
        val db = Room.inMemoryDatabaseBuilder(app, ProDatabase::class.java).build()
        val repo = FocusRepository(db, context)
        val model = MainModel(app, History(db, app), TaskRepository(db, app), LimitRepository(db, app), repo, db)
        val attached = mutableStateOf(true)
        try {
            ui.setContent {
                ProTheme("Dark") { if (attached.value) FocusCompletion(model) }
            }
            ui.waitForIdle()
            val timer = runBlocking {
                repo.start(kind, 1, "Practice session", null, null, "", false)
                val active = checkNotNull(db.focus().open())
                assertEquals("ACTIVE", active.status)
                assertNotNull(active.since)
                assertEquals(kind == "Work", repo.focusing())

                // Advance only the persisted segment. Both the deadline and its
                // reconciliation run in production code, without a minute-long sleep.
                db.focus().update(active.copy(elapsed = 59_000L, since = SystemClock.elapsedRealtime() - 1_500L))
                val callbacks = List(2) { CompletableDeferred<Unit>() }
                callbacks.forEach { signal -> repo.restore { signal.complete(Unit) } }
                withTimeout(20_000L) { callbacks.awaitAll() }
                val review = checkNotNull(db.focus().open())
                assertEquals(active.id, review.id)
                assertEquals("REVIEW", review.status)
                assertEquals(60_000L, review.elapsed)
                assertNull(review.since)
                assertNull(review.finished)
                assertFalse(repo.focusing())
                review
            }
            ui.waitUntil(20_000L) { ui.onAllNodesWithText(title).fetchSemanticsNodes().size == 1 }
            ui.onNodeWithText(title).assertIsDisplayed()
            if (kind == "Work") ui.onNodeWithText("Practice session").assertExists()
            val slider = ui.onNodeWithTag("alarm-swipe").performScrollTo().assertIsDisplayed()
            if (kind == "Work") {
                slider.performTouchInput {
                    swipe(Offset(width * .09f, centerY), Offset(width * .96f, centerY), 500)
                }
            } else {
                slider.performClick()
                ui.onNodeWithText("Mark complete").performScrollTo().assertIsDisplayed().performClick()
            }
            runBlocking {
                val finished = withTimeout(20_000L) {
                    repo.sessions.first { rows -> rows.singleOrNull()?.status == "DONE" }.single()
                }
                assertEquals(timer.id, finished.id)
                assertNotNull(finished.finished)
                assertEquals(timer.target, finished.elapsed)
                assertNull(db.focus().open())
                assertTrue(repo.transactions.first().isEmpty())
            }
            ui.waitUntil(20_000L) { ui.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty() }
        } finally {
            ui.runOnIdle { attached.value = false }
            ui.waitForIdle()
            model.viewModelScope.cancel()
            runBlocking { repo.cancelAll() }
            db.close()
            app.deleteSharedPreferences(prefsName)
        }
    }
}
