package com.proboo.app.limits

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import com.proboo.app.focus.FocusRepository
import dagger.hilt.android.AndroidEntryPoint
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

private data class Signal(
    val pkg: String?,
    val serial: Long,
    val tick: Long = SystemClock.elapsedRealtime(),
    val wall: Long = System.currentTimeMillis(),
    val timer: Boolean = false
)

private data class Refusal(val reason: String, val detail: String, val wallet: Boolean = false)

/**
 * Only the actor mutates visit state. Window events capture the package and two timestamps,
 * never the event object. The latest package is checked again after suspending before Home.
 */
@AndroidEntryPoint
class LimitService : AccessibilityService() {
    @Inject lateinit var repo: LimitRepository
    @Inject lateinit var focus: FocusRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val signals = Channel<Signal>(Channel.UNLIMITED)
    private val bubble by lazy { LimitAlert(this) }
    private val dao get() = repo.dao
    private val boot by lazy { Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val windows = Windows()
    private val tip get() = windows.top
    private val interrupted get() = windows.interrupted
    private var started = false
    private var alarm: Job? = null
    private var actor: Job? = null
    private var foreground: String? = null
    private var rule: AppLimit? = null
    private var visit: AppSession? = null
    private var restored = false
    private var warned = false
    private var sent: Pair<String?, Boolean>? = null
    private var rejected: String? = null
    private var keyboard: String? = null
    private var launcher: String? = null

    companion object {
        private val bound = MutableStateFlow(false)
        val connected = bound.asStateFlow()
    }

    private val system = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> clearWindow()
                Intent.ACTION_INPUT_METHOD_CHANGED -> keyboard = repo.keyboard()
                else -> reconsider()
            }
        }
    }

    override fun onServiceConnected() {
        if (started) return
        started = true
        ContextCompat.registerReceiver(this, system, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_INPUT_METHOD_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        bound.value = true
        keyboard = repo.keyboard()
        launcher = packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName
        actor = scope.launch {
            for (signal in signals) try {
                step(signal)
                if (started) bound.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                bound.value = false
                bubble.dismiss()
                windows.enter(null)
                foreground = null
                restored = false
                visit = null
                rule = null
                alarm?.cancel()
                runCatching { report(null) }
                Toast.makeText(this@LimitService, "ProBoo paused. Check storage and reconnect in Accessibility.",
                    Toast.LENGTH_LONG).show()
            }
        }
        scope.launch { repo.rules.collect { reconsider() } }
        scope.launch { focus.blocking.distinctUntilChanged().collect { reconsider() } }
    }

    private fun unlocked() = power?.isInteractive == true && keyguard?.isKeyguardLocked == false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (!unlocked()) {
            clearWindow()
            return
        }
        if (pkg == keyboard) return
        if (pkg == packageName && bubble.owns(event.className)) return
        if (pkg == "android" || pkg.endsWith(".systemui") || pkg.contains("permissioncontroller") ||
            pkg.contains("packageinstaller")) {
            // Temporary system surfaces never consume another opening or receive a Home action.
            bubble.dismiss()
            if (windows.interrupt()) signals.trySend(Signal(tip, windows.serial, timer = true))
            return
        }
        if (pkg != tip && pkg != launcher) bubble.dismiss()
        if (windows.enter(pkg)) signals.trySend(Signal(pkg, windows.serial))
    }

    private fun clearWindow() {
        bubble.dismiss()
        if (windows.enter(null)) signals.trySend(Signal(null, windows.serial))
    }

    private fun reconsider() {
        tip?.let { signals.trySend(Signal(it, windows.serial, timer = true)) }
    }

    private fun current(event: Signal) = started && event.pkg != null &&
        windows.owns(event.pkg, event.serial) && unlocked()

    private suspend fun report(pkg: String?, bonus: Boolean = false) {
        if (sent != (pkg to bonus)) {
            focus.foreground(pkg, bonus)
            sent = pkg to bonus
        }
    }

    private suspend fun close(event: Signal) {
        val row = visit ?: return
        val r = rule ?: return
        dao.update(row.finished(r, event.wall, event.tick))
        visit = null
        warned = false
    }

    private suspend fun recover(signal: Signal, now: ZonedDateTime) {
        restored = true
        val row = dao.live() ?: return
        val r = dao.rule(row.pkg) ?: return
        if (row.boot == boot && boot >= 0 && signal.tick >= row.elapsedStart &&
            row.pkg == signal.pkg && row.bucket == r.bucket(now)) {
            visit = row
            rule = r
            foreground = row.pkg
        } else {
            // Time while disconnected is unknown. Keep the last durable measured interval.
            dao.update(row.finished(r, row.started + row.duration, row.elapsedStart + row.duration))
        }
    }

    private suspend fun step(event: Signal) {
        if (event.timer && event.serial != windows.serial) return
        alarm?.cancel()
        val now = local(event.wall)
        if (!restored) recover(event, now)
        val pkg = event.pkg
        if (foreground != pkg) {
            close(event)
            rule = null
            rejected = null
            foreground = pkg
            report(null)
        }
        if (pkg == null) return
        if (interrupted && tip == pkg) {
            report(null)
            return
        }
        if (rejected == pkg) return
        val r = dao.rule(pkg)
        if (r == null || r.category == "Essential" || (!r.enabled && !r.focusBlock)) {
            close(event)
            rule = null
            report(pkg)
            return
        }
        if ((r != rule || visit == null) && !repo.canRestrict(pkg)) {
            close(event)
            rule = null
            report(pkg)
            return
        }
        if (rule != r || visit?.bucket != r.bucket(now)) close(event)
        rule = r
        val guard = r.guard(now, (r.focusBlock || r.mode == Mode.FOCUS) && focus.focusing())
        if (guard != null) {
            close(event)
            deny(event, Refusal(guard, if (guard.startsWith("Focus")) "Return to your objective."
                else "Check your schedule in App Limits."))
            return
        }
        val boundary = (r.nextBoundary(now).ms() - event.wall).coerceAtLeast(1)
        if (!r.enabled || !r.timed() || !r.restrictedDay(now)) {
            close(event)
            report(pkg)
            wake(event, boundary)
            return
        }
        val reset = "Resets " + r.nextReset(now).format(DateTimeFormatter.ofPattern(
            if(com.proboo.app.data.ToneSettings.use24(this)) "EEE, HH:mm" else "EEE, h:mm a",java.util.Locale.US))
        if (visit == null) {
            val totals = dao.total(pkg, r.bucket(now)) ?: Totals()
            val wait = r.cooldownLeft(totals, event.wall)
            if (wait > 0) {
                deny(event, Refusal("Cooling down", "Try again in ${span(wait)}."))
                return
            }
            val reason = r.quota(totals)
            val mayRedeem = reason != null && r.bonusAllowed() && current(event)
            val newVisit = repo.db.withTransaction {
                val bonus = mayRedeem && focus.consume(pkg)
                if (reason != null && !bonus) return@withTransaction null
                val row = AppSession(pkg = pkg, bucket = r.bucket(now), started = event.wall,
                    elapsedStart = event.tick, boot = boot, budget = r.allowance(totals, bonus), bonus = bonus)
                row.copy(id = dao.open(row))
            }
            if (newVisit == null) {
                deny(event, Refusal(reason ?: "Daily limit", reset, r.bonusAllowed()))
                return
            }
            visit = newVisit
            val n = when {
                newVisit.bonus -> "Reward pass"
                r.counts() -> "Opening ${totals.opens + 1} of ${r.openings}"
                else -> "Daily allowance"
            }
            val label = repo.label(pkg)
            if (current(event)) bubble.show(label, "$n  ·  ${span(newVisit.budget)} available")
        }
        val row = visit ?: return
        val spent = row.measured(event.tick)
        val left = row.budget - spent
        if (left <= 0L) {
            close(event)
            val totals = dao.total(pkg, row.bucket) ?: Totals()
            val locked = r.quota(totals) != null
            val detail = if (locked) reset else "${(r.openings - totals.opens).coerceAtLeast(0)} openings left"
            deny(event, Refusal(if (row.bonus) "Reward pass complete" else "Time is up", detail,
                locked && r.bonusAllowed()))
            return
        }
        report(pkg, row.bonus)
        if (spent - row.duration >= 30_000L) {
            val checkpoint = row.copy(duration = spent)
            dao.update(checkpoint)
            visit = checkpoint
        }
        val before = minOf(r.warning * 1000L, row.budget / 2)
        if (!warned && left <= before && current(event)) {
            warned = true
            bubble.show("${span(left)} remaining", "Finish what you’re doing.")
        }
        val deadline = if (warned || before <= 0) left else (left - before).coerceAtLeast(1)
        wake(event, minOf(deadline, boundary, 60_000L))
    }

    private fun wake(event: Signal, wait: Long) {
        alarm = scope.launch {
            delay((event.tick + wait - SystemClock.elapsedRealtime()).coerceAtLeast(1L))
            reconsider()
        }
    }

    private suspend fun deny(event: Signal, refusal: Refusal) {
        val pkg = event.pkg ?: return
        report(null)
        val label = repo.label(pkg)
        if (!repo.canRestrict(pkg) || !current(event)) return
        val done = performGlobalAction(GLOBAL_ACTION_HOME)
        if (done) {
            rejected = pkg
            dao.blocked(BlockedAttempt(pkg = pkg, at = event.wall, reason = refusal.reason))
        }
        if (started && (windows.owns(pkg, event.serial) || (tip != null && tip == launcher)) &&
            unlocked() && !interrupted) {
            bubble.show(label, "${refusal.reason}  ·  ${refusal.detail}", true, refusal.wallet)
        }
        if (!done) {
            windows.enter(null)
            Toast.makeText(this, "ProBoo couldn’t return Home. Please close the app.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onInterrupt() = clearWindow()

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        if (!started) return
        started = false
        bound.value = false
        unregisterReceiver(system)
        bubble.dismiss()
        windows.enter(null)
        alarm?.cancel()
        signals.trySend(Signal(null, windows.serial))
        signals.close()
        scope.launch {
            try { actor?.join() } finally { scope.cancel() }
        }
    }
}

internal fun span(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0) + 999L) / 1000L
    return when {
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60}m" + if (seconds % 60L > 0) " ${seconds % 60}s" else ""
        else -> "${seconds / 3600}h ${seconds / 60 % 60}m"
    }
}
