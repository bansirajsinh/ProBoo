package com.proboo.app.focus

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.proboo.app.R
import com.proboo.app.data.ToneSettings
import kotlinx.coroutines.flow.MutableStateFlow

internal fun FocusSession.readyForAlarm(id: Long): Boolean =
    this.id == id && finished == null && status == "REVIEW" && kind != "Stopwatch" &&
        target > 0 && elapsed >= target

/** Used under the repository's session lock, off the UI thread. */
internal class FocusAlerts(private val context: Context) {
    private val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
    private val prefs by lazy { context.getSharedPreferences("focus_alerts", Context.MODE_PRIVATE) }
    val visible = MutableStateFlow<Long?>(null)

    // Persist the intent to notify before the database transition. A restart can
    // recover a just-finished alarm, but an older review must never ring again.
    @SuppressLint("ApplySharedPref")
    fun prepare(id: Long) {
        prefs.edit().putLong("pending", id).putLong("when", System.currentTimeMillis()).commit()
    }

    fun silence(id: Long) {
        if (visible.value != id) return
        visible.value = null
        manager.cancel(TAG, NUMBER)
        prefs.edit().putLong("silenced", id).apply()
    }

    fun clear() {
        visible.value = null
        manager.cancel(TAG, NUMBER)
    }

    private fun alarmSound(): Uri? {
        val selected = ToneSettings.uri(context)
        val uri = Uri.parse(selected)
        if (uri.scheme == "content" && runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true }
        }.getOrNull() == true) return uri
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    @SuppressLint("MissingPermission")
    fun show(s: FocusSession, justFinished: Boolean): String? {
        if (!s.readyForAlarm(s.id) || prefs.getLong("silenced", -1L) == s.id) return null
        if (!justFinished) {
            if (manager.activeNotifications.any { it.tag == TAG && it.id == NUMBER }) {
                visible.value = s.id
                return null
            }
            val lag = System.currentTimeMillis() - prefs.getLong("when", 0L)
            if (prefs.getLong("pending", -1L) != s.id || lag !in 0L..120_000L) return null
        }
        visible.value = s.id
        val disabled = "Timer complete. Check notification access and the timer alarm channel."
        if (!manager.areNotificationsEnabled()) return disabled
        val sound = alarmSound()
        // Android channel sounds are immutable. A changed ringtone needs another channel.
        val channelId = "focus_alarm_v2_${s.vibrate}_${sound.toString().hashCode()}"
        val channel = NotificationChannel(channelId,
            if (s.vibrate) "Timer alarms with vibration" else "Timer alarms without vibration",
            NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Focus and break completion · ${ToneSettings.title(context)}"
            enableVibration(s.vibrate)
            setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        }
        manager.createNotificationChannel(channel)
        if (manager.getNotificationChannel(channelId)?.importance == NotificationManager.IMPORTANCE_NONE)
            return disabled

        val token = Uri.parse("proboo://focus/completed/${s.id}")
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val view = PendingIntent.getActivity(context, 7135, Intent(context, FocusAlarmActivity::class.java)
            .setData(token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val silence = PendingIntent.getBroadcast(context, 7136, Intent(context, FocusReceiver::class.java)
            .setAction(SILENCE).setData(token), flags)
        val notice = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setContentTitle(if (s.kind == "Break") "Break complete" else "Focus complete")
            .setContentText("${s.target / FocusMath.MIN} min · Tap to review your timer.")
            .setContentIntent(view)
            .setDeleteIntent(silence)
            .addAction(R.drawable.ic_notification, "Review", view)
            .addAction(R.drawable.ic_notification, "Silence", silence)
        val allowFullScreen = Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()
        if (allowFullScreen) notice.setFullScreenIntent(view, true)
        try {
            manager.notify(TAG, NUMBER, notice.build())
        } catch (e: SecurityException) {
            if (!allowFullScreen || !manager.areNotificationsEnabled()) throw e
            // Special access can be revoked between checking and posting.
            val fallback = notice.build().apply { fullScreenIntent = null }
            manager.notify(TAG, NUMBER, fallback)
        }
        prefs.edit().remove("pending").apply()
        return null
    }

    companion object {
        const val SILENCE = "com.proboo.app.focus.SILENCE"
        private const val TAG = "proboo_focus"
        private const val NUMBER = 1
    }
}
