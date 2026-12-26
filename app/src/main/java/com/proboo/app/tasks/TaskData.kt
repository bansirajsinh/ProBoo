package com.proboo.app.tasks

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val taskId: Long = 0,
    val created: Long = System.currentTimeMillis()
)

// Each instance keeps a snapshot so editing tomorrow does not change yesterday's report.
@Entity(
    tableName = "task_occurrences",
    foreignKeys = [ForeignKey(entity = TaskEntity::class, parentColumns = ["taskId"],
        childColumns = ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["taskId", "ordinal"], unique = true), Index("due"), Index("completed"),
        Index(value = ["habitKey"], unique = true)]
)
data class TaskOccurrenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long = 0,
    val ordinal: Int = 0,
    val title: String = "",
    val description: String = "",
    val category: String = "Personal",
    val priority: Int = 2,
    val start: Long = defaultTime(),
    val due: Long = start + 3600000,
    val zone: String = ZoneId.systemDefault().id,
    val estimate: Int = 0,
    val actual: Int = 0,
    val tags: String = "",
    val notes: String = "",
    val eligible: Boolean = false,
    val cycle: String = "Once",
    val weekdays: Int = 0,
    val interval: Int = 1,
    val anchor: Int = 0,
    val spawned: Boolean = false,
    val completed: Long? = null,
    val archived: Boolean = false,
    val updated: Long = System.currentTimeMillis(),
    val position: Long = updated,
    val habitKey: String? = null
)

@Entity(tableName = "task_steps", primaryKeys = ["occurrence", "step"],
    foreignKeys = [ForeignKey(entity = TaskOccurrenceEntity::class, parentColumns = ["id"],
        childColumns = ["occurrence"], onDelete = ForeignKey.CASCADE)])
data class SubtaskEntity(val occurrence: Long, val step: Int, val title: String, val done: Boolean = false)

@Entity(tableName = "reminders", foreignKeys = [ForeignKey(entity = TaskOccurrenceEntity::class,
    parentColumns = ["id"], childColumns = ["occurrence"], onDelete = ForeignKey.CASCADE)])
data class ReminderEntity(
    @PrimaryKey val occurrence: Long, val time: Long, val delivered: Boolean = false,
    val problem: String? = null,
    @ColumnInfo(defaultValue = "0") val beforeDelivered: Boolean = false
)

@Entity(tableName = "alarms", foreignKeys = [ForeignKey(entity = TaskOccurrenceEntity::class,
    parentColumns = ["id"], childColumns = ["occurrence"], onDelete = ForeignKey.CASCADE)])
data class AlarmEntity(
    @PrimaryKey val occurrence: Long, val time: Long,
    val sound: String = "", val vibrate: Boolean = true, val maxMinutes: Int = 5,
    val delivered: Boolean = false, val snooze: Long? = null, val problem: String? = null,
    @ColumnInfo(defaultValue = "0") val beforeDelivered: Boolean = false
) {
    fun trigger() = snooze ?: time
}

data class Plan(
    @Embedded val item: TaskOccurrenceEntity,
    @Relation(parentColumn = "id", entityColumn = "occurrence") val steps: List<SubtaskEntity> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "occurrence") val reminder: ReminderEntity? = null,
    @Relation(parentColumn = "id", entityColumn = "occurrence") val alarm: AlarmEntity? = null
)

data class TaskStat(val id: Long, val title: String, val due: Long, val completed: Long?)

@Dao
interface TaskDao {
    @Transaction @Query("SELECT * FROM task_occurrences WHERE habitKey IS NULL ORDER BY due, id")
    fun observe(): Flow<List<Plan>>

    @Transaction @Query("SELECT * FROM task_occurrences WHERE habitKey IS NOT NULL ORDER BY due")
    fun habitPlans(): Flow<List<Plan>>

    @Query("SELECT habitKey FROM task_occurrences WHERE habitKey IS NOT NULL")
    suspend fun existingHabitKeys(): List<String>

    @Transaction @Query("SELECT * FROM task_occurrences WHERE habitKey=:key")
    suspend fun findHabit(key: String): Plan?

    @Query("SELECT EXISTS(SELECT 1 FROM checkins WHERE habit=:id AND day=:day)")
    suspend fun habitComplete(id: Long, day: String): Boolean

    @Transaction @Query("SELECT * FROM task_occurrences WHERE id=:id")
    suspend fun find(id: Long): Plan?

    @Query("SELECT * FROM task_steps WHERE occurrence=:id ORDER BY step")
    fun checklist(id: Long): Flow<List<SubtaskEntity>>

    @Transaction @Query("""SELECT * FROM task_occurrences WHERE completed IS NULL AND archived=0
        AND (id IN (SELECT occurrence FROM alarms) OR id IN (SELECT occurrence FROM reminders))""")
    suspend fun schedules(): List<Plan>

    @Transaction @Query("""SELECT * FROM task_occurrences WHERE completed IS NULL AND archived=0
        AND (zone<>:zone OR id IN (SELECT occurrence FROM alarms WHERE delivered=0)
             OR id IN (SELECT occurrence FROM reminders WHERE delivered=0))""")
    suspend fun pending(zone: String): List<Plan>

    @Query("SELECT id, title, due, completed FROM task_occurrences WHERE archived=0 AND habitKey IS NULL ORDER BY due")
    fun stats(): Flow<List<TaskStat>>

