package com.proboo.app.data

import android.content.Context
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.proboo.app.tasks.TaskRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ScheduledHabit(
    val habit: Habit, val date: LocalDate, val minute: Int, val alert: HabitAlert
) {
    val key get() = "${habit.id}/$date"
    fun at(zone: ZoneId) = date.atTime(minute / 60, minute % 60).atZone(zone).toInstant().toEpochMilli()
}

data class Routine(
    val habits: List<Habit> = emptyList(),
    val alerts: List<HabitAlert> = emptyList(),
    val plans: List<HabitPlan> = emptyList(),
    val checks: List<Checkin> = emptyList()
) {
    private val preferences = alerts.associateBy { it.habit }
    private val overrides = plans.associateBy { it.habit to it.day }
    private val done = checks.toSet()

    fun alert(id: Long) = preferences[id] ?: HabitAlert(id, null, false, false)
    fun checked(id: Long, day: LocalDate) = Checkin(id, day.toString()) in done
    fun override(id: Long, day: LocalDate) = overrides[id to day.toString()]
    fun minute(id: Long, day: LocalDate): Int? {
        val plan = override(id, day)
        return if (plan != null) plan.minute else alert(id).minute
    }

    fun schedule(day: LocalDate): List<ScheduledHabit> = habits.mapNotNull { h ->
        minute(h.id, day)?.let { ScheduledHabit(h, day, it, alert(h.id)) }
    }.sortedBy { it.minute }

    // Keep three days ready even if yesterday was missed. A future calendar override
    // is scheduled immediately, even when the user plans weeks ahead.
    fun pending(today: LocalDate): List<ScheduledHabit> {
        val days = (0L..2L).map { today.plusDays(it) }
        val byId = habits.associateBy { it.id }
        val forward = plans.mapNotNull { p ->
            val day = LocalDate.parse(p.day)
            val h = byId[p.habit] ?: return@mapNotNull null
            if (day <= days.last() || p.minute == null) null
            else ScheduledHabit(h, day, p.minute, alert(h.id))
        }
        return (days.flatMap(::schedule) + forward)
            .filterNot { checked(it.habit.id, it.date) }
            .sortedWith(compareBy({ it.date }, { it.minute }))
    }
}

fun HabitDao.routine(): Flow<Routine> = combine(list(), alerts(), plans(), checkins(), ::Routine)

class HabitCoordinator(private val db: ProDatabase, private val tasks: TaskRepository) {
    private val dao get() = db.habits()

    // The app, periodic work and UI can all ask to reconcile. Take a fresh snapshot
    // after acquiring this process-wide lock, never while holding a task transaction.
    private companion object { val gate = Mutex() }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        gate.withLock {
            val snapshot = dao.routine().first()
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val wanted = snapshot.pending(today).filter { it.alert.remind || it.alert.ring }
                .associateBy { it.key }
            val current = db.tasks().existingHabitKeys().toSet()
            for (key in current - wanted.keys) {
                val id = key.substringBefore('/').toLong()
                val day = LocalDate.parse(key.substringAfter('/'))
                val keepActive = day < today && snapshot.alert(id).ring && snapshot.minute(id, day) != null
                tasks.syncHabit(key, "", null, false, false, keepActive)
            }
            for ((key, item) in wanted) {
                val time = item.at(zone)
                if (time <= now) {
                    // Preserve an alarm that is currently ringing, delivered or snoozed.
                    if (key in current && db.tasks().findHabit(key)?.item?.start != time)
                        tasks.syncHabit(key, "", null, false, false)
                    continue
                }
                tasks.syncHabit(key, item.habit.name, time, item.alert.remind, item.alert.ring,
                    description = item.habit.description)
            }
        }
    }

    suspend fun save(value: Habit, minute: Int?, remind: Boolean, ring: Boolean): Boolean {
        require(value.name.isNotBlank() && (minute == null || minute in 0..1439))
        val success = db.withTransaction {
            val id = if (value.id == 0L) dao.insert(value) else {
                check(dao.exists(value.id))
                dao.update(value)
                value.id
            }
            if (id <= 0) return@withTransaction false
            dao.save(HabitAlert(id, minute, remind, ring))
            true
        }
        if (success) withContext(NonCancellable) { refresh() }
        return success
    }

    suspend fun move(id: Long, day: LocalDate, minute: Int?) {
        require(minute == null || minute in 0..1439)
        dao.save(HabitPlan(id, day.toString(), minute))
        refresh()
    }

    suspend fun reset(id: Long, day: LocalDate) {
        dao.reset(id, day.toString())
        refresh()
    }

    suspend fun mark(id: Long, day: LocalDate, completed: Boolean) {
        val check = Checkin(id, day.toString())
        if (completed) dao.tick(check) else dao.untick(check)
        refresh()
    }

    suspend fun remove(value: Habit) {
        dao.remove(value)
        refresh()
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HabitEntry {
    fun database(): ProDatabase
    fun tasks(): TaskRepository
}

class HabitWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val app = EntryPointAccessors.fromApplication(applicationContext, HabitEntry::class.java)
        HabitCoordinator(app.database(), app.tasks()).refresh()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }
}
