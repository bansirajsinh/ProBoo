package com.proboo.app.focus

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "focus_sessions",
    indices = [Index("started"), Index("finished"), Index("taskId")]
)
data class FocusSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val started: Long,
    val finished: Long? = null,
    val status: String = "ACTIVE",
    val kind: String,
    val objective: String,
    val outcome: String = "",
    val taskId: Long? = null,
    val pkg: String? = null,
    val label: String = "",
    val target: Long,
    val elapsed: Long = 0,
    // Monotonic anchor for the *current uninterrupted* segment.
    val since: Long? = null,
    val boot: Int,
    val interruptions: Int = 0,
    val vibrate: Boolean = true,
    val blockMinutes: Int,
    val awardMinutes: Int
) {
    fun measured(tick: Long): Long = FocusMath.duration(elapsed, since, tick, target)
}

@Entity(tableName = "reward_policy")
data class RewardPolicy(
    @PrimaryKey val id: Int = 1,
    val blockMinutes: Int = 25,
    val awardMinutes: Int = 5,
    val dailyCap: Int = 30
)

@Entity(
    tableName = "reward_transactions",
    foreignKeys = [ForeignKey(
        entity = FocusSession::class, parentColumns = ["id"], childColumns = ["sessionId"]
    )],
    indices = [Index(value = ["sessionId"], unique = true), Index("day"), Index("at")]
)
data class RewardTransaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long? = null,
    val at: Long,
    val day: String,
    val expiresAt: Long,
    val minutes: Int,
    val source: String
)

/** Only live tickets are stored. Spending history survives ticket consumption. */
@Entity(
    tableName = "reward_passes",
    foreignKeys = [ForeignKey(
        entity = RewardTransaction::class, parentColumns = ["id"], childColumns = ["transactionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["transactionId"], unique = true)]
)
data class RewardPass(
    @PrimaryKey val pkg: String,
    val transactionId: Long,
    val day: String,
    val expiresAt: Long
)

@Dao
interface FocusDao {
    @Query("SELECT * FROM focus_sessions ORDER BY started DESC")
    fun sessions(): Flow<List<FocusSession>>

    @Query("SELECT * FROM focus_sessions WHERE finished IS NULL LIMIT 1")
    fun current(): Flow<FocusSession?>

    @Query("SELECT * FROM focus_sessions WHERE finished IS NULL LIMIT 1")
    suspend fun open(): FocusSession?

    @Insert suspend fun insert(value: FocusSession): Long
    @Update suspend fun update(value: FocusSession)

    @Query("SELECT * FROM reward_transactions ORDER BY at DESC")
    fun history(): Flow<List<RewardTransaction>>

    @Query("SELECT COALESCE(SUM(minutes),0) FROM reward_transactions WHERE day=:day AND minutes>0")
    suspend fun earned(day: String): Int

    @Query("SELECT COALESCE(SUM(minutes),0) FROM reward_transactions WHERE day=:day AND expiresAt>:now")
    suspend fun available(day: String, now: Long): Int

    @Insert suspend fun book(value: RewardTransaction): Long
    @Insert suspend fun issue(value: RewardPass)

    @Query("SELECT * FROM reward_passes")
    fun passes(): Flow<List<RewardPass>>

    @Query("SELECT * FROM reward_passes WHERE pkg=:pkg")
    suspend fun pending(pkg: String): RewardPass?

    @Query("DELETE FROM reward_passes WHERE pkg=:pkg")
    suspend fun remove(pkg: String): Int

    @Query("SELECT * FROM reward_policy WHERE id=1")
    suspend fun policy(): RewardPolicy?

    @Query("SELECT * FROM reward_policy WHERE id=1")
    fun settings(): Flow<RewardPolicy?>

    @Upsert suspend fun save(value: RewardPolicy)
}
