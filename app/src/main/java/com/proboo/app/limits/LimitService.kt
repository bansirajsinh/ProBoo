package com.proboo.app.limits

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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

private data class Refusal(val reason: String, val detail: String, val wallet: Boolean = false,
    val timedOut: Boolean = false)

/**
 * Only the actor mutates visit state. Window events capture the package and two timestamps,
 * never the event object. The latest package is checked again after suspending before Home.
 */
@AndroidEntryPoint
class LimitService : AccessibilityService() {
    @Inject lateinit var repo: LimitRepository
    @Inject lateinit var focus: FocusRepository
    companion object {
        private var owner: LimitService? = null
        fun refreshMonitoring() { owner?.binding?.recheck() }
        private val bound = MutableStateFlow(false)
        val connected = bound.asStateFlow()
        private val previews = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        internal val issue = MutableStateFlow<String?>(null)
        internal val lastCheck = MutableStateFlow<String?>(null)
        fun testAlert() { refreshMonitoring(); previews.tryEmit(Unit) }
    }

    // Every Android binding owns its own jobs and queue. A previous unbind closes
    // those resources, so a later bind must never dispatch into the old queue.
    private var binding: Binding? = null

    internal fun canPresentAlert(): Boolean = binding?.canPresentAlert() == true

    override fun onServiceConnected() {
        super.onServiceConnected()
        val current = binding
        if (current == null) {
            binding = Binding().also { it.connect() }
        } else current.recheck()
        owner = this
        bound.value = true
        LimitRecovery.clearNotice(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        binding?.onAccessibilityEvent(event)
    }

    override fun onInterrupt() { binding?.onInterrupt() }

    override fun onUnbind(intent: Intent?): Boolean {
        releaseBinding()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        releaseBinding()
        super.onDestroy()
    }

    private fun releaseBinding() {
        val previous = binding ?: return
        binding = null
        if (owner === this) {
            owner = null
            bound.value = false
        }
        previous.disconnect()
    }

    private inner class Binding {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val signals = Channel<Signal>(Channel.UNLIMITED)
        private val bubble by lazy { LimitAlert(this@LimitService, scope) }
        private val dao get() = repo.dao
        private val boot by lazy { Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1) }
        private val power by lazy { getSystemService(PowerManager::class.java) }
        private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
        private val windows = Windows()
        private val banners = VisitBanners()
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
        private var loadingKeyboards: Job? = null
        private var launcher: String? = null
        private var reconcile: Job? = null
        private val deadlines = VisitDeadline()
        private var interested = false
        private var safetyCheck: Job? = null
        private var lastTransition = SystemClock.elapsedRealtime()
        private var verifyingHome: Job? = null
        private var systemShade = false
        // On a fresh bind, Android may have already delivered the app's only resume.
        // Usage history is optional and bounded. A lock or screen-off fences off old visits.
        private var observedAt = System.currentTimeMillis() - 15_000L
        private var lastSubscription = SystemClock.elapsedRealtime()
        private var justClosed: String? = null
        private var closedAt = 0L

        // Independent of window events and the checkpoint coroutine. Android can
        // deliver this while the app is playing a video without any interaction.
        // The callback can only request a fresh decision, never perform Home.
        private inner class VisitDeadline {
            private val manager = getSystemService(AlarmManager::class.java)
            private val handler = Handler(Looper.getMainLooper())
            private var pending: AlarmManager.OnAlarmListener? = null
            private var at = 0L
            fun clear() {
                pending?.let { runCatching { manager?.cancel(it) } }
                pending = null
                at = 0
            }
            @android.annotation.SuppressLint("ScheduleExactAlarm")
            fun arm(pkg: String, rowId: Long?, due: Long) {
                if (pending != null && at == due) return
                clear()
                if (manager == null || due <= SystemClock.elapsedRealtime()) return
                val listener = object : AlarmManager.OnAlarmListener {
                    override fun onAlarm() {
                        if (pending !== this) return
                        pending = null
                        if (started && visit?.id == rowId && tip == pkg && unlocked()) reconsider()
                    }
                }
                // A non-wakeup, in-process listener. The primary timer always
                // runs even if the device declines to schedule this backup.
                runCatching {
                    manager.setExact(AlarmManager.ELAPSED_REALTIME, due, "ProBoo limit", listener, handler)
                    pending = listener
                    at = due
                }
            }
        }

        // Actual ProBoo activities have lifecycle callbacks. Overlay windows do not.
        // Ignoring every self-package accessibility event also covers vendor-specific
        // class names and late accessibility events after removing a banner.
        private val ownActivities = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (started && unlocked()) {
                    observe(packageName)
                    updateKeyboards()
                    if (interested && LimitRecovery.enabled(this@LimitService)) {
                        refreshSubscription(force = true)
                        if (safetyCheck?.isActive != true) configureRecovery()
                    }
                }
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
                    Intent.ACTION_SCREEN_OFF -> {
                        banners.end()
                        safetyCheck?.cancel()
                        clearWindow()
                    }
                    Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON -> recheck()
                    Intent.ACTION_INPUT_METHOD_CHANGED -> updateKeyboards()
                    else -> {
                        observedAt = System.currentTimeMillis()
                        reconsider()
                    }
                }
            }
        }

        fun connect() {
            if (started) return
            started = true
            ContextCompat.registerReceiver(this@LimitService, system, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_INPUT_METHOD_CHANGED)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            issue.value = null
            application.registerActivityLifecycleCallbacks(ownActivities)
            refreshSubscription(force = true)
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
                } catch (_: Exception) {
                    // Cancelling an individual query must not kill this consumer.
                    currentCoroutineContext().ensureActive()
                    if (!started) continue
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
                    deadlines.clear()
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
                        bubble.preview()
                    }
                }
            }
            scope.launch { repo.rules.retryMonitoring().collect { rules ->
                if (!started) return@collect
                interested = rules.any { it.enabled || it.focusBlock || it.nudgeOnly() }
                if (!interested) lastCheck.value = null
                configureRecovery()
                recoverSwitch()
                reconsider()
            } }
            scope.launch { focus.blocking.distinctUntilChanged().retryMonitoring().collect { reconsider() } }
        }

        private fun <T> Flow<T>.retryMonitoring() = retryWhen { cause, attempt ->
            if (!started || cause is CancellationException || cause !is Exception) return@retryWhen false
            issue.value = "Temporarily unable to read limits. Retrying automatically."
            delay(2_000L * (1 + attempt.coerceAtMost(14)))
            started
        }

        fun recheck() {
            if (!started) return
            updateKeyboards()
            refreshSubscription(force = true)
            configureRecovery()
            if (!unlocked()) return
            recoverSwitch()
            reconsider()
        }

        private fun refreshSubscription(force: Boolean = false) {
            runCatching {
                val info = serviceInfo ?: return@runCatching
                if (force || info.eventTypes and AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED == 0) {
                    info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    serviceInfo = info
                    lastSubscription = SystemClock.elapsedRealtime()
                }
            }
        }

        private fun configureRecovery() {
            val enabled = interested && LimitRecovery.enabled(this@LimitService)
            LimitRecovery.plan(this@LimitService, enabled)
            safetyCheck?.cancel()
            if (!enabled || power?.isInteractive != true) return
            safetyCheck = scope.launch {
                while (started && isActive) {
                    delay(recoveryInterval(SystemClock.elapsedRealtime() - lastTransition))
                    if (power?.isInteractive != true) break
                    // SCREEN_ON can precede unlocking. Check each system service once.
                    val tick = SystemClock.elapsedRealtime()
                    if (!shouldReconcile(interested, keyguard?.isKeyguardLocked == false,
                            tick - lastTransition, reconcile?.isActive == true)) continue
                    // Fetch the binder configuration only on subscription renewal.
                    if (subscriptionStale(tick - lastSubscription)) refreshSubscription(force = true)
                    if (!confirmSwitch() && visit != null && alarm?.isActive != true) {
                        // A transient callback or a cancelled deadline must not leave
                        // a live timed visit with no expiry check.
                        reconsider()
                    }
                }
            }
        }

        private fun unlocked() = power?.isInteractive == true && keyguard?.isKeyguardLocked == false

        fun canPresentAlert() = started && unlocked() && !interrupted

        private fun updateKeyboards() {
            loadingKeyboards?.cancel()
            loadingKeyboards = scope.launch {
                keyboards = withContext(Dispatchers.IO) { repo.keyboards() }
                if (tip in keyboards) clearWindow()
            }
        }

        // Fast, bounded recovery for ambiguous transitions. The optional idle check
        // above also covers missed app changes long after the last transition.
        private fun recoverSwitch() {
            reconcile?.cancel()
            if (!started || !interested) return
            reconcile = scope.launch {
                for (wait in listOf(450L, 1_200L, 2_500L, 4_500L)) {
                    delay(wait)
                    if (!unlocked() || !started) return@launch
                    if (confirmSwitch()) return@launch
                }
            }
        }

        private suspend fun confirmSwitch(): Boolean {
            val serial = windows.serial
            val since = observedAt
            val live = if (tip == null && !restored) dao.live() else null
            val resumeFrom = live?.takeIf { it.boot == boot && boot >= 0 && it.elapsedStart <= SystemClock.elapsedRealtime() }
                ?.let { it.started - 3_000L }
            val found = repo.evidence(tip, minOf(since, resumeFrom ?: since), interrupted && systemShade,
                resumeFrom != null) ?: return false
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
            if (found.at <= since && resumed != live?.pkg) return false
            if (resumed == tip && !interrupted) {
                observedAt = found.at
                return false
            }
            // Usage access caught a missed callback. Renew the live event subscription
            // immediately instead of waiting for the next scheduled check.
            if (LimitRecovery.enabled(this@LimitService)) refreshSubscription(force = true)
            observe(resumed, found.at)
            return true
        }

        fun onAccessibilityEvent(event: AccessibilityEvent?) {
            if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
            val pkg = event.packageName?.toString() ?: return
            lastSubscription = SystemClock.elapsedRealtime()
            // Reels, posts and dialogs can repeat the same foreground callback.
            // Avoid two power/keyguard IPCs for each repeat. Lock broadcasts,
            // interrupted windows and independent deadlines still take priority.
            if (pkg == packageName || pkg in keyboards || pkg.isBlank()) return
            if (pkg == tip && !interrupted && safetyCheck?.isActive == true) return
            if (!unlocked()) {
                clearWindow()
                return
            }
            // Volume keys and transient toasts can produce state-change events
            // without a real app switch or a subsequent return event.
            if (transientSystemEvent(pkg, event.className?.toString())) return
            if (interested && safetyCheck?.isActive != true && LimitRecovery.enabled(this@LimitService)) {
                configureRecovery()
            }
            observe(pkg)
        }

        private fun observe(pkg: String, at: Long = System.currentTimeMillis()) {
            if (pkg == justClosed && SystemClock.elapsedRealtime() - closedAt < 450L) {
                // Ignore outgoing animations, retaining the post-Home evidence baseline
                // so a real rapid relaunch can still be recovered.
                recoverSwitch()
                return
            }
            if (pkg == "android" || pkg.endsWith(".systemui") || pkg.contains("permissioncontroller") ||
                pkg.contains("packageinstaller")) {
                val shade = pkg.endsWith(".systemui")
                if (interrupted && shade == systemShade) return
                observedAt = at
                lastTransition = SystemClock.elapsedRealtime()
                systemShade = shade
                bubble.dismiss()
                if (windows.interrupt()) signals.trySend(Signal(tip, windows.serial, timer = true))
                recoverSwitch()
                return
            }
            systemShade = false
            if (pkg == launcher && justClosed != null && unlocked()) {
                lastCheck.value = lastCheck.value?.replace("Home requested", "Returned Home")
            }
            // Duplicate callbacks must not advance the evidence watermark past a
            // missed resume from another app. Only real transitions move it.
            if (tip == pkg && !interrupted) return
            observedAt = at
            lastTransition = SystemClock.elapsedRealtime()
            if (pkg != tip && (pkg != launcher || !bubble.blocked)) bubble.dismiss()
            justClosed = null
            if (windows.enter(pkg)) {
                signals.trySend(Signal(pkg, windows.serial))
                if (pkg == launcher || pkg == packageName) recoverSwitch() else reconcile?.cancel()
            }
        }

        private fun clearWindow() {
            verifyingHome?.cancel()
            deadlines.clear()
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

        private suspend fun close(event: Signal, expired: Boolean = false) {
            val row = visit ?: return
            val r = rule ?: return
            deadlines.clear()
            val finished = row.finished(r, event.wall, event.tick)
            dao.update(finished)
            visit = null
            warned = false
            if (!expired && started && !row.bonus && !r.freeNow(local(event.wall)) && r.bucket(local(event.wall)) == row.bucket) {
                val totals = dao.total(row.pkg, row.bucket) ?: return
                val summary = r.balance(totals).text
                val label = repo.label(row.pkg)
                if (!started) return
                lastCheck.value = "$label · $summary"
                // Replace only a still visible interval notice. Don't create a
                // notification for a short visit or revive a dismissed one.
                if (finished.chargedOpenings > 1) LimitMilestone.post(this@LimitService, row.pkg,
                    "$label · Visit ended", summary, replaceOnly = true)
            } else if (!expired) LimitMilestone.clear(this@LimitService, row.pkg)
        }

        private suspend fun recover(signal: Signal, now: ZonedDateTime) {
            restored = true
            val row = dao.live() ?: return
            val r = dao.rule(row.pkg) ?: return
            if (row.boot == boot && boot >= 0 && signal.tick >= row.elapsedStart &&
                row.pkg == signal.pkg && row.bucket == r.bucket(now)) {
                // An upgrade can resume a live row from before continuous limits.
                val totals = dao.total(row.pkg, row.bucket)
                val budget = if (row.bonus || totals == null) row.budget else r.allowance(
                    totals.copy(opens = totals.opens - row.chargedOpenings, used = totals.used - row.duration), false)
                visit = row.copy(budget = budget)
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
                val previous = foreground
                if (previous != null && rule != null && pkg != null && pkg == launcher && !event.timer && started) {
                    // Let a transient launcher frame settle. Home and other app
                    // exits still close at the original event timestamp.
                    if (windows.owns(pkg, event.serial)) {
                        delay((event.tick + 750L - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                    }
                    if (started && unlocked() && windows.briefLauncherReturn(previous, event.serial,
                            lastTransition - event.tick)) return
                }
                deadlines.clear()
                close(event)
                rule = null
                foreground = pkg
                banners.foreground(pkg, event.tick)
                report(null)
            }
            if (pkg == null) return
            if (interrupted && tip == pkg) {
                report(null)
                // A system window may appear in the last seconds of a visit.
                // Keep the original timer and retry even after it expires. Never
                // issue Home while a dialog or an uncertain foreground owns focus.
                if (unlocked() && !confirmSwitch() && interrupted && tip == pkg) {
                    val row = visit
                    val next = if (row == null) null else rule?.let { row.progress(it, event.tick).nextBoundary }
                    if (next != null || rule != null) wake(event, interruptionDelay(next))
                }
                return
            }
            if (event.timer && current(event) && rule != null && confirmSwitch()) return
            if (event.timer && !current(event)) return
            val r = dao.rule(pkg)
            if (r == null || r.category == "Essential" || (!r.enabled && !r.focusBlock && !r.nudgeOnly())) {
                deadlines.clear()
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
                deadlines.clear()
                close(event)
                deny(event, Refusal(guard, if (guard.startsWith("Focus")) "Return to your objective."
                    else "Check your schedule in App Limits."))
                return
            }
            val boundary = (r.nextBoundary(now).ms() - event.wall).coerceAtLeast(1)
            if (!r.meters(now)) {
                val enteringFree = r.freeNow(now) && (first || visit != null)
                close(event)
                report(pkg)
                if (r.freeNow(now)) {
                    // No admission, cooldown, quota, or reward transaction during free time.
                    // Check again at the end even when the app stays in the foreground.
                    deadlines.arm(pkg, null, event.tick + boundary)
                    if (enteringFree) {
                        LimitMilestone.clear(this@LimitService, pkg)
                        val label = repo.label(pkg)
                        val until = if (r.start == r.end) "all day" else
                            "until ${com.proboo.app.data.ToneSettings.time(this@LimitService, r.end)}"
                        val detail = "Free hours $until · No openings or minutes used"
                        if (current(event)) {
                            lastCheck.value = "$label · $detail"
                            if (banners.first(r, BannerKind.FREE) && AlertOption.FREE.enabled(this@LimitService))
                                bubble.show(label, detail)
                        }
                    }
                } else if (first && r.nudgeOnly()) {
                    val label = repo.label(pkg)
                    if (current(event)) {
                        lastCheck.value = "$label · Nudge only. Enable Apply limits to block."
                        if (banners.first(r, BannerKind.NUDGE) && AlertOption.OPEN.enabled(this@LimitService))
                            bubble.show(label, "What did you want to do here?  ·  Nudge only")
                    }
                } else if (first && current(event)) {
                    val label = repo.label(pkg)
                    if (current(event)) lastCheck.value = "$label · " + when {
                        !r.restrictedDay(now) -> "Off today"
                        r.mode == Mode.SCHEDULE -> "Outside the blocking schedule"
                        else -> "Allowed outside focus"
                    }
                }
                if (r.enabled) wake(event, boundary)
                return
            }
            fun resetLabel() = "Resets " + r.nextReset(now).format(DateTimeFormatter.ofPattern(
                if(com.proboo.app.data.ToneSettings.use24(this@LimitService)) "EEE, HH:mm" else "EEE, h:mm a",java.util.Locale.US))
            if (visit == null) {
                deadlines.clear()
                val totals = dao.total(pkg, r.bucket(now)) ?: Totals()
                val balance = r.balance(totals)
                val wait = r.cooldownLeft(totals, event.wall)
                if (wait > 0) {
                    deny(event, if (balance.reason != null) Refusal(balance.reason, "${balance.text} · ${resetLabel()}")
                        else Refusal("Cooling down", "Try again in ${span(wait)}."))
                    return
                }
                val reason = balance.reason
                val mayRedeem = reason != null && r.bonusAllowed() && current(event)
                val newVisit = repo.db.withTransaction {
                    val bonus = mayRedeem && focus.consume(pkg)
                    if (reason != null && !bonus) return@withTransaction null
                    val row = AppSession(pkg = pkg, bucket = r.bucket(now), started = event.wall,
                        elapsedStart = event.tick, boot = boot, budget = r.allowance(totals, bonus), bonus = bonus)
                    row.copy(id = dao.open(row))
                }
                if (newVisit == null) {
                    deny(event, Refusal(reason ?: "Daily limit", "${balance.text} · ${resetLabel()}", r.bonusAllowed()))
                    return
                }
                visit = newVisit
                LimitMilestone.clear(this@LimitService, pkg)
                val n = when {
                    newVisit.bonus -> "Reward pass"
                    r.counts() -> r.balance(totals.copy(opens = totals.opens + 1)).text
                    else -> "Daily allowance"
                }
                val label = repo.label(pkg)
                if (current(event)) {
                    lastCheck.value = "$label · $n"
                    val kind = if (newVisit.bonus) BannerKind.REWARD else BannerKind.TIMED
                    if (banners.first(r, kind) && AlertOption.OPEN.enabled(this@LimitService))
                        bubble.show(label, "$n\n${span(newVisit.budget)} available now")
                }
            }
            val row = visit ?: return
            val progress = row.progress(r, event.tick)
            val spent = progress.spent
            val left = progress.remaining
            if (left <= 0L) {
                close(event, expired = true)
                val totals = dao.total(pkg, row.bucket) ?: Totals()
                val balance = r.balance(totals)
                val detail = if (balance.reason != null) "${balance.text} · ${resetLabel()}" else balance.text
                deny(event, Refusal(if (row.bonus) "Reward pass complete" else balance.reason ?: "Time is up",
                    detail, balance.reason != null && r.bonusAllowed(), timedOut = true))
                return
            }
            deadlines.arm(pkg, row.id, minOf(row.elapsedStart + spent + progress.nextBoundary, event.tick + boundary))
            report(pkg, row.bonus)
            if (progress.crossed || spent - row.duration >= 30_000L) {
                val checkpoint = row.copy(duration = spent, chargedOpenings = progress.charged)
                dao.update(checkpoint)
                visit = checkpoint
            }
            val before = minOf(r.warning * 1000L, row.budget / 2)
            val intervalDue = progress.crossed && AlertOption.INTERVAL.enabled(this@LimitService)
            val banner = progressBanner(intervalDue,
                !warned && left <= before && AlertOption.WARNING.enabled(this@LimitService))
            if (progress.crossed && current(event)) {
                val label = repo.label(pkg)
                val totals = dao.total(pkg, row.bucket) ?: Totals(opens = progress.charged, used = spent)
                val title = "$label · ${span(r.openingMs)} complete"
                val detail = r.balance(totals).text
                if (current(event)) {
                    lastCheck.value = "$title · $detail"
                    if (intervalDue) {
                        // A coincident warning owns the banner. Update the shade balance only once.
                        if (banner == ProgressBanner.INTERVAL) bubble.show(title, "$detail\n${span(left)} left now")
                        val remaining = row.budget - row.measured(SystemClock.elapsedRealtime())
                        if (remaining > 0L) LimitMilestone.post(this@LimitService, pkg, title,
                            detail, currentMs = remaining)
                    }
                }
            }
            if (!warned && left <= before && current(event)) {
                warned = true
                if (banner == ProgressBanner.WARNING) {
                    val label = repo.label(pkg)
                    if (current(event)) bubble.show("${span(left)} remaining", "$label  ·  Finish what you’re doing.")
                }
            }
            val deadline = if (warned || before <= 0) left else (left - before).coerceAtLeast(1)
            wake(event, minOf(deadline, progress.nextBoundary, boundary, 30_000L))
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
            if (!current(event)) return
            if (!repo.canRestrict(pkg)) {
                if (current(event)) wake(event, 2_000L)
                return
            }
            if (!current(event)) return
            val requestedAt = System.currentTimeMillis()
            var done = runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }.getOrDefault(false)
            if (!done) {
                // One bounded retry for launch animations. Never return Home if
                // another package or protected system window has appeared.
                delay(550)
                if (!current(event) || confirmSwitch() || !repo.canRestrict(pkg) || !current(event)) return
                done = runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }.getOrDefault(false)
            }
            if (!current(event)) return
            lastCheck.value = "$label · ${refusal.reason} · " + if (done) "Home requested" else "Home declined"
            if (done) {
                if (windows.returnedHome(pkg, event.serial)) {
                    banners.end()
                    observedAt = requestedAt
                    justClosed = pkg
                    closedAt = SystemClock.elapsedRealtime()
                    // Show the complete glass view on the first frame, even if the
                    // launcher never reports its window. Never upgrade a banner later.
                    val message = if (refusal.reason.startsWith("All ") && refusal.reason.endsWith("openings used"))
                        refusal.detail else "${refusal.reason}  ·  ${refusal.detail}"
                    bubble.showBlock(label, message, refusal.wallet)
                    if (refusal.timedOut) LimitMilestone.post(this@LimitService, pkg,
                        "$label · Limit reached", refusal.detail)
                    signals.trySend(Signal(null, windows.serial))
                    verifyHome(pkg, label, requestedAt, windows.serial)
                    recoverSwitch()
                }
                dao.blocked(BlockedAttempt(pkg = pkg, at = event.wall, reason = refusal.reason))
            }
            if (!done) {
                clearWindow()
                issue.value = "Android declined the Home action. Check background access in Connection & battery help."
                bubble.showBlock(label, "${refusal.reason}  ·  Android couldn't return Home. Tap Home to try again.",
                    refusal.wallet)
            }
        }

        private fun verifyHome(pkg: String, label: String, requestedAt: Long, serial: Long) {
            verifyingHome?.cancel()
            verifyingHome = scope.launch {
                delay(1_200)
                fun pending() = started && unlocked() && justClosed == pkg &&
                    windows.serial == serial && tip == null && observedAt <= requestedAt + 500L
                if (!pending()) return@launch
                // An accepted Home request is not proof that Android switched.
                // Only act again on positive, *newer* foreground evidence.
                val seen = repo.evidence(pkg, requestedAt, true)
                if (!needsHomeRetry(pkg, requestedAt, seen) || !pending()) return@launch
                if (!repo.canRestrict(pkg) || !pending()) return@launch
                val ok = runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }.getOrDefault(false)
                lastCheck.value = if (ok) "$label · Retried Home" else "$label · Home declined"
                if (!ok) issue.value = "Android declined Home. Check that ProBoo can run in the background."
            }
        }

        // Interrupting accessibility feedback does not end the current app visit.
        fun onInterrupt() {
            bubble.dismiss()
            if (started && interested && unlocked() && LimitRecovery.enabled(this@LimitService)) recheck()
        }

        fun disconnect() {
            if (!started) return
            started = false
            issue.value = null
            unregisterReceiver(system)
            application.unregisterActivityLifecycleCallbacks(ownActivities)
            verifyingHome?.cancel()
            lastCheck.value = null
            safetyCheck?.cancel()
            reconcile?.cancel()
            deadlines.clear()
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
}

internal fun span(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0) + 999L) / 1000L
    return when {
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60}m" + if (seconds % 60L > 0) " ${seconds % 60}s" else ""
        else -> "${seconds / 3600}h ${seconds / 60 % 60}m"
    }
}
