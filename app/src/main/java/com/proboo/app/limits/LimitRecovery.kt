package com.proboo.app.limits

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.work.*
import com.proboo.app.MainActivity
import com.proboo.app.R
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A live binder can stop delivering callbacks even with the correct event mask. */
internal fun subscriptionStale(quietFor: Long) = quietFor >= 60_000L

internal fun interruptionDelay(next: Long?) = when {
    next == null -> 5_000L
    next <= 0 -> 2_000L
    else -> minOf(next, 5_000L)
}

internal fun transientSystemEvent(pkg: String, windowClass: String?) =
    (pkg == "android" || pkg.endsWith(".systemui")) &&
        (windowClass == "android.widget.Toast" || windowClass?.contains("VolumeDialog") == true)

internal fun shouldReconcile(hasRules: Boolean, unlocked: Boolean, quietFor: Long, checking: Boolean) =
    hasRules && unlocked && !checking && quietFor >= 1_500L

// A missed transition must still be caught when the launcher, keyboard or an
// overlay keeps delivering duplicate window events.
internal fun recoveryInterval(quietFor: Long) = when {
    quietFor < 20_000L -> 2_500L
    quietFor < 90_000L -> 5_000L
    else -> 8_000L
}

internal fun needsReconnectNotice(optIn: Boolean, switchOn: Boolean?, connected: Boolean) =
    optIn && switchOn == true && !connected

internal fun serviceEnabled(context: Context): Boolean? = runCatching {
    val component = ComponentName(context, LimitService::class.java)
    Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == component }
}.getOrNull()

internal object LimitRecovery {
    private const val WORK = "limit-connection-check"
    private const val ALERT = 69145
    private const val CHANNEL = "limit-connection"
    private fun settings(c: Context) = c.getSharedPreferences("limit_recovery", Context.MODE_PRIVATE)
    fun enabled(c: Context) = settings(c).getBoolean("monitor", true)

    fun set(c: Context, enabled: Boolean) {
        settings(c).edit().putBoolean("monitor", enabled).apply()
        if (!enabled) plan(c, false)
        LimitService.refreshMonitoring()
    }

    // Keep the original schedule when another rule changes or the screen wakes.
    // WorkManager is a best-effort check. It never tries to bind a service.
    private var scheduled: Boolean? = null
    @Synchronized fun plan(c: Context, active: Boolean) {
        if (scheduled == active) return
        val work = WorkManager.getInstance(c)
        if (active) {
            val request = PeriodicWorkRequestBuilder<LimitConnectionWorker>(15, TimeUnit.MINUTES)
                .setInitialDelay(15, TimeUnit.MINUTES).build()
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            work.cancelUniqueWork(WORK)
            clearNotice(c)
        }
        scheduled = active
    }

    fun clearNotice(c: Context) {
        c.getSystemService(NotificationManager::class.java)?.cancel(ALERT)
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun showNotice(c: Context) {
        val notifications = c.getSystemService(NotificationManager::class.java) ?: return
        if (!notifications.areNotificationsEnabled()) return
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "App limit connection",
            NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, ALERT, Intent(c, MainActivity::class.java)
            .putExtra("route","limits").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("App limits paused")
            .setContentText("Accessibility is enabled but disconnected. Tap to review setup.")
            .setContentIntent(open).setOnlyAlertOnce(true).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).build()
        if (!LimitService.connected.value) notifications.notify(ALERT, notice)
    }
}

class LimitConnectionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val on = serviceEnabled(c)
        if (on == false || !LimitRecovery.enabled(c)) {
            LimitRecovery.plan(c, false)
            return Result.success()
        }
        if (on == true && LimitService.connected.value) {
            // Android owns the binding. An already bound service can renew its
            // own subscription and any cancelled monitoring jobs.
            withContext(Dispatchers.Main.immediate) {
                if (LimitRecovery.enabled(c)) LimitService.refreshMonitoring()
            }
        } else if (needsReconnectNotice(true, on, LimitService.connected.value)) {
            // Process startup can precede Android rebinding by several seconds.
            delay(15_000L)
            if (needsReconnectNotice(LimitRecovery.enabled(c), serviceEnabled(c), LimitService.connected.value)) {
                LimitRecovery.showNotice(c)
            }
        }
        return Result.success()
    }
}
