package com.proboo.app.tasks

import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.proboo.app.data.ToneSettings
import com.proboo.app.ui.ProTheme
import com.proboo.app.ui.glass
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import java.time.LocalTime
import javax.inject.Inject

/** Opened by Android's alarm notification, never launched directly by a background service. */
@AndroidEntryPoint
class AlarmActivity : ComponentActivity() {
    @Inject lateinit var repo: TaskRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()
        setContent {
            val queue by repo.ringing.collectAsStateWithLifecycle()
            val current = queue.firstOrNull()
            if (current == null) {
                LaunchedEffect(Unit) { finish() }
            } else {
                ProTheme("Dark") {
                    AlarmView(repo, current, queue.size)
                }
            }
        }
    }
}

/** While ProBoo is already foreground, show the controls without a notification tap. */
@Composable
fun TaskAlarmPrompt(repo: TaskRepository) {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    if (state != Lifecycle.State.RESUMED) return
    val queue by repo.ringing.collectAsStateWithLifecycle()
    val current = queue.firstOrNull() ?: return
    val context = LocalContext.current
    if (context.callAudioActive()) return
    var minimized by remember(current.item.id, current.at) { mutableStateOf(false) }
    if (!minimized) {
        Dialog(
            onDismissRequest = { minimized = true },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            AlarmView(repo, current, queue.size)
        }
    }
}

@Composable
private fun AlarmView(repo: TaskRepository, ring: Ring, count: Int) {
    key(ring.item.id, ring.at) {
        val scope = rememberCoroutineScope()
        val ctx = LocalContext.current
        val owner = LocalLifecycleOwner.current
        val lock = remember(ctx) { ctx.getSystemService(KeyguardManager::class.java) }
        val formatter = taskTime(ToneSettings.use24(ctx))
        val item = ring.item
        val id = item.id
        val habit = item.habitKey != null
        val cs = MaterialTheme.colorScheme
        val styles = MaterialTheme.typography
        var clock by remember { mutableStateOf(LocalTime.now().format(formatter)) }
        var locked by remember { mutableStateOf(true) }
        var warning by remember { mutableStateOf<String?>(null) }
        val snoozeFailure by repo.snoozeFailure.collectAsStateWithLifecycle()
        var busy by remember { mutableStateOf(false) }
        val steps by remember(id) {
            repo.checklist(id).catch { warning = "Checklist unavailable. Try again in Tasks." }
        }.collectAsStateWithLifecycle(emptyList())
        LaunchedEffect(owner, formatter) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    while (true) {
                        clock = LocalTime.now().format(formatter)
                        locked = lock?.isKeyguardLocked != false || lock.isDeviceLocked
                        delay(1000)
                    }
                } finally {
                    locked = true
                }
            }
        }
        fun act(action: suspend () -> Unit) {
            if (busy) return
            busy = true
            warning = null
            scope.launch {
                try {
                    action()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    warning = "Couldn't save this change. Silence the alarm or try again."
                } finally {
                    busy = false
                }
            }
        }
        val glow = listOf(cs.primary.copy(alpha = .16f), cs.secondary.copy(alpha = .05f), Color.Transparent)
        Box(Modifier.fillMaxSize().background(cs.background).background(Brush.radialGradient(glow))
            .safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = 20.dp)) {
                // Keep silence reachable while a long checklist scrolls.
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Alarm, null, Modifier.size(36.dp)
                        .background(cs.primary.copy(alpha = .13f), CircleShape).padding(7.dp), tint = cs.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("ProBoo", Modifier.weight(1f), color = cs.onBackground, style = styles.titleMedium)
                    TextButton(onClick = { act { repo.silence(id, at = ring.at) } }) {
                        Text(if (ring.before) "Silence early alert" else "Silence")
                    }
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(when {
                        ring.before -> "EARLY REMINDER"
                        habit -> "HABIT ALARM"
                        else -> "TASK ALARM"
                    }, color = cs.primary, style = styles.labelLarge)
                    Text(clock, style = styles.displayMedium, color = cs.onBackground, textAlign = TextAlign.Center)
                    Column(Modifier.fillMaxWidth().glass().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(item.title, style = styles.headlineSmall, color = cs.onSurface)
                        val time = if (ring.before) ring.alarm.time else ring.at
                        Text("Alarm · ${time.label()}", color = cs.primary, style = styles.titleSmall)
                        if (!habit && item.due != time) Text("Due · ${item.due.label()}",
                            color = cs.onSurfaceVariant, style = styles.bodyMedium)
                        if (!locked && !habit) {
                            Text(listOf(item.category, priorities[item.priority], item.cycle)
                                .filter { it.isNotBlank() && it != "Once" }.joinToString("   ·   "),
                                style = styles.labelLarge, color = cs.onSurfaceVariant)
                            if (item.description.isNotBlank()) {
                                Text(item.description, style = styles.bodyMedium, color = cs.onSurface)
                            }
                        }
                        if (steps.isNotEmpty()) {
                            val done = steps.count { it.done }
                            Text("$done of ${steps.size} steps complete", style = styles.titleSmall, color = cs.onSurface)
                            LinearProgressIndicator(progress = { done.toFloat() / steps.size },
                                modifier = Modifier.fillMaxWidth())
                            if (!locked) steps.forEach { step ->
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .toggleable(value = step.done, enabled = !busy, role = Role.Checkbox) {
                                        act { repo.step(step) }
                                    }, verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(step.done, null)
                                    Spacer(Modifier.width(12.dp))
                                    Text(step.title, color = cs.onSurface)
                                }
                            }
                        }
                        if (locked) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                                Spacer(Modifier.width(8.dp))
                                Text("Phone locked · Private details hidden", style = styles.labelMedium,
                                    color = cs.onSurfaceVariant)
                            }
                        }
                    }
                    if (count > 1) Text("${count - 1} more waiting", color = cs.primary)
                    Text(if (ring.before) "Silence keeps the scheduled alarm. Completing cancels it."
                        else "Silence leaves this unfinished. Rings up to ${ring.alarm.maxMinutes} min.",
                        textAlign = TextAlign.Center, color = cs.onSurfaceVariant, style = styles.bodyMedium)
                    warning?.let { Text(it, color = cs.error) }
                    snoozeFailure?.takeIf { it.first == id }?.let { Text(it.second, color = cs.error) }
                }
                Column(Modifier.fillMaxWidth().heightIn(max = 200.dp)
                    .verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { act { repo.setDone(id, true, ring.at) } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp), enabled = !busy
                    ) {
                        Checkbox(false, null, colors = CheckboxDefaults.colors(uncheckedColor = cs.onPrimary))
                        Spacer(Modifier.width(12.dp))
                        Text(if (habit) "Check in & stop alarm" else "Complete task & stop alarm")
                    }
                    if (!ring.before) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (mins in listOf(5, 10)) {
                            OutlinedButton(
                                onClick = { act { repo.silence(id, mins, at = ring.at) } },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                enabled = !busy, contentPadding = PaddingValues(8.dp)
                            ) { Text("Snooze $mins min", textAlign = TextAlign.Center) }
                        }
                    }
                }
            }
        }
    }
}
