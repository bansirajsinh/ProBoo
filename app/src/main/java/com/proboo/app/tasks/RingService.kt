package com.proboo.app.tasks

import android.app.*
import android.content.Intent
import android.media.*
import android.net.Uri
import android.os.*
import com.proboo.app.R
import com.proboo.app.data.ToneSettings
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

private const val PLAYER = 63110
private const val ALERT_A = 63111
private const val ALERT_B = 63112
private const val PLAYBACK_CHANNEL = "alarm-playback"

internal fun android.content.Context.callAudioActive(): Boolean {
    val mode = getSystemService(AudioManager::class.java)?.mode
    return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION ||
        mode == AudioManager.MODE_RINGTONE
}

// Alarms are queued, never mixed. Each task gets its own actions and fresh safety timeout.
@AndroidEntryPoint
class RingService : Service() {
    @Inject lateinit var repo: TaskRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private var player: MediaPlayer? = null
    private var timeout: Job? = null
    private var active: Ring? = null
    private var alertId = ALERT_A
    private var loading = 0
    private var foreground = false
    private val notices by lazy { requireNotNull(getSystemService(NotificationManager::class.java)) }
    @Suppress("DEPRECATION")
    private val vibrator by lazy {
        if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
        else getSystemService(Vibrator::class.java)
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        notices.createNotificationChannel(NotificationChannel(
            PLAYBACK_CHANNEL, "Alarm playback", NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            enableVibration(false)
        })
        notices.cancel(ALERT_A)
        notices.cancel(ALERT_B)
        scope.launch {
            repo.ringing.collect { queue ->
                if (foreground) show(queue)
            }
        }
    }

    // Foreground service status has its own quiet channel. The urgent notification
    // must be a fresh post once the task, permissions and delivery phase are verified.
    private fun playback(): Notification {
        val open = PendingIntent.getActivity(this, 938, Intent(this, AlarmActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), FLAGS)
        val status = Notification.Builder(this, PLAYBACK_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentTitle("ProBoo alarm playback").setContentIntent(open)
        if (Build.VERSION.SDK_INT >= 31) {
            status.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return status.build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foreground) {
            runCatching { startForeground(PLAYER, playback()) }
                .onFailure {
                    repo.error.value = "Android stopped alarm playback. Review alarm access."
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
            foreground = true
        }
        loading++
        scope.launch {
            try {
                if (intent?.action == RING) {
                    repo.trigger(intent.getLongExtra("id", -1), intent.getLongExtra("time", -1), true,
                        intent.getBooleanExtra("before", false))
                }
            } catch (_: Exception) {
                repo.error.value = "Alarm could not start. Review device storage and alarm permissions."
            } finally {
                loading--
                if (foreground) show(repo.ringing.value)
            }
        }
        return START_NOT_STICKY
    }

    @android.annotation.SuppressLint("MissingPermission") // TaskRepository verifies notifications at delivery.
    private fun show(queue: List<Ring>) {
        val p = queue.firstOrNull()
        if (p == null) {
            releaseSound()
            active = null
            notices.cancel(alertId)
            if (loading == 0) {
                foreground = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }
        if (active == p) return
        val inCall = callAudioActive()
        val id = p.item.id
        val info = p.alarm
        val open = PendingIntent.getActivity(this, 938,
            Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), FLAGS)
        val safety = info.maxMinutes.coerceIn(1, 30) * 60000L
        val remaining = if (p.before) minOf(safety, info.time - System.currentTimeMillis()) else safety
        if (remaining <= 0L) {
            scope.launch { repo.silence(id, at = p.at) }
            return
        }
        val notification = Notification.Builder(this, RING_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(Notification.CATEGORY_ALARM).setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setTimeoutAfter(remaining).setWhen(p.at)
            .setContentTitle(p.item.title)
            .setContentText(when {
                inCall -> "Call in progress · alarm silenced"
                p.before -> "5 minutes early · silence to keep the main alarm"
                queue.size > 1 -> "${queue.size} alarms · tap to manage"
                else -> "Tap to manage alarm"
            })
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Complete", command(COMPLETE, id, p.at)).build())
        if (!p.before) notification.addAction(Notification.Action.Builder(null,
            "5 min", command(NAP, id, p.at)).build())
        notification.addAction(Notification.Action.Builder(null, "Silence", command(STOP, id, p.at)).build())
        val high = (notices.getNotificationChannel(RING_CHANNEL)?.importance ?: 0) >=
            NotificationManager.IMPORTANCE_HIGH
        if (!inCall && high && (Build.VERSION.SDK_INT < 34 || notices.canUseFullScreenIntent())) {
            notification.setFullScreenIntent(open, true)
        }
        releaseSound()
        notices.cancel(alertId)
        alertId = if (alertId == ALERT_A) ALERT_B else ALERT_A
        try {
            notices.notify(alertId, notification.build())
        } catch (_: RuntimeException) {
            // Special access may change while the alert is being composed.
            try {
                notices.notify(alertId, notification.build().apply { fullScreenIntent = null })
            } catch (_: RuntimeException) {
                releaseSound()
                scope.launch { repo.silence(id, note = "Playback blocked by Android", at = p.at) }
                return
            }
        }
        active = p
        timeout = scope.launch {
            delay(remaining)
            repo.silence(id, note = "Silenced at safety limit", at = p.at)
        }
        if (inCall) return
        if (info.vibrate) {
            runCatching {
                val effect = VibrationEffect.createWaveform(longArrayOf(0, 500, 600, 250, 1300), 0)
                if (Build.VERSION.SDK_INT >= 33) {
                    vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(effect, attributes)
                }
            }.onFailure { repo.error.value = "Vibration is unavailable." }
        }
        play(ToneSettings.uri(this).takeIf { it.isNotEmpty() }?.let(Uri::parse))
    }

    private fun play(custom: Uri?) {
        val audio = MediaPlayer()
        player = audio
        fun onFailure() {
            if (player !== audio) return
            player = null
            audio.release()
            if (custom != null) play(null)
            else repo.error.value = "No alarm tone available. Choose a tone in Android settings."
        }
        try {
            audio.setAudioAttributes(attributes)
            audio.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            audio.isLooping = true
            val source = custom
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: throw IllegalStateException("No alarm tone available")
            audio.setDataSource(this, source)
            audio.setOnPreparedListener {
                if (player === it) runCatching { it.start() }.onFailure { onFailure() }
            }
            audio.setOnErrorListener { _, _, _ -> onFailure(); true }
            audio.prepareAsync()
        } catch (_: Exception) {
            onFailure()
        }
    }

    private fun releaseSound() {
        timeout?.cancel()
        player?.release()
        player = null
        vibrator?.cancel()
    }

    override fun onDestroy() {
        releaseSound()
        scope.cancel()
        notices.cancel(alertId)
        super.onDestroy()
    }
}

