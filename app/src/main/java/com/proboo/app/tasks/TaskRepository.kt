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
internal const val EARLY_NOTES = "advance-reminders"

internal fun Context.taskLink(habit: Boolean = false) = PendingIntent.getActivity(this, if (habit) 663 else 662,
    Intent(this, MainActivity::class.java).putExtra("route", if (habit) "habits" else "tasks")
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), FLAGS)

internal fun Context.command(action: String, id: Long, time: Long = 0, before: Boolean = false): PendingIntent {
    val target = if (action == RING) RingService::class.java else TaskReceiver::class.java
    val phase = if (before) "/early" else ""
    val i = Intent(this, target).setAction(action)
        .setData(Uri.parse("proboo://task/$id/$action/$time$phase")).putExtra("id", id).putExtra("time", time)
        .putExtra("before", before)
    return if (action == RING) PendingIntent.getForegroundService(this, 0, i, FLAGS)
        else PendingIntent.getBroadcast(this, 0, i, FLAGS)
}

internal data class Ring(val item: TaskOccurrenceEntity, val alarm: AlarmEntity, val at: Long)

@Singleton
class TaskRepository @Inject constructor(
    private val db: ProDatabase, @param:ApplicationContext private val context: Context
) {
    private val dao = db.tasks()
    val plans = dao.observe()
    val stats: Flow<List<TaskStat>> = dao.stats()
    private val gate = Mutex()
    private val manager = requireNotNull(context.getSystemService(AlarmManager::class.java))
    private val notices = requireNotNull(context.getSystemService(NotificationManager::class.java))
    internal val ringing = MutableStateFlow<List<Ring>>(emptyList())
    internal val snoozeFailure = MutableStateFlow<Pair<Long, String>?>(null)
    internal val error = MutableStateFlow<String?>(null)

    init {
        notices.createNotificationChannels(listOf(
            NotificationChannel(NOTES, "Task reminders", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(EARLY_NOTES, "5-minute reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            },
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
        p.reminder?.let {
            manager.cancel(context.command(REMIND, id, it.time))
            manager.cancel(context.command(REMIND, id, it.time - LEAD, true))
        }
        p.alarm?.let {
            manager.cancel(context.command(RING, id, it.trigger()))
            manager.cancel(context.command(RING, id, it.time - LEAD, true))
            manager.cancel(context.command(REMIND, id, it.time - LEAD, true))
        }
        notices.cancel("task-$id", 101)
    }

    @android.annotation.SuppressLint("ScheduleExactAlarm") // exact() checks special access before either exact call.
    private fun arm(item: TaskOccurrenceEntity, time: Long, alarm: Boolean, before: Boolean): String? {
        check(!alarm || !before)
        val operation = context.command(if (alarm) RING else REMIND, item.id, time, before)
        return try {
            val precise = exact()
            val failure = scheduleProblem(time, System.currentTimeMillis(),
                if (alarm) enabled(RING_CHANNEL) else enabled(NOTES) && (!before || enabled(EARLY_NOTES)),
                precise, alarm)
            when {
                failure != null -> manager.cancel(operation)
                alarm -> manager.setAlarmClock(AlarmManager.AlarmClockInfo(time,
                    context.taskLink(item.habitKey != null)), operation)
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
        val armed = mutableSetOf<Long>()
        fun slot(time: Long, alarm: Boolean, before: Boolean): String? {
            if (!alarm && time in armed) {
                // Remove any previously independent reminder for the same instant.
                manager.cancel(context.command(REMIND, p.item.id, time, before))
                return null
            }
            val problem = arm(p.item, time, alarm, before)
            if (alarm && problem == null) armed.add(time)
            return problem
        }
        fun pair(time: Long, alarm: Boolean, lead: Boolean): String? {
            // Preserve the primary deadline first if the device has an alarm quota.
            val main = slot(time, alarm, before = false)
            if (lead && time - LEAD > now) {
                // Both options share a single broadcast for the advance notice.
                val early = slot(time - LEAD, alarm = false, before = true)
                if (main == null && early != null) return "5-minute alert · $early"
            }
            return main
        }
        p.alarm?.takeUnless { it.delivered }?.let {
            // Remove the old early foreground-service intent when upgrading.
            manager.cancel(context.command(RING, p.item.id, it.time - LEAD, true))
            if (!restoring || now - it.trigger() !in 0L..59000L) {
                val problem = pair(it.trigger(), true, !it.beforeDelivered && it.snooze == null)
                if (problem != it.problem) dao.save(it.copy(problem = problem))
            }
        }
        p.reminder?.takeUnless { it.delivered }?.let {
            // Give an already dispatched alarm time to reach its receiver.
            if (!restoring || now - it.time !in 0L..59000L) {
                val problem = pair(it.time, false, !it.beforeDelivered)
                if (problem != it.problem) dao.save(it.copy(problem = problem))
            }
        }
    }

    /** One hidden occurrence per habit/date. Calendar overrides and retries share the same key. */
    suspend fun syncHabit(key: String, title: String, time: Long?, remind: Boolean, ring: Boolean,
                          keepActive: Boolean = false, description: String = ""): Unit = locked {
        val old = dao.findHabit(key)
        // A refresh snapshot can predate a check-in from a ringing alarm.
        val habit = key.substringBefore('/').toLong()
        val pending = db.habits().exists(habit) && !dao.habitComplete(habit, key.substringAfter('/'))
        if (keepActive && pending && old != null && old.alarm?.carryAcrossMidnight(
                System.currentTimeMillis(), ringing.value.any { it.item.id == old.item.id }) == true) return@locked
        if (time == null || (!remind && !ring) || !pending) {
            if (old != null) {
                db.withTransaction { dao.delete(old.item.id); dao.clean(old.item.taskId) }
                cancel(old)
            }
            return@locked
        }
        val same = old?.item?.due == time
        if (same && old.item.title == title.trim() && old.item.description == description &&
            (old.reminder != null) == remind && (old.alarm != null) == ring) return@locked
        val id = old?.item?.id ?: 0
        val plan = Plan(
            TaskOccurrenceEntity(id = id, taskId = old?.item?.taskId ?: 0, title = title.trim(),
                category = "Habit", description = description, start = time, due = time, habitKey = key),
            reminder = if (remind) old?.reminder?.takeIf { same } ?: ReminderEntity(id, time) else null,
            alarm = if (ring) old?.alarm?.takeIf { same } ?: AlarmEntity(id, time) else null
        )
        val saved = db.withTransaction { write(plan) }
        old?.let(::cancel)
        schedule(saved)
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
        // Alarms may have fired or been snoozed while this editor was open.
        val merged = if (previous == null) p else p.copy(
            reminder = p.reminder?.let { draft -> previous.reminder?.takeIf { it.time == draft.time } ?: draft },
            alarm = p.alarm?.let { draft ->
                previous.alarm?.takeIf { it.time == draft.time }?.copy(
                    vibrate = draft.vibrate, maxMinutes = draft.maxMinutes
                ) ?: draft
            }
        )
        val saved = db.withTransaction { write(merged) }
        previous?.let(::cancel)
        schedule(saved)
        checkNotNull(dao.find(saved.item.id))
    }

    suspend fun setDone(id: Long, done: Boolean, expectedAt: Long? = null, widgetDue: Long? = null) = locked {
        val p = dao.find(id) ?: return@locked
        if (widgetDue != null && (p.item.habitKey != null || p.item.archived || p.item.due != widgetDue)) return@locked
        if (done == (p.item.completed != null)) return@locked
        if (expectedAt != null && ringing.value.none { it.item.id == id && it.at == expectedAt } &&
            p.reminder?.let { (it.delivered && it.time == expectedAt) ||
                (it.beforeDelivered && it.time - LEAD == expectedAt) } != true &&
            p.alarm?.let { it.beforeDelivered && !it.delivered && it.snooze == null &&
                it.time - LEAD == expectedAt && System.currentTimeMillis() < it.time } != true) return@locked
        val habit = p.item.habitKey
        if (habit != null) {
            if (done) {
                db.withTransaction {
                    db.habits().complete(habit)
                    dao.delete(id)
                    dao.clean(p.item.taskId)
                }
                cancel(p)
            }
            return@locked
        }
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
    internal fun checklist(id: Long) = dao.checklist(id)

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
    internal suspend fun trigger(id: Long, time: Long, sound: Boolean, before: Boolean = false) = locked {
        val p = dao.find(id) ?: return@locked
        if (p.item.completed != null || p.item.archived) return@locked
        val now = System.currentTimeMillis()
        // Even a stale early service intent from a previous APK is notification-only.
        val mainAlarm = sound && !before
        if (mainAlarm) {
            val a = p.alarm ?: return@locked
            if (!validTrigger(a.time, a.delivered, a.beforeDelivered, a.snooze, time, false, now)) return@locked
            if (!enabled(RING_CHANNEL) || !exact()) {
                dao.save(a.copy(problem = "Missed · check notification and alarm access"))
            } else {
                dao.save(a.copy(delivered = true, problem = null))
                notices.cancel("task-$id", 101)
                val ring = Ring(p.item, a, time)
                ringing.update { queue -> queue.filterNot { it.item.id == id } + ring }
            }
        }

        // One notification can acknowledge both an alarm lead and a reminder.
        // Re-read the saved time and receipts before accepting either broadcast.
        val advance = p.alarm?.takeIf {
            validTrigger(it.time, it.delivered, it.beforeDelivered, it.snooze, time, true, now)
        }
        val reminder = p.reminder
        val phase = reminder?.phaseAt(time, now)
        if (!mainAlarm && phase != before && !(before && advance != null)) return@locked
        if (advance == null && phase == null) return@locked
        val early = phase ?: true
        val coveredByAlarm = ringing.value.any { it.item.id == id && it.at == time }
        if (!coveredByAlarm) {
            if (!enabled(NOTES) || (early && !enabled(EARLY_NOTES))) {
                val problem = "Missed · allow reminder notifications"
                if (advance != null) dao.save(advance.copy(problem = problem))
                if (phase != null) dao.save(reminder.copy(problem = problem))
                return@locked
            }
            val noun = if (p.item.habitKey == null) "Task" else "Habit"
            val notification = Notification.Builder(context, if (early) EARLY_NOTES else NOTES)
                .setSmallIcon(R.drawable.ic_notification).setContentTitle(p.item.title)
                .setContentText(if (early) "$noun in 5 minutes" else "$noun reminder · Now")
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(context.taskLink(p.item.habitKey != null))
                .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(Notification.Action.Builder(null, "Complete", context.command(COMPLETE, id, time)).build())
            if (early) notification.setTimeoutAfter((time + LEAD - now).coerceAtLeast(1L))
            notices.notify("task-$id", 101, notification.build())
        }
        db.withTransaction {
            if (advance != null) dao.save(advance.copy(beforeDelivered = true))
            if (phase != null) {
                dao.save(if (phase) reminder.copy(beforeDelivered = true)
                    else reminder.copy(delivered = true, problem = null))
            }
        }
        Unit
    }

    internal suspend fun remind(id: Long, time: Long, before: Boolean) {
        trigger(id, time, sound = false, before = before)
    }

    internal suspend fun silence(id: Long, minutes: Int = 0, note: String? = null, at: Long? = null) = locked {
        val ring = ringing.value.find { it.item.id == id && (at == null || it.at == at) } ?: return@locked
        snoozeFailure.value = null
        if (minutes == 5 || minutes == 10) {
            val p = dao.find(id)
            val a = p?.alarm
            if (p != null && a != null) {
                val snooze = System.currentTimeMillis() + minutes * 60000L
                val problem = arm(p.item, snooze, true, false)
                if (problem != null) {
                    snoozeFailure.value = id to "Snooze failed. $problem"
                    return@locked
                }
                try {
                    dao.save(a.copy(snooze = snooze, delivered = false, problem = null))
                } catch (e: Exception) {
                    manager.cancel(context.command(RING, id, snooze))
                    throw e
                }
            }
        }
        ringing.update { q -> q.filterNot { it.item.id == id } }
        if (note != null) dao.find(id)?.alarm?.let { dao.save(it.copy(problem = note)) }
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
                val time = intent.getLongExtra("time", 0)
                when (intent.action) {
                    REMIND -> repo.remind(id, time, intent.getBooleanExtra("before", false))
                    COMPLETE -> repo.setDone(id, true, time)
                    STOP -> repo.silence(id, at = time)
                    NAP -> repo.silence(id, 5, at = time)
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

