package com.proboo.app.data

import android.app.AppOpsManager
import android.app.usage.*
import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.room.*
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.proboo.app.domain.*
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.*
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Entity(tableName = "usage_spans", primaryKeys = ["day","start","pkg"], indices = [Index("start")])
data class UsageSpan(val day: String, val pkg: String, val start: Long, val end: Long, val opens: Int)

@Entity
data class SyncMark(@PrimaryKey val id: Int = 1, val updated: Long, val zone: String)

data class DailyUsage(val day: String, val pkg: String, val ms: Long, val opens: Int, val longest: Long)
private const val SUMMARY = "SELECT day,pkg,SUM(`end`-start) AS ms,SUM(opens) AS opens,MAX(`end`-start) AS longest FROM usage_spans "
@Dao
interface UsageDao {
    @Query(SUMMARY + "WHERE day=:day GROUP BY day,pkg ORDER BY ms DESC")
    fun forDay(day: String): Flow<List<DailyUsage>>
    @Query(SUMMARY + "GROUP BY day,pkg ORDER BY day DESC,ms DESC")
    fun all(): Flow<List<DailyUsage>>
    @Query("SELECT * FROM usage_spans WHERE day BETWEEN :start AND :end ORDER BY start")
    suspend fun range(start: String, end: String): List<UsageSpan>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun add(rows: List<UsageSpan>)
    @Query("DELETE FROM usage_spans WHERE day >= :fromDay") suspend fun clear(fromDay: String)
    @Query("SELECT * FROM SyncMark LIMIT 1") suspend fun mark(): SyncMark?
    @Upsert suspend fun stamp(value: SyncMark)
}

@Suppress("DEPRECATION")
fun Context.usageGranted() = getSystemService(AppOpsManager::class.java)
    .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED

@Singleton
class History @Inject constructor(
    private val db: ProDatabase,
    @param:ApplicationContext private val context: Context
) {
    private val lock = Mutex()
    val daily = db.usage().all()

    suspend fun hours(from: LocalDate, to: LocalDate) = withContext(Dispatchers.Default) {
        val zone = ZoneId.systemDefault()
        val hours = LongArray(24)
        db.usage().range(from.toString(), to.toString()).forEach {
            Interval(it.pkg, it.start, it.end).hours(zone).forEach { s -> hours[s.hour] += s.ms }
        }
        hours.toList()
    }

    @Suppress("DEPRECATION")
    suspend fun refresh(reuseRecent: Boolean = false) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!context.usageGranted()) return@withLock
            val dao = db.usage()
            val zone = ZoneId.systemDefault()
            val now = System.currentTimeMillis()
            val today = now.date(zone)
            val mark = dao.mark()
            if (reuseRecent && mark != null && mark.zone == zone.id &&
                mark.updated.date(zone) == today && now - mark.updated in 0L until 20_000L) return@withLock
            // Re-read the open local day to absorb delayed events and reconcile process restarts.
            val from = if (mark == null || mark.zone != zone.id || mark.updated > now)
                today.minusDays(6) else maxOf(mark.updated.date(zone), today.minusDays(6))
            val ignore = context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
            ).map { it.activityInfo.packageName }.toSet() + setOf("android", "com.android.systemui")
            val events = context.getSystemService(UsageStatsManager::class.java)
                .windowEvents(from.minusDays(1).midnight(zone), now, history = true) ?: return@withLock
            val job = currentCoroutineContext()
            val changes = sequence {
                val e = UsageEvents.Event()
                while (events.hasNextEvent() && events.getNextEvent(e)) {
                    job.ensureActive()
                    val kind = when (e.eventType) {
                        UsageEvents.Event.ACTIVITY_RESUMED -> Transition.RESUME
                        UsageEvents.Event.ACTIVITY_PAUSED -> Transition.PAUSE
                        UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> Transition.OFF
                        UsageEvents.Event.KEYGUARD_HIDDEN, UsageEvents.Event.SCREEN_INTERACTIVE -> Transition.ON
                        UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP -> Transition.RESET
                        else -> continue
                    }
                    yield(UsageChange(e.timeStamp, kind, e.packageName.orEmpty()))
                }
            }
            val firstMidnight = from.midnight(zone)
            val rows = buildList {
                for (span in timeline(changes, now)) {
                    if (span.pkg in ignore) continue
                    job.ensureActive()
                    var pos = maxOf(span.start, firstMidnight)
                    while (pos < span.end) {
                        val date = pos.date(zone)
                        val next = minOf(span.end, date.plusDays(1).midnight(zone))
                        add(UsageSpan(date.toString(), span.pkg, pos, next, if (span.start == pos) 1 else 0))
                        pos = next
                    }
                }
            }
            if (rows.isNotEmpty() && context.usageGranted()) db.withTransaction {
                dao.clear(maxOf(from.toString(), rows.first().day))
                dao.add(rows)
                dao.stamp(SyncMark(updated = now, zone = zone.id))
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HistoryEntry { fun history(): History }

class ImportWorker(context: Context, params: WorkerParameters): CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        EntryPointAccessors.fromApplication(applicationContext, HistoryEntry::class.java).history().refresh()
        Result.success()
    } catch (e: SecurityException) {
        Result.success()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        if (runAttemptCount < 2) Result.retry() else Result.failure()
    }
}
