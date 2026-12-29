package com.proboo.app.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Entity(tableName="habits",indices=[Index(value=["name","period"],unique=true)])
data class Habit(
    @PrimaryKey(autoGenerate=true) val id: Long = 0,
    val name: String,
    val period: String,
    @ColumnInfo(defaultValue = "''") val description: String = ""
)

@Entity(tableName="checkins",primaryKeys=["habit","day"],foreignKeys=[
    ForeignKey(entity=Habit::class,parentColumns=["id"],childColumns=["habit"],onDelete=ForeignKey.CASCADE)
], indices=[Index("day")])
data class Checkin(val habit:Long,val day:String)

// Minutes are local wall-clock minutes after midnight. A null default means
// this habit is planned one day at a time. A null override skips that date.
@Entity(tableName = "habit_alerts", foreignKeys = [ForeignKey(
    entity = Habit::class, parentColumns = ["id"], childColumns = ["habit"],
    onDelete = ForeignKey.CASCADE)])
data class HabitAlert(
    @PrimaryKey val habit: Long,
    val minute: Int?,
    val remind: Boolean,
    val ring: Boolean
)

@Entity(tableName = "habit_plans", primaryKeys = ["habit", "day"],
    foreignKeys = [ForeignKey(entity = Habit::class, parentColumns = ["id"],
        childColumns = ["habit"], onDelete = ForeignKey.CASCADE)], indices = [Index("day")])
data class HabitPlan(val habit: Long, val day: String, val minute: Int?)

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY CASE period WHEN 'Morning' THEN 0 WHEN 'Anytime' THEN 1 ELSE 2 END, id")
    fun list():Flow<List<Habit>>
    @Query("SELECT * FROM checkins ORDER BY day DESC")
    fun checkins():Flow<List<Checkin>>
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun insert(h:Habit):Long
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun tick(check:Checkin)
    @Delete suspend fun untick(check:Checkin)
    @Delete suspend fun remove(h:Habit)
    @Update suspend fun update(habit: Habit)
    @Query("SELECT * FROM habit_alerts") fun alerts(): Flow<List<HabitAlert>>
    @Query("SELECT * FROM habit_plans ORDER BY day") fun plans(): Flow<List<HabitPlan>>
    @Upsert suspend fun save(alert: HabitAlert)
    @Upsert suspend fun save(plan: HabitPlan)
    @Query("DELETE FROM habit_plans WHERE habit = :id AND day = :day")
    suspend fun reset(id: Long, day: String)
    @Query("SELECT EXISTS(SELECT 1 FROM habits WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    // Called by a task notification or the ringing alarm's completion action.
    @Transaction
    suspend fun complete(key: String) {
        val id = key.substringBefore('/').toLongOrNull() ?: return
        val date = runCatching { LocalDate.parse(key.substringAfter('/')) }.getOrNull() ?: return
        if (exists(id)) tick(Checkin(id, date.toString()))
    }
}
