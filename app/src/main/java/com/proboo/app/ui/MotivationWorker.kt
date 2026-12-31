package com.proboo.app.ui

import android.annotation.SuppressLint
import androidx.datastore.preferences.core.booleanPreferencesKey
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
import androidx.datastore.preferences.preferencesDataStoreFile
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
    private val twiceKey = booleanPreferencesKey("twice_daily")
    private val lastSlot = longPreferencesKey("sent_slot")
    fun twiceDaily(context: Context) = context.motivationData.data.map { data ->
        data[twiceKey] ?: (data[windowKey] == ReminderWindow.MORNING.name)
    }
    private val lastDay = longPreferencesKey("sent_on")
    private val mutex = Mutex()

    fun setting(context: Context) = context.motivationData.data.map { data ->
        ReminderWindow.entries.firstOrNull { it.name == data[windowKey] }
    }

    private const val OFF = "OFF"
    private var initialized = false

    suspend fun ensureDefault(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (initialized) return@withLock
            val existed = context.preferencesDataStoreFile("daily_motivation").exists()
            val prefs = context.motivationData.data.first()
            val selection = initialMotivation(prefs[windowKey], existed || prefs[lastDay] != null)
            if (prefs[windowKey] == null) {
                context.motivationData.edit { it[windowKey] = selection?.name ?: OFF }
            }
            ReadingAlarm.plan(context, selection != null && (prefs[twiceKey] ?: (selection == ReminderWindow.MORNING)))
            if (selection != null) {
                val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
                // The preference is on even before Android grants notifications.
                // Retry on return from Settings without requesting permission here.
                if (!manager.areNotificationsEnabled()) return@withLock
                createChannel(manager)
                if (manager.getNotificationChannel(CHANNEL)?.importance == 0) return@withLock
                val request = PeriodicWorkRequestBuilder<MotivationWorker>(2, TimeUnit.HOURS)
                    .setInitialDelay(selection.delay(ZonedDateTime.now()), TimeUnit.MILLISECONDS).build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK, ExistingPeriodicWorkPolicy.KEEP, request).result.get()
            }
            initialized = true
        }
    }

    private fun createChannel(manager: NotificationManager) {
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, "Daily motivation", NotificationManager.IMPORTANCE_LOW
        ).apply { description = "Quiet readings at the times chosen in ProBoo." })
    }

    suspend fun schedule(context: Context, value: ReminderWindow?, twice: Boolean = false) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val wm = WorkManager.getInstance(context)
            val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
            if (value == null) {
                // Store opt-out first so even an already-started worker sees it.
                context.motivationData.edit { it[windowKey] = OFF }
                manager.cancel(CHANNEL, ID)
                wm.cancelUniqueWork(WORK).result.get()
            } else {
                createChannel(manager)
                check(manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != 0)
                val request = PeriodicWorkRequestBuilder<MotivationWorker>(2, TimeUnit.HOURS)
                    .setInitialDelay(value.delay(ZonedDateTime.now()), TimeUnit.MILLISECONDS).build()
                wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
                    .result.get()
                context.motivationData.edit {
                    it[windowKey] = value.name
                    it[twiceKey] = twice
                }
            }
            ReadingAlarm.plan(context, value != null && twice)
        }
        Unit
    }

    @SuppressLint("MissingPermission")
    suspend fun deliver(context: Context, now: ZonedDateTime = ZonedDateTime.now()) = mutex.withLock {
        val prefs = context.motivationData.data.first()
        val window = ReminderWindow.entries.firstOrNull { it.name == prefs[windowKey] } ?: return@withLock
        val day = now.toLocalDate()
        val twice = prefs[twiceKey] ?: (window == ReminderWindow.MORNING)
        val slot = ReadingShelf.slot(now)
        if (!shouldDeliver(now,window,twice,prefs[lastDay],prefs[lastSlot])) return@withLock
        val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL)?.importance == 0) return@withLock
        val reading = ReadingShelf.at(now)
        val message = reading.display
        val tap = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java)
            .putExtra("route", "readings").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(reading.credit)
            .setContentText(message).setContentIntent(tap).setAutoCancel(true)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message + "\n" + reading.book))
            .setOnlyAlertOnce(true).setTimeoutAfter(TimeUnit.HOURS.toMillis(4)).build()
        manager.notify(CHANNEL, ID, notice)
        context.motivationData.edit { it[lastDay] = day.toEpochDay(); it[lastSlot] = slot }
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
