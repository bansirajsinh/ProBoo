package com.proboo.app.tasks

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import androidx.room.withTransaction
import com.proboo.app.MainActivity
import com.proboo.app.R
import com.proboo.app.data.ProDatabase
import com.proboo.app.focus.RewardTransaction
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

internal const val RING = "task.ring"
internal const val REMIND = "task.remind"
internal const val COMPLETE = "task.complete"
internal const val STOP = "task.silence"
internal const val NAP = "task.snooze"
internal const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
internal const val RING_CHANNEL = "task-alarms"
private const val NOTES = "task-reminders"

internal fun Context.taskLink() = PendingIntent.getActivity(this, 662,
    Intent(this, MainActivity::class.java).putExtra("route", "tasks")
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), FLAGS)

internal fun Context.command(action: String, id: Long, time: Long = 0): PendingIntent {
    val target = if (action == RING) RingService::class.java else TaskReceiver::class.java
    val i = Intent(this, target).setAction(action)
        .setData(Uri.parse("proboo://task/$id/$action/$time")).putExtra("id", id).putExtra("time", time)
    return if (action == RING) PendingIntent.getForegroundService(this, 0, i, FLAGS)
        else PendingIntent.getBroadcast(this, 0, i, FLAGS)
}

@Singleton
class TaskRepository @Inject constructor(
    private val db: ProDatabase, @ApplicationContext private val context: Context
) {
    private val dao = db.tasks()
    val plans = dao.observe()
    val stats: Flow<List<TaskStat>> = dao.stats()
    private val gate = Mutex()
    private val manager = requireNotNull(context.getSystemService(AlarmManager::class.java))
    private val notices = requireNotNull(context.getSystemService(NotificationManager::class.java))
    internal val ringing = MutableStateFlow<List<Plan>>(emptyList())
    internal val error = MutableStateFlow<String?>(null)

    init {
        notices.createNotificationChannels(listOf(
            NotificationChannel(NOTES, "Task reminders", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(RING_CHANNEL, "Ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // MediaPlayer controls sound and maximum duration.
                enableVibration(false)
            }
        ))
    }

    // Mutations also coordinate OS alarms, even if the calling screen disappears mid-write.
    private suspend fun <T> locked(block: suspend () -> T) =
        withContext(Dispatchers.IO + NonCancellable) { gate.withLock { block() } }

    private fun enabled(channel: String) = (Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED) && notices.areNotificationsEnabled() &&
        notices.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE
    private fun exact() = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()

    private fun cancel(p: Plan) {
        val id = p.item.id
        ringing.update { queue -> queue.filterNot { it.item.id == id } }
        p.reminder?.let { manager.cancel(context.command(REMIND, id, it.time)) }
        p.alarm?.let { manager.cancel(context.command(RING, id, it.trigger())) }
        notices.cancel("task-$id", 101)
    }

    @android.annotation.SuppressLint("ScheduleExactAlarm") // exact() checks special access before either exact call.
    private fun arm(id: Long, time: Long, alarm: Boolean): String? {
        val operation = context.command(if (alarm) RING else REMIND, id, time)
        return try {
            val precise = exact()
            val failure = scheduleProblem(time, System.currentTimeMillis(),
                enabled(if (alarm) RING_CHANNEL else NOTES), precise, alarm)
            when {
                failure != null -> manager.cancel(operation)
                alarm -> manager.setAlarmClock(AlarmManager.AlarmClockInfo(time, context.taskLink()), operation)
                precise -> manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, operation)
                else -> manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, operation)
            }
            failure ?: if (!precise) "Approximate · Android may delay delivery" else null
        } catch (_: RuntimeException) {
            "Not scheduled · check permission and device alarm limits"
        }
    }

    private suspend fun schedule(p: Plan, restoring: Boolean = false) {
        if (p.item.completed != null || p.item.archived) return
        val now = System.currentTimeMillis()
        p.reminder?.takeUnless { it.delivered }?.let {
            // Give an already dispatched alarm time to reach its receiver.
            if (!restoring || now - it.time !in 0L..59000L) {
                val problem = arm(p.item.id, it.time, false)
                if (problem != it.problem) dao.save(it.copy(problem = problem))
            }
        }
        p.alarm?.takeUnless { it.delivered }?.let {
            if (!restoring || now - it.trigger() !in 0L..59000L) {
                val problem = arm(p.item.id, it.trigger(), true)
                if (problem != it.problem) dao.save(it.copy(problem = problem))
            }
        }
    }

    private suspend fun write(p: Plan): Plan {
        val item = p.item.copy(title = p.item.title.trim(), updated = System.currentTimeMillis())
        require(item.title.isNotEmpty() && item.start <= item.due) { "Check the task name and dates" }
        val id = if (item.id == 0L) {
            dao.insert(item.copy(taskId = item.taskId.takeIf { it != 0L } ?: dao.create(TaskEntity())))
        } else {
            dao.update(item)
            dao.clearSteps(item.id)
            dao.clearAlarm(item.id)
            dao.clearReminder(item.id)
            item.id
        }
        dao.insertSteps(p.steps.mapIndexed { i, s -> s.copy(occurrence = id, step = i) })
        p.reminder?.let { dao.save(it.copy(occurrence = id)) }
        p.alarm?.let { dao.save(it.copy(occurrence = id)) }
        return checkNotNull(dao.find(id))
    }

    suspend fun save(p: Plan) = locked {
        val previous = if (p.item.id == 0L) null else checkNotNull(dao.find(p.item.id))
        check(previous == null || previous.item.updated == p.item.updated) { "Task changed. Reopen it to edit." }
        val saved = db.withTransaction { write(p) }
        previous?.let(::cancel)
        schedule(saved)
        checkNotNull(dao.find(saved.item.id))
    }

    suspend fun setDone(id: Long, done: Boolean) = locked {
        val p = dao.find(id) ?: return@locked
        if (done == (p.item.completed != null)) return@locked
        val now = System.currentTimeMillis()
        val next = if (done) p.next(now) else null
        val inserted = db.withTransaction {
            dao.update(p.item.copy(completed = now.takeIf { done }, updated = now,
                spawned = p.item.spawned || next != null))
            if (done && p.item.eligible && !p.item.archived && p.item.priority in 0..1) {
                // Stable occurrence key survives renaming and reopening. The existence
                // check and insert share Room's single writer with focus awards.
                val source = "Priority task #$id"
                val wallet = db.focus()
                val zone = ZoneId.systemDefault()
                val day = now.local(zone).toLocalDate()
                val key = day.toString()
                val room = (wallet.policy()?.dailyCap ?: 30) - wallet.earned(key)
                if (room >= 5 && !dao.hasAward(source)) {
                    wallet.book(RewardTransaction(
                        at = now, day = key, minutes = 5, source = source,
                        expiresAt = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    ))
                }
            }
            next?.let { write(it) }
        }
        cancel(p)
        if (!done) dao.find(id)?.let { schedule(it) }
        inserted?.let { schedule(it) }
    }

    suspend fun step(step: SubtaskEntity) = locked { dao.update(step.copy(done = !step.done)) }

    suspend fun delete(p: Plan) = locked {
        val current = dao.find(p.item.id) ?: return@locked
        db.withTransaction { dao.delete(current.item.id); dao.clean(current.item.taskId) }
        cancel(current)
    }

    suspend fun undo(p: Plan) = locked {
        db.withTransaction {
            dao.create(TaskEntity(p.item.taskId, p.item.updated))
            dao.insert(p.item)
            dao.insertSteps(p.steps)
            p.alarm?.let { dao.save(it) }
            p.reminder?.let { dao.save(it) }
        }
        schedule(p)
    }

    suspend fun reorder(ids: List<Long>) = locked {
        db.withTransaction { ids.forEachIndexed { index, id -> dao.move(id, index.toLong()) } }
    }

    suspend fun cancelAll() = locked {
        ringing.value = emptyList()
        dao.schedules().forEach(::cancel)
        context.stopService(Intent(context, RingService::class.java))
    }

    suspend fun restore() {
        try {
            locked {
                val newZone = ZoneId.systemDefault()
                for (p in dao.pending(newZone.id)) {
                    val oldZone = ZoneId.of(p.item.zone)
                    val local = if (oldZone == newZone) p else {
                        fun shift(ms: Long) = ms.inNewZone(oldZone, newZone)
                        val start = shift(p.item.start)
                        val adjusted = db.withTransaction {
                            write(p.copy(
                                item = p.item.copy(start = start, due = maxOf(start, shift(p.item.due)), zone = newZone.id),
                                alarm = p.alarm?.let { it.copy(time = shift(it.time)) },
                                reminder = p.reminder?.let { it.copy(time = shift(it.time)) }
                            ))
                        }
                        cancel(p)
                        adjusted
                    }
                    schedule(local, restoring = true)
                }
            }
        } catch (_: Exception) {
            error.value = "Could not restore schedules. Check device storage and reopen ProBoo."
        }
    }

    @android.annotation.SuppressLint("MissingPermission") // enabled() checks both POST_NOTIFICATIONS and channel status.
    internal suspend fun trigger(id: Long, time: Long, sound: Boolean) = locked {
        val p = dao.find(id) ?: return@locked
        if (p.item.completed != null || p.item.archived || time > System.currentTimeMillis() + 1000) return@locked
        if (sound) {
            val a = p.alarm ?: return@locked
            if (a.delivered || a.trigger() != time) return@locked
            if (!enabled(RING_CHANNEL) || !exact()) {
                dao.save(a.copy(problem = "Missed · check notification and alarm access"))
                return@locked
            }
            dao.save(a.copy(delivered = true, problem = null))
            ringing.update { queue -> queue + p }
        } else {
            val r = p.reminder ?: return@locked
            if (r.delivered || r.time != time) return@locked
            if (!enabled(NOTES)) {
                dao.save(r.copy(problem = "Missed · allow reminder notifications"))
                return@locked
            }
            val notification = Notification.Builder(context, NOTES)
                .setSmallIcon(R.drawable.ic_notification).setContentTitle(p.item.title)
                .setContentText("Task reminder · ProBoo").setContentIntent(context.taskLink())
                .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(Notification.Action.Builder(null, "Complete", context.command(COMPLETE, id, time)).build())
                .build()
            notices.notify("task-$id", 101, notification)
            dao.save(r.copy(delivered = true, problem = null))
        }
    }

    internal suspend fun silence(id: Long, minutes: Int = 0, note: String? = null) = locked {
        if (ringing.value.none { it.item.id == id }) return@locked
        ringing.update { q -> q.filterNot { it.item.id == id } }
        val p = dao.find(id) ?: return@locked
        val a = p.alarm ?: return@locked
        if (minutes == 5 || minutes == 10) {
            val snooze = System.currentTimeMillis() + minutes * 60000L
            val updated = a.copy(snooze = snooze, delivered = false, problem = null)
            dao.save(updated)
            schedule(p.copy(alarm = updated))
        } else if (note != null) dao.save(a.copy(problem = note))
    }
}

@AndroidEntryPoint
class TaskReceiver : BroadcastReceiver() {
    @Inject lateinit var repo: TaskRepository
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val id = intent.getLongExtra("id", 0)
                when (intent.action) {
                    REMIND -> repo.trigger(id, intent.getLongExtra("time", 0), false)
                    COMPLETE -> repo.setDone(id, true)
                    STOP -> repo.silence(id)
                    NAP -> repo.silence(id, 5)
                    else -> repo.restore()
                }
            } catch (_: Exception) {
                repo.error.value = "Could not update this task. Check notification access and device storage."
            } finally {
                pending.finish()
            }
        }
    }
}

