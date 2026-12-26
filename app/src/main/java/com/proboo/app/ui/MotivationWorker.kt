package com.proboo.app.ui

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.proboo.app.MainActivity
import com.proboo.app.R
import java.io.IOException
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Context.motivationData by preferencesDataStore("daily_motivation")

internal object DailyMotivation {
    const val CHANNEL = "daily_motivation"
    private const val WORK = "proboo_motivation"
    private const val ID = 12031
    private val windowKey = stringPreferencesKey("time_window")
    private val lastDay = longPreferencesKey("sent_on")
    private val mutex = Mutex()

    fun setting(context: Context) = context.motivationData.data.map { data ->
        ReminderWindow.entries.firstOrNull { it.name == data[windowKey] }
    }

    suspend fun schedule(context: Context, value: ReminderWindow?) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val wm = WorkManager.getInstance(context)
            val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
            if (value == null) {
                // Store opt-out first so even an already-started worker sees it.
                context.motivationData.edit { it.remove(windowKey) }
                manager.cancel(CHANNEL, ID)
                wm.cancelUniqueWork(WORK).result.get()
            } else {
                manager.createNotificationChannel(NotificationChannel(
                    CHANNEL, "Daily motivation", NotificationManager.IMPORTANCE_LOW
                ).apply { description = "An optional daily reminder to take a deliberate break from scrolling." })
                check(manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != 0)
                val request = PeriodicWorkRequestBuilder<MotivationWorker>(2, TimeUnit.HOURS)
                    .setInitialDelay(value.delay(ZonedDateTime.now()), TimeUnit.MILLISECONDS).build()
                wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
                    .result.get()
                context.motivationData.edit { it[windowKey] = value.name }
            }
        }
        Unit
    }

    @SuppressLint("MissingPermission")
    suspend fun deliver(context: Context) = mutex.withLock {
        val prefs = context.motivationData.data.first()
        val window = ReminderWindow.entries.firstOrNull { it.name == prefs[windowKey] } ?: return@withLock
        val now = ZonedDateTime.now()
        val day = now.toLocalDate()
        if (!window.includes(now) || prefs[lastDay] == day.toEpochDay()) return@withLock
        val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL)?.importance == 0) return@withLock
        val message = MotivationPlan.quote(day)
        val tap = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java)
            .putExtra("route", "focus").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle("A moment for yourself")
            .setContentText(message).setContentIntent(tap).setAutoCancel(true)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message + "\nTap to open Focus."))
            .setOnlyAlertOnce(true).setTimeoutAfter(TimeUnit.HOURS.toMillis(4)).build()
        manager.notify(CHANNEL, ID, notice)
        context.motivationData.edit { it[lastDay] = day.toEpochDay() }
        Unit
    }
}

/** An inexact, user-enabled nudge. Android can defer work beyond the chosen window. */
class MotivationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        DailyMotivation.deliver(applicationContext)
        Result.success()
    } catch (_: SecurityException) {
        // Notification access may be revoked between the permission check and notify().
        Result.success()
    } catch (_: IOException) {
        if (runAttemptCount < 2) Result.retry() else Result.success()
    }
}
