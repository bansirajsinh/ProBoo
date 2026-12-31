package com.proboo.app.ui

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.*
import com.proboo.app.widgets.QuoteWidget
import com.proboo.app.widgets.WidgetUpdates
import java.time.ZonedDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal fun shouldDeliver(now: ZonedDateTime, window: ReminderWindow, twice: Boolean,
    lastDay: Long?, lastSlot: Long?): Boolean {
    val today = now.toLocalDate().toEpochDay()
    if (!twice) return window.includes(now) && lastDay != today
    if (now.hour !in 8..10 && now.hour !in 20..22) return false
    if (lastDay == today && lastSlot == null && now.hour < 20) return false
    return lastSlot != ReadingShelf.slot(now)
}

/** A quiet, inexact wakeup shared by the reading widget and both delivery windows. */
class ReadingAlarm : BroadcastReceiver() {
    companion object {
        private fun alarm(c: Context) = PendingIntent.getBroadcast(c, 12035,
            Intent(c,ReadingAlarm::class.java).setAction("com.proboo.app.READING"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        private fun pinned(c: Context) = AppWidgetManager.getInstance(c)
            .getAppWidgetIds(ComponentName(c, QuoteWidget::class.java)).isNotEmpty()
        fun plan(c: Context, notify: Boolean) {
            if (notify || pinned(c)) arm(c) else c.getSystemService(AlarmManager::class.java).cancel(alarm(c))
        }
        fun arm(c: Context) {
            val time = ReadingShelf.next(ZonedDateTime.now()).toInstant().toEpochMilli()
            c.getSystemService(AlarmManager::class.java)
                .setWindow(AlarmManager.RTC_WAKEUP, time, 600000L, alarm(c))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            "com.proboo.app.READING", Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED -> Unit
            else -> return
        }
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val twice = DailyMotivation.setting(app).first()!=null && DailyMotivation.twiceDaily(app).first()
                plan(app,twice)
                if (twice) DailyMotivation.deliver(app)
                WidgetUpdates.update(app)
            } catch (error: Exception) {
                android.util.Log.w("ProBoo", "Reading refresh deferred", error)
            } finally { pending.finish() }
        }
    }
}
