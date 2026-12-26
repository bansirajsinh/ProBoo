package com.proboo.app.limits

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.Bundle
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
    private var recovering = false
    private var alarm: Job? = null
    private var actor: Job? = null
    private var foreground: String? = null
    private var rule: AppLimit? = null
    private var visit: AppSession? = null
    private var restored = false
    private var warned = false
    private var sent: Pair<String?, Boolean>? = null
    private var keyboards: Set<String> = emptySet()
    private var launcher: String? = null
    private var reconcile: Job? = null
    private var pausedDeadline: Job? = null
    private var interested = false
    private var systemShade = false
    private var observedAt = System.currentTimeMillis()
    private var justClosed: String? = null
    private var closedAt = 0L

    companion object {
        private val bound = MutableStateFlow(false)
        val connected = bound.asStateFlow()
        private val previews = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        internal val issue = MutableStateFlow<String?>(null)
        fun testAlert() { previews.tryEmit(Unit) }
    }

    // Actual ProBoo activities have lifecycle callbacks. Overlay windows do not.
    // Ignoring every self-package accessibility event also covers vendor-specific
    // class names and late accessibility events after removing a banner.
    private val ownActivities = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) {
            if (started && unlocked()) observe(packageName)
        }
        override fun onActivityPaused(activity: Activity) {
            if (started && tip == packageName) {
                bubble.dismiss()
                recoverSwitch()
            }
        }
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private val system = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> clearWindow()
                Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON -> recoverSwitch()
                Intent.ACTION_INPUT_METHOD_CHANGED -> updateKeyboards()
                else -> {
                    observedAt = System.currentTimeMillis()
                    reconsider()
                }
            }
        }
    }

    override fun onServiceConnected() {
        if (started) return
        started = true
        ContextCompat.registerReceiver(this, system, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_INPUT_METHOD_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        bound.value = true
        issue.value = null
        application.registerActivityLifecycleCallbacks(ownActivities)
        updateKeyboards()
        launcher = packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName
        actor = scope.launch {
            for (signal in signals) try {
                step(signal)
                if (started && recovering) {
                    recovering = false
                    issue.value = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A failed Room operation is not an Android service disconnection.
                val retry = !recovering && current(signal)
                recovering = true
                issue.value = "Limit check failed. Check free space, then reopen the selected app."
                bubble.dismiss()
                foreground = null
                restored = false
                visit = null
                rule = null
                alarm?.cancel()
                runCatching { report(null) }
                if (retry) scope.launch {
                    delay(1200)
                    if (recovering && current(signal)) reconsider()
                } else if (current(signal)) {
                    windows.enter(null)
                    Toast.makeText(this@LimitService, issue.value, Toast.LENGTH_LONG).show()
                }
            }
        }
        scope.launch {
            previews.collect {
                if (started && unlocked()) {
                    bubble.show("Test alert", "ProBoo can show this banner during your visits.")
                }
            }
        }
        scope.launch { repo.rules.collect { rules ->
            interested = rules.any { it.enabled || it.focusBlock || it.nudgeOnly() }
            if (interested) recoverSwitch() else reconcile?.cancel()
            reconsider()
        } }
        scope.launch { focus.blocking.distinctUntilChanged().collect { reconsider() } }
    }

    private fun unlocked() = power?.isInteractive == true && keyguard?.isKeyguardLocked == false

    private fun updateKeyboards() {
        scope.launch { keyboards = withContext(Dispatchers.IO) { repo.keyboards() } }
    }

    // A finite series after ambiguous transitions, never a permanent polling loop.
    private fun recoverSwitch() {
        reconcile?.cancel()
        if (!started || !interested) return
        reconcile = scope.launch {
            for (wait in listOf(700L, 2_500L, 8_000L, 18_000L)) {
                delay(wait)
                if (!unlocked() || !started) return@launch
                if (confirmSwitch()) return@launch
            }
        }
    }

    private suspend fun confirmSwitch(): Boolean {
        val serial = windows.serial
        val since = observedAt
        val found = repo.evidence(tip, since, interrupted && systemShade) ?: return false
        if (!started || serial != windows.serial || !unlocked()) return true
        // A duplicate activity transition may have arrived while querying Android.
        // It already confirms the same package. Do not strand its timer.
        if (since != observedAt) return false
        val resumed = found.pkg
        if (resumed == null) {
            // A lone pause is ambiguous during rotation. Suppress Home until we have
            // positive foreground evidence and preserve the current visit identity.
            if (windows.interrupt()) {
                bubble.dismiss()
                signals.trySend(Signal(tip, windows.serial, timer = true))
                recoverSwitch()
            }
            return false
        }
        if (resumed in keyboards) return false
        if (resumed == tip && !interrupted) {
            observedAt = found.at
            return false
        }
        observe(resumed, found.at)
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (!unlocked()) {
            clearWindow()
            return
        }
        if (pkg == packageName || pkg in keyboards || pkg.isBlank()) return
        observe(pkg)
    }

    private fun observe(pkg: String, at: Long = System.currentTimeMillis()) {
        if (pkg == justClosed && SystemClock.elapsedRealtime() - closedAt < 450L) {
            // Ignore outgoing animations, retaining the post-Home evidence baseline
            // so a real rapid relaunch can still be recovered.
            recoverSwitch()
            return
        }
        observedAt = at
        if (pkg == "android" || pkg.endsWith(".systemui") || pkg.contains("permissioncontroller") ||
            pkg.contains("packageinstaller")) {
            systemShade = pkg.endsWith(".systemui")
            bubble.dismiss()
            if (windows.interrupt()) signals.trySend(Signal(tip, windows.serial, timer = true))
            recoverSwitch()
            return
        }
        systemShade = false
        if (pkg == launcher && bubble.blocked && unlocked()) bubble.onHome()
        if (pkg != tip && (pkg != launcher || !bubble.blocked)) bubble.dismiss()
        justClosed = null
        if (windows.enter(pkg)) {
            signals.trySend(Signal(pkg, windows.serial))
            if (pkg == launcher || pkg == packageName) recoverSwitch() else reconcile?.cancel()
        }
    }

    private fun clearWindow() {
        observedAt = System.currentTimeMillis()
        reconcile?.cancel()
        justClosed = null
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
        pausedDeadline?.cancel()
        val now = local(event.wall)
        if (!restored) recover(event, now)
        val pkg = event.pkg
        if (foreground != pkg) {
            close(event)
            rule = null
            foreground = pkg
            report(null)
        }
        if (pkg == null) return
        if (interrupted && tip == pkg) {
            report(null)
            // A long open notification shade can outlive the short recovery probes.
            // Recheck for positive foreground evidence at the original deadline.
            visit?.let { row ->
                val left = row.budget - row.measured(event.tick)
                if (left > 30_000L) pausedDeadline = scope.launch {
                    delay(left)
                    if (started && interrupted && unlocked() && tip == pkg) confirmSwitch()
                }
            }
            return
        }
        if (event.timer && current(event) && rule != null && confirmSwitch()) return
        if (event.timer && !current(event)) return
        val r = dao.rule(pkg)
        if (r == null || r.category == "Essential" || (!r.enabled && !r.focusBlock && !r.nudgeOnly())) {
            close(event)
            rule = null
            report(pkg)
            return
        }
        if ((r != rule || visit == null) && !repo.canRestrict(pkg)) {
            issue.value = "An app was skipped for safety. Refresh the list and check whether it is still available."
            close(event)
            rule = null
            report(pkg)
            return
        }
        val first = rule != r
        if (first || visit?.bucket != r.bucket(now)) close(event)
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
            if (first && r.nudgeOnly()) {
                val label = repo.label(pkg)
                if (current(event)) bubble.show(label, "What did you want to do here?  ·  Nudge only")
            }
            if (r.enabled) wake(event, boundary)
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
            val label = repo.label(pkg)
            if (current(event)) bubble.show("${span(left)} remaining", "$label  ·  Finish what you’re doing.")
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
        val done = runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }.getOrDefault(false)
        if (started && current(event)) {
            bubble.show(label, "${refusal.reason}  ·  ${refusal.detail}", true, refusal.wallet)
        }
        if (done) {
            if (windows.returnedHome(pkg, event.serial)) {
                observedAt = System.currentTimeMillis()
                justClosed = pkg
                closedAt = SystemClock.elapsedRealtime()
                signals.trySend(Signal(null, windows.serial))
                recoverSwitch()
            }
            dao.blocked(BlockedAttempt(pkg = pkg, at = event.wall, reason = refusal.reason))
        }
        if (!done) {
            clearWindow()
            issue.value = "Android declined the Home action. Reconnect Accessibility and test again."
            Toast.makeText(this, "ProBoo couldn’t return Home. Please close the app.", Toast.LENGTH_LONG).show()
        }
    }

    // Interrupting accessibility feedback does not end the current app visit.
    override fun onInterrupt() = bubble.dismiss()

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
        issue.value = null
        unregisterReceiver(system)
        application.unregisterActivityLifecycleCallbacks(ownActivities)
        reconcile?.cancel()
        pausedDeadline?.cancel()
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
