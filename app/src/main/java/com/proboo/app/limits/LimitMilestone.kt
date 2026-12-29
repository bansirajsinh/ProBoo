package com.proboo.app.limits

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.proboo.app.MainActivity
import com.proboo.app.R

/** The on-screen banner works even with notifications off. One quiet notification
 * per package is updated in place, so long sessions do not fill the shade. */
internal object LimitMilestone {
    private const val CHANNEL = "limit-progress"
    private const val ID = 69146

    fun clear(context: Context, pkg: String) {
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(pkg, ID) }
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun post(context: Context, pkg: String, title: String, detail: String,
        currentMs: Long? = null, replaceOnly: Boolean = false) {
        // A notification failure must never interrupt the deadline or Home action.
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (!manager.areNotificationsEnabled()) return
            if (replaceOnly && manager.activeNotifications.none { it.tag == pkg && it.id == ID }) return
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "App limit progress",
                NotificationManager.IMPORTANCE_LOW))
            val go = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java)
                .putExtra("route", "limits").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notice = Notification.Builder(context, CHANNEL)
                .setContentTitle(title).setContentText(detail)
                .setStyle(Notification.BigTextStyle().bigText(detail))
                .setContentIntent(go).setAutoCancel(true).setTimeoutAfter(minOf(currentMs ?: 90_000L, 90_000L))
                .apply {
                    if (currentMs != null) {
                        setWhen(System.currentTimeMillis() + currentMs)
                        setUsesChronometer(true)
                        setChronometerCountDown(true)
                    }
                }
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true)
                .setSmallIcon(R.drawable.ic_notification).build()
            manager.notify(pkg, ID, notice)
        }
    }
}
