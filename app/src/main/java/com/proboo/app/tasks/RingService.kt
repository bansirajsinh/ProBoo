package com.proboo.app.tasks

import android.app.*
import android.content.Intent
import android.media.*
import android.net.Uri
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.proboo.app.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

private const val PLAYER = 63110
private const val LOADING = 63111

// Alarms are queued, never mixed. Each task gets its own actions and fresh safety timeout.
@AndroidEntryPoint
class RingService : Service() {
    @Inject lateinit var repo: TaskRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private var player: MediaPlayer? = null
    private var timeout: Job? = null
    private var active: Plan? = null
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
        scope.launch {
            repo.ringing.collect { queue ->
                if (foreground) show(queue)
            }
        }
    }

    private fun base() = Notification.Builder(this, RING_CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setCategory(Notification.CATEGORY_ALARM)
        .setVisibility(Notification.VISIBILITY_PRIVATE).setOngoing(true)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foreground) {
            runCatching { startForeground(LOADING, base().setContentTitle("ProBoo alarm").build()) }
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
                    repo.trigger(intent.getLongExtra("id", -1), intent.getLongExtra("time", -1), true)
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

    private fun show(queue: List<Plan>) {
        val p = queue.firstOrNull()
        if (p == null) {
            releaseSound()
            active = null
            if (loading == 0) {
                foreground = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }
        val newAlarm = active != p
        val id = p.item.id
        val info = p.alarm ?: return
        val open = PendingIntent.getActivity(this, 938,
            Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS)
        val notification = base()
            .setContentTitle(p.item.title)
            .setContentText(if (queue.size == 1) "Tap to manage alarm" else "${queue.size} alarms · tap to manage")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Complete", command(COMPLETE, id)).build())
            .addAction(Notification.Action.Builder(null, "5 min", command(NAP, id)).build())
            .addAction(Notification.Action.Builder(null, "Silence", command(STOP, id)).build())
        if (newAlarm && (Build.VERSION.SDK_INT < 34 || notices.canUseFullScreenIntent())) {
            notification.setFullScreenIntent(open, true)
        }
        try {
            startForeground(PLAYER, notification.build())
            notices.cancel(LOADING)
        } catch (_: RuntimeException) {
            releaseSound()
            scope.launch { repo.silence(id, note = "Playback blocked by Android") }
            return
        }
        if (!newAlarm) return
        releaseSound()
        active = p
        timeout = scope.launch {
            delay(info.maxMinutes.coerceIn(1, 30) * 60000L)
            repo.silence(id, note = "Silenced at safety limit")
        }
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
        play(info.sound.takeIf { it.isNotEmpty() }?.let(Uri::parse))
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
            audio.setDataSource(this, custom ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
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
        notices.cancel(LOADING)
        super.onDestroy()
    }
}

@AndroidEntryPoint
class AlarmActivity : ComponentActivity() {
    @Inject lateinit var repo: TaskRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val queue by repo.ringing.collectAsStateWithLifecycle()
            val p = queue.firstOrNull()
            if (p == null) {
                LaunchedEffect(Unit) { finish() }
                return@setContent
            }
            val id = p.item.id
            var clock by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                while (true) {
                    clock = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                    delay(1000)
                }
            }
            MaterialTheme(colorScheme = darkColorScheme(
                background = Color(0xFF0B1014), surface = Color(0xFF141C22),
                primary = Color(0xFFA8F078), onPrimary = Color(0xFF0B1014)
            )) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                    ) {
                        Text("PROBOO    /    ALARM", color = MaterialTheme.colorScheme.primary)
                        Text(clock, style = MaterialTheme.typography.displayLarge)
                        Text(p.item.title, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium)
                        if (queue.size > 1) Text("${queue.size - 1} more waiting")
                        Text("Rings up to ${p.alarm?.maxMinutes} min")
                        Button(
                            { act { repo.setDone(id, true) } },
                            Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        ) {
                            Checkbox(false, null, colors = CheckboxDefaults.colors(
                                uncheckedColor = MaterialTheme.colorScheme.onPrimary))
                            Spacer(Modifier.width(12.dp))
                            Text("Complete task & stop alarm")
                        }
                        for (mins in listOf(5, 10)) {
                            OutlinedButton({ act { repo.silence(id, mins) } }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("Snooze $mins minutes")
                            }
                        }
                        TextButton({ act { repo.silence(id) } }, Modifier.heightIn(min = 48.dp)) {
                            Text("Emergency silence · leave incomplete")
                        }
                    }
                }
            }
        }
    }

    private fun act(action: suspend () -> Unit) {
        lifecycleScope.launch {
            runCatching { action() }.onFailure {
                repo.error.value = "Could not save this task. Check storage."
            }
        }
    }
}