    @Query("SELECT EXISTS(SELECT 1 FROM reward_transactions WHERE source=:source AND sessionId IS NULL AND minutes>0)")
    suspend fun hasAward(source: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun create(value: TaskEntity): Long
    @Insert suspend fun insert(value: TaskOccurrenceEntity): Long
    @Update suspend fun update(value: TaskOccurrenceEntity)
    @Upsert suspend fun save(value: AlarmEntity)
    @Upsert suspend fun save(value: ReminderEntity)
    @Insert suspend fun insertSteps(values: List<SubtaskEntity>)
    @Update suspend fun update(step: SubtaskEntity)
    @Query("DELETE FROM alarms WHERE occurrence=:id") suspend fun clearAlarm(id: Long)
    @Query("DELETE FROM reminders WHERE occurrence=:id") suspend fun clearReminder(id: Long)
    @Query("DELETE FROM task_steps WHERE occurrence=:id") suspend fun clearSteps(id: Long)
    @Query("DELETE FROM task_occurrences WHERE id=:id") suspend fun delete(id: Long)
    @Query("DELETE FROM tasks WHERE taskId=:series AND NOT EXISTS(SELECT id FROM task_occurrences WHERE taskId=:series)")
    suspend fun clean(series: Long)
    @Query("UPDATE task_occurrences SET position=:position WHERE id=:id")
    suspend fun move(id: Long, position: Long)
}

internal fun Long.local(zone: ZoneId = ZoneId.systemDefault()): LocalDateTime =
    Instant.ofEpochMilli(this).atZone(zone).toLocalDateTime()
internal fun LocalDateTime.millis(zone: ZoneId = ZoneId.systemDefault()) = atZone(zone).toInstant().toEpochMilli()
internal fun defaultTime(): Long = LocalDateTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0).millis()
internal fun Long.inNewZone(from: ZoneId, to: ZoneId) = local(from).millis(to)
internal fun DayOfWeek.bit() = 1 shl (value - 1)

internal fun Plan.next(now: Long, zone: ZoneId = ZoneId.systemDefault()): Plan? {
    val t = item
    if (t.spawned || t.cycle == "Once") return null
    val date = t.start.local(zone).toLocalDate()
    val anchor = t.anchor.takeIf { it > 0 } ?: date.dayOfMonth
    var next = date
    var shift = 0L
    fun move(ms: Long) = ms.local(zone).plusDays(shift).millis(zone)
    do {
        next = when (t.cycle) {
            "Daily" -> next.plusDays(1)
            "Weekdays", "Selected days" -> {
                val mask = if (t.cycle == "Weekdays") 31 else t.weekdays
                (1L..7L).map { next.plusDays(it) }.firstOrNull { it.dayOfWeek.bit() and mask != 0 } ?: return null
            }
            "Weekly" -> next.plusWeeks(1)
            "Monthly" -> next.plusMonths(1).let { it.withDayOfMonth(minOf(it.lengthOfMonth(), anchor)) }
            "Interval" -> next.plusDays(t.interval.coerceAtLeast(1).toLong())
            else -> return null
        }
        shift = next.toEpochDay() - date.toEpochDay()
    } while (move(t.due) <= now)
    return Plan(
        t.copy(id = 0, ordinal = t.ordinal + 1, completed = null, actual = 0, anchor = anchor,
            start = move(t.start), due = maxOf(move(t.due), move(t.start)), updated = now, position = now),
        steps.map { it.copy(occurrence = 0, done = false) },
        reminder?.let { ReminderEntity(0, move(it.time)) },
        alarm?.let { it.copy(occurrence = 0, time = move(it.time), snooze = null, delivered = false,
            beforeDelivered = false, problem = null) }
    )
}

internal fun scheduleProblem(time: Long, now: Long, notifications: Boolean, exact: Boolean, alarm: Boolean): String? =
    when {
        time <= now -> "Missed · choose a new time"
        !notifications -> "Paused · allow notifications and enable its channel"
        alarm && !exact -> "Paused · grant Alarms & reminders access"
        else -> null
    }

internal const val LEAD = 5 * 60_000L

internal fun AlarmEntity.carryAcrossMidnight(now: Long, active: Boolean): Boolean =
    active || (!delivered && snooze != null && snooze > now - 60_000L)

/** A main reminder may coincide with an early alarm, and vice versa. */
internal fun ReminderEntity.phaseAt(at: Long, now: Long): Boolean? {
    val before = at == time - LEAD
    return if (validTrigger(time, delivered, beforeDelivered, null, at, before, now)) before else null
}

private val amPm = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val clock24 = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
internal fun taskTime(use24: Boolean) = if (use24) clock24 else amPm

/** The secondary trigger has a different Android identity and delivery receipt.
 * An early broadcast delayed until the main deadline must never replace the main alert. */
internal fun validTrigger(
    scheduled: Long, delivered: Boolean, beforeDelivered: Boolean, snooze: Long?,
    eventTime: Long, before: Boolean, now: Long
): Boolean {
    if (delivered || eventTime > now + 1000L) return false
    return if (before) {
        snooze == null && !beforeDelivered && eventTime == scheduled - LEAD && now < scheduled
    } else eventTime == (snooze ?: scheduled)
}

internal fun newTask(start: Long): Plan {
    val item = TaskOccurrenceEntity(start = start)
    return Plan(item, reminder = ReminderEntity(0, item.due))
}

