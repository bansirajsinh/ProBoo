package com.proboo.app.focus

import android.annotation.SuppressLint
import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.room.withTransaction
import com.proboo.app.data.ProDatabase
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

internal fun Long.dayKey() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate().toString()
private fun Long.midnight(): Long {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(this).atZone(zone).toLocalDate().plusDays(1)
        .atStartOfDay(zone).toInstant().toEpochMilli()
}

@AndroidEntryPoint
class FocusReceiver : BroadcastReceiver() {
    @Inject lateinit var repo: FocusRepository
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        val id = intent.data?.lastPathSegment?.toLongOrNull()
        if (intent.action == FocusAlerts.SILENCE && id != null) {
            repo.silence(id) { result.finish() }
        } else {
            repo.restore { result.finish() }
        }
    }
}

@Singleton
class FocusRepository @Inject constructor(
    private val db: ProDatabase,
    @param:ApplicationContext private val context: Context
) {
    private val dao = db.focus()
    private val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
    internal val alerts = FocusAlerts(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var wake: Job? = null
    private var initialized = false
    private var selectedForeground: String? = null
    private var recreational = false
    private var hasTarget = false
    private val boot by lazy { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }
    private val clock = flow {
        while (currentCoroutineContext().isActive) {
            val now = System.currentTimeMillis()
            emit(now)
            delay(minOf(60_000L, (now.midnight() - now).coerceAtLeast(1_000L)))
        }
    }
    internal val warnings = MutableStateFlow<String?>(null)
    val current = dao.current()
    val sessions = dao.sessions()
    val transactions = dao.history()
    val policy = dao.settings().map { it ?: RewardPolicy() }
    val balance = combine(transactions, clock) { history, now ->
        val day = now.dayKey()
        history.sumOf { if (it.day == day && now < it.expiresAt) it.minutes else 0 }
    }.distinctUntilChanged()
    val pending = combine(dao.passes(), clock) { tickets, now ->
        tickets.filter { it.day == now.dayKey() && now < it.expiresAt }.map { it.pkg }.toSet()
    }
    val blocking = current.map { it?.blocks() == true }.distinctUntilChanged()

    private fun FocusSession.blocks() = kind != "Break" && status == "ACTIVE"
    suspend fun focusing() = dao.open()?.blocks() == true

    fun restore(done: () -> Unit = {}) {
        scope.launch {
            try {
                lock.withLock { synchronize() }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                warnings.value = "Could not refresh the timer. Reopen Focus to retry."
                Log.w("ProBoo", "Focus refresh failed", e)
            } finally {
                done()
            }
        }
    }

    // Every transition is serialized with expiry and notification work. A reboot
    // invalidates elapsedRealtime anchors. Foreground evidence never survives
    // process loss, so restart from the last durable checkpoint for linked work.
    private suspend fun synchronize(paused: Boolean? = null): FocusSession? {
        var s = dao.open()
        val first = !initialized
        if (first && s?.status != "REVIEW") alerts.clear()
        if (s == null) {
            hasTarget = false
            initialized = true
            return null
        }
        val tick = SystemClock.elapsedRealtime()
        val previous = s
        if (first && s.since != null && (s.pkg != null || s.boot != boot || boot < 0 || s.since!! > tick)) {
            s = s.copy(since = null, status = if (s.pkg == null) "PAUSED" else "ACTIVE", boot = boot)
        }
        if (s.status != "REVIEW") {
            val amount = s.measured(tick)
            val reached = s.target > 0 && amount >= s.target
            val pause = paused ?: (s.status == "PAUSED")
            val running = !reached && FocusMath.tracking(s.pkg, selectedForeground, recreational, pause)
            val interrupted = !reached && s.since != null && !running
            val checkpoint = running && s.pkg != null && amount - s.elapsed >= FocusMath.MIN
            if (reached || interrupted || running != (s.since != null) || paused != null || checkpoint) {
                s = s.copy(
                    status = when {
                        reached -> "REVIEW"
                        pause -> "PAUSED"
                        else -> "ACTIVE"
                    },
                    since = if (running) tick else null, elapsed = amount,
                    interruptions = s.interruptions + if (interrupted) 1 else 0
                )
            }
        }
        val updated = s != previous
        val ready = s
        if (ready.status == "REVIEW" && (first || previous.status != "REVIEW")) {
            // Commit the transition and alert as one non-cancellable operation. The
            // window listener or timer job can be cancelled during an app switch.
            withContext(NonCancellable + Dispatchers.IO) {
                if (updated) {
                    try {
                        alerts.prepare(ready.id)
                    } catch (error: RuntimeException) {
                        Log.w("ProBoo", "Timer recovery marker unavailable", error)
                    }
                    dao.update(ready)
                }
                try {
                    alerts.show(ready, updated)?.let { warnings.value = it }
                } catch (error: RuntimeException) {
                    warnings.value = "Timer complete. Check notifications and alarm sound settings."
                    Log.w("ProBoo", "Timer alert unavailable", error)
                }
            }
        } else if (updated) dao.update(s)
        initialized = true
        hasTarget = s.pkg != null && s.status == "ACTIVE"
        if (updated || first || wake?.isActive != true) arm(s)
        return s
    }

    suspend fun foreground(pkg: String?, bonus: Boolean) = lock.withLock {
        if (initialized && selectedForeground == pkg && bonus == recreational) return@withLock
        selectedForeground = pkg
        recreational = bonus
        if (hasTarget || !initialized) synchronize()
        Unit
    }

    suspend fun start(
        kind: String, minutes: Int, objective: String, taskId: Long?, pkg: String?, label: String, vibrate: Boolean
    ) = lock.withLock {
        require(kind in listOf("Work", "Break", "Stopwatch"))
        require(if (kind == "Stopwatch") minutes == 0 else minutes in 1..480)
        require(pkg == null || (kind == "Work" && objective.isNotBlank()))
        check(synchronize() == null) { "Finish your current session first." }
        val settings = dao.policy() ?: RewardPolicy()
        val running = FocusMath.tracking(pkg, selectedForeground, recreational, false)
        val s = FocusSession(
            started = System.currentTimeMillis(), kind = kind, objective = objective.trim().ifBlank { kind },
            taskId = taskId, pkg = pkg, label = label, target = minutes * FocusMath.MIN, boot = boot,
            since = if (running) SystemClock.elapsedRealtime() else null, vibrate = vibrate,
            blockMinutes = settings.blockMinutes, awardMinutes = settings.awardMinutes
        )
        val id = dao.insert(s)
        hasTarget = pkg != null
        arm(s.copy(id = id))
    }

    suspend fun pause(id: Long, paused: Boolean) = lock.withLock {
        if (dao.open()?.id == id) synchronize(paused)
        Unit
    }

    suspend fun finish(id: Long, outcome: String, confirm: Boolean): Int = lock.withLock {
        val s = synchronize()?.takeIf { it.id == id } ?: return@withLock 0
        val completed = confirm && (s.status == "REVIEW" || s.kind == "Stopwatch")
        if (completed && s.pkg != null) require(outcome.isNotBlank())
        val elapsed = s.measured(SystemClock.elapsedRealtime())
        val now = System.currentTimeMillis()
        val day = now.dayKey()
        withContext(NonCancellable + Dispatchers.IO) {
            val reward = db.withTransaction {
                if (dao.open()?.id != id) return@withTransaction 0
                val earned = if (s.pkg != null && completed && s.kind == "Work") {
                    FocusMath.award(elapsed, s.blockMinutes, s.awardMinutes, dao.earned(day), dao.policy()?.dailyCap ?: 30)
                } else 0
                dao.update(s.copy(
                    finished = now, since = null, elapsed = elapsed, outcome = outcome.trim(),
                    status = if (completed) "DONE" else "ENDED"
                ))
                if (earned > 0) dao.book(RewardTransaction(
                    sessionId = id, at = now, day = day, expiresAt = now.midnight(),
                    minutes = earned, source = s.label + " · " + s.objective
                ))
                earned
            }
            disarm()
            hasTarget = false
            alerts.clear()
            reward
        }
    }

    suspend fun savePolicy(policy: RewardPolicy) {
        require(policy.blockMinutes in 1..480 && policy.awardMinutes in 1..120 && policy.dailyCap in 1..240)
        dao.save(policy)
    }

    suspend fun spend(pkg: String, label: String, eligible: Flow<Set<String>>): Boolean {
        if (pkg !in eligible.first()) return false
        return db.withTransaction {
            val now = System.currentTimeMillis()
            val day = now.dayKey()
            if (dao.available(day, now) < FocusMath.PASS) return@withTransaction false
            val pending = dao.pending(pkg)
            if (pending?.day == day && pending.expiresAt > now) return@withTransaction false
            if (pending != null) dao.remove(pkg)
            val id = dao.book(RewardTransaction(
                at = now, day = day, minutes = -FocusMath.PASS, source = "Pass · " + label,
                expiresAt = now.midnight()
            ))
            dao.issue(RewardPass(pkg, id, day, now.midnight()))
            true
        }
    }

    suspend fun consume(pkg: String): Boolean = db.withTransaction {
        val pass = dao.pending(pkg) ?: return@withTransaction false
        val now = System.currentTimeMillis()
        dao.remove(pkg) == 1 && pass.day == now.dayKey() && pass.expiresAt > now
    }

    suspend fun cancelAll() = lock.withLock {
        hasTarget = false
        disarm()
        alerts.clear()
    }

    private fun alarmIntent() = PendingIntent.getBroadcast(
        context, 0, Intent(context, FocusReceiver::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    private fun disarm() {
        wake?.cancel()
        wake = null
        alarms.cancel(alarmIntent())
    }

    @SuppressLint("ScheduleExactAlarm")
    private fun arm(s: FocusSession) {
        disarm()
        val since = s.since ?: return
        if (s.target <= 0) return
        val end = since + s.target - s.elapsed
        wake = scope.launch {
            val due = if (s.pkg != null) minOf(end, since + FocusMath.MIN) else end
            delay((due - SystemClock.elapsedRealtime()).coerceAtLeast(1))
            try {
                lock.withLock {
                    wake = null
                    synchronize()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warnings.value = "Timer refresh failed. Reopen Focus to retry."
                Log.w("ProBoo", "Timer refresh failed", e)
            }
        }
        val pi = alarmIntent()
        val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        if (exact) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, pi)
                return
            } catch (_: SecurityException) {
                // Revocation raced scheduling. Fall through to inexact delivery.
            }
        }
        try {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, pi)
        } catch (_: RuntimeException) {
            warnings.value = "Android declined the timer alarm. Keep Focus open until it finishes."
        }
    }

    internal fun silence(id: Long, done: () -> Unit = {}) {
        scope.launch {
            try {
                lock.withLock {
                    if (!initialized) synchronize()
                    alerts.silence(id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                warnings.value = "Could not dismiss the alert. Use its notification controls."
            } finally {
                done()
            }
        }
    }
}
