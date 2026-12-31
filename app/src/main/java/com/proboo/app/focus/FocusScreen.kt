package com.proboo.app.focus

import com.proboo.app.ui.GlassField

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterOutline as FilledTonalButton
import com.proboo.app.ui.WaterIcon as IconButton
import com.proboo.app.ui.WaterChip as FilterChip
import com.proboo.app.ui.WaterDialog as AlertDialog
import android.app.AlarmManager
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.proboo.app.limits.LimitRepository
import com.proboo.app.data.ToneSettings
import com.proboo.app.ui.glass
import kotlinx.coroutines.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

internal val SoftCorner = RoundedCornerShape(24.dp)
internal val gap = com.proboo.app.ui.sectionSpacing
internal val pad = PaddingValues(horizontal = 20.dp, vertical = 16.dp)
internal val page = Modifier.fillMaxSize().imePadding()

internal fun duration(ms: Long): String {
    val sec = ms.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%02d:%02d", sec / 60, sec % 60)
}

@Composable
internal fun timestamp(ms: Long): String {
    val pattern = if (ToneSettings.use24(LocalContext.current)) "d MMM  ·  HH:mm" else "d MMM  ·  h:mm a"
    val formatter = remember(pattern, Locale.getDefault()) { DateTimeFormatter.ofPattern(pattern) }
    return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(formatter)
}

@Composable
internal fun SurfaceSection(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth().glass(), shape = SoftCorner, color = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.padding(20.dp), verticalArrangement = com.proboo.app.ui.controlSpacing, content = content)
    }
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Action(
    icon: ImageVector, title: String, detail: String = "", click: () -> Unit
) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = click)
        .heightIn(min = 52.dp).padding(4.dp),
        horizontalArrangement = gap, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (detail.isNotBlank()) Hint(detail)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun NumberField(label: String, text: String, change: (String) -> Unit) {
    GlassField(text, { if (it.length <= 3 && it.all(Char::isDigit)) change(it) },
        label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(16.dp))
}

@Composable
internal fun rememberAction(repo: FocusRepository): (suspend () -> Unit) -> Unit {
    val scope = rememberCoroutineScope()
    return remember(repo, scope) {
        { action ->
            scope.launch {
                try {
                    action()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    repo.warnings.value = "Could not save. Check storage space and try again."
                }
            }
            Unit
        }
    }
}

@Composable
internal fun WarmNotice(text: String, dismiss: () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
            IconButton(onClick = dismiss) { Icon(Icons.Outlined.Close, "Dismiss") }
        }
    }
}

@Composable
fun FocusScreen(
    repo: FocusRepository, limits: LimitRepository, active: Boolean, permissions: () -> Unit,
    task: Pair<Long, String>?, wallet: Boolean, consumed: () -> Unit
) {
    var showWallet by rememberSaveable { mutableStateOf(wallet) }
    var taskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var goal by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf("25") }
    var kind by rememberSaveable { mutableStateOf("Work") }
    var custom by rememberSaveable { mutableStateOf(false) }
    var vibrate by rememberSaveable { mutableStateOf(true) }
    var noise by rememberSaveable { mutableStateOf(false) }
    var pkg by rememberSaveable { mutableStateOf<String?>(null) }
    var picker by rememberSaveable { mutableStateOf("") }
    var report by rememberSaveable { mutableStateOf("") }
    val session by repo.current.collectAsStateWithLifecycle(null)
    val history by repo.sessions.collectAsStateWithLifecycle(emptyList())
    val balance by repo.balance.collectAsStateWithLifecycle(0)
    val policy by repo.policy.collectAsStateWithLifecycle(RewardPolicy())
    val warning by repo.warnings.collectAsStateWithLifecycle()
    val apps by limits.apps.collectAsStateWithLifecycle()
    val rules by limits.rules.collectAsStateWithLifecycle(emptyList())
    val excluded = rules.filter { it.focusBlock && it.category != "Essential" }.map { it.pkg }.toSet()
    val targetApp = apps.firstOrNull { it.pkg == pkg }
    val runAction = rememberAction(repo)
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var alertHint by remember { mutableStateOf("") }
    LaunchedEffect(lifecycle, repo) {
        lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            repo.restore()
            alertHint = when {
                context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() != true ->
                    "Notifications are off. Open access settings for completion alerts."
                Build.VERSION.SDK_INT >= 31 && context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() != true ->
                    "Without exact alarm access, background alerts may be late."
                Build.VERSION.SDK_INT >= 34 && context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() != true ->
                    "Allow full-screen alarms for a lock-screen timer review. Notifications still work without it."
                else -> ""
            }
            limits.refresh()
        }
    }
    LaunchedEffect(wallet, task) {
        if (wallet || task != null) {
            showWallet = wallet
            if (task != null) {
                taskId = task.first
                goal = task.second.take(200)
                kind = "Work"
                minutes = "25"
                custom = false
            }
            consumed()
        }
    }
    if (showWallet) {
        BackHandler { showWallet = false }
        Wallet(repo, limits, active, permissions) { showWallet = false }
        return
    }
    val current = session
    val stopwatch = kind == "Stopwatch"
    val length = if (stopwatch) 0 else minutes.toIntOrNull() ?: 0
    val valid = (stopwatch || length in 1..480) &&
        (kind != "Work" || pkg == null || (active && targetApp != null && pkg !in excluded && goal.isNotBlank()))
    val streak = remember(history) {
        val days = history.filter { it.status == "DONE" && it.kind != "Break" }
            .mapNotNull { it.finished?.dayKey() }.toSet()
        var date = LocalDate.now()
        if (date.toString() !in days) date = date.minusDays(1)
        var count = 0
        while (date.toString() in days) { count++; date = date.minusDays(1) }
        count
    }
    if (picker.isNotBlank()) {
        AppDialog(limits, picker == "Blocklist", excluded, rules.filter { it.category == "Essential" }.map { it.pkg }.toSet(),
            onDismiss = { picker = "" },
            choose = { pkg = it; picker = "" },
            toggle = { app -> runAction { limits.setFocusBlock(app, app !in excluded) } })
    }
    if (noise && current?.since != null) AmbientSound {
        noise = false
        repo.warnings.value = "Audio is unavailable. Your timer is still running."
    }
    LazyColumn(page, contentPadding = pad, verticalArrangement = gap) {
        item("wallet") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (streak > 0) "$streak day streak" else "One thing at a time",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                FilledTonalButton(onClick = { showWallet = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Outlined.Toll, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Rewards · $balance min")
                }
            }
        }
        warning?.let { item("warning") { WarmNotice(it) { repo.warnings.value = null } } }
        item("notice") {
            AnimatedContent(report, label = "Reward earned") {
                if (it.isNotBlank()) WarmNotice(it) { report = "" }
            }
        }
        if (current != null) {
            item("timer") {
                CurrentSession(current, active, repo, permissions, noise, { noise = !noise }, runAction) { summary ->
                    if (current.taskId == taskId) {
                        taskId = null
                        goal = ""
                    }
                    report = summary
                }
            }
            if (taskId != null && current.taskId != taskId) item {
                Hint("“$goal” is ready for your next session. Finish this one first.")
            }
        } else {
            item("setup") {
                SurfaceSection {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = gap) {
                        listOf("Work", "Break", "Stopwatch").forEach { option ->
                            FilterChip(selected = kind == option, onClick = {
                                kind = option
                                minutes = if (kind == "Break") "5" else "25"
                                custom = false
                            }, label = { Text(option) })
                        }
                    }
                    FocusDial(length * FocusMath.MIN, 0L, kind)
                    if (!stopwatch) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val options = if (kind == "Work") listOf("25", "50", "90") else listOf("5", "15")
                            options.forEach { n ->
                                FilterChip(selected = !custom && minutes == n, label = { Text("${n}m") },
                                    onClick = { minutes = n; custom = false })
                            }
                            FilterChip(selected = custom, label = { Text("Custom") }, onClick = { custom = true })
                        }
                        if (custom) NumberField("Minutes (1–480)", minutes) { minutes = it }
                    }
                    if (kind != "Break") {
                        if (taskId != null) {
                            WarmNotice("Linked to a task") { taskId = null }
                        }
                        GlassField(goal, { goal = it.take(200) }, Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp), maxLines = 4,
                            label = { Text(if (pkg != null && kind == "Work") "Work objective" else "Objective (optional)") },
                            placeholder = { Text("What will you finish?") })
                    }
                    if (kind == "Work") {
                        Action(Icons.Outlined.Apps, targetApp?.label ?: if (pkg != null) "Choose another app" else "Link a work app",
                            when {
                                pkg == null -> "Optional · track intentional use to earn rewards"
                                pkg in excluded -> "Remove this app from your blocklist first"
                                else -> "Only foreground time counts · ${policy.awardMinutes} min per ${policy.blockMinutes} min of work"
                            }) { picker = "Work" }
                        if (pkg != null && !active) {
                            TextButton(onClick = permissions) { Text("Enable monitoring to track this app") }
                        }
                    }
                    Button(enabled = valid, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), onClick = {
                        val selected = targetApp.takeIf { kind == "Work" }
                        runAction {
                            report = ""
                            repo.start(kind, length, if (kind == "Break") "" else goal, taskId.takeIf { kind != "Break" },
                                selected?.pkg, selected?.label.orEmpty(), vibrate)
                        }
                    }) {
                        Icon(Icons.Outlined.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(when (kind) { "Break" -> "Start break"; "Stopwatch" -> "Start stopwatch"; else -> "Start focus" })
                    }
                }
            }
            item("options") {
                SurfaceSection {
                    Action(Icons.Outlined.DoNotDisturbOn, "Distraction blocklist",
                        if (!active) "Monitoring is off" else "${excluded.size} apps during work") { picker = "Blocklist" }
                    SwitchRow("Vibrate on completion", vibrate) { vibrate = it }
                    SwitchRow("Soft noise on this screen", noise) { noise = it }
                }
            }
        }
        if (alertHint.isNotEmpty() || (!active && excluded.isNotEmpty())) item("access") {
            Action(Icons.Outlined.Notifications, "Check access",
                alertHint.ifBlank { "Enable monitoring to block distractions" }, permissions)
        }
        item("sessions") {
            Text("Focus history", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge)
            if (history.none { it.finished != null }) Hint("Finished sessions and outcomes will appear here.")
        }
        items(history.filter { it.finished != null }, key = { it.id }) { s ->
            SurfaceSection {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                    Column(Modifier.weight(1f)) {
                        Text(s.objective, style = MaterialTheme.typography.titleMedium)
                        Hint(timestamp(s.started) + if (s.label.isBlank()) "" else " · " + s.label)
                    }
                    Text(duration(s.elapsed), color = MaterialTheme.colorScheme.primary)
                }
                Hint((if (s.status == "DONE") "Completed" else "Stopped") + " · ${s.interruptions} interruptions")
                if (s.outcome.isNotBlank()) Text(s.outcome)
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onCheckedChange = change, modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
private fun CurrentSession(
    s: FocusSession, active: Boolean, repo: FocusRepository, permissions: () -> Unit,
    noise: Boolean, toggleNoise: () -> Unit, runAction: (suspend () -> Unit) -> Unit, done: (String) -> Unit
) {
    val review = s.status == "REVIEW"
    val paused = s.status == "PAUSED"
    val stopwatch = s.kind == "Stopwatch"
    var outcome by rememberSaveable(s.id) { mutableStateOf("") }
    var confirmStop by rememberSaveable(s.id) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val finish: (Boolean) -> Unit = { confirm ->
        if (!saving) {
            saving = true
            runAction {
                try {
                    val earned = repo.finish(s.id, outcome, confirm)
                    done(when {
                        earned > 0 -> "You earned $earned min · Ready to spend in Rewards."
                        confirm && s.pkg != null -> "Session saved. No credit beyond complete work blocks or the daily cap."
                        confirm -> "Session complete · " + duration(s.measured(SystemClock.elapsedRealtime()))
                        else -> "Stopped · Session saved to history."
                    })
                    if (s.vibrate) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                } finally { saving = false }
            }
        }
    }
    if (confirmStop) AlertDialog(onDismissRequest = { confirmStop = false },
        title = { Text("End this session?") }, text = { Text("Your time will be logged without a reward.") },
        dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Keep session") } },
        confirmButton = { TextButton(onClick = { confirmStop = false; finish(false) }) { Text("End now") } })
    SurfaceSection {
        Text(s.objective, style = MaterialTheme.typography.titleLarge)
        val label = when {
            review -> "Complete"
            paused -> "Paused"
            s.since == null -> "Waiting for app"
            else -> s.kind
        }
        LiveDial(s, label)
        Hint("${s.interruptions} interruptions" + if (s.pkg == null) "" else " · ${s.label}")
        if (review) {
            if (s.kind != "Break") GlassField(outcome, { outcome = it.take(500) }, Modifier.fillMaxWidth(),
                label = { Text("What did you finish?") }, maxLines = 6, shape = RoundedCornerShape(16.dp))
            Button(onClick = { finish(true) }, enabled = !saving && (s.pkg == null || outcome.isNotBlank()),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(if (s.pkg == null) "Finish" else "Confirm outcome")
            }
            if (s.pkg != null) TextButton(onClick = { confirmStop = true }) { Text("End without reward") }
        } else {
            if (s.pkg != null && !paused) {
                Hint("Only unlocked time in ${s.label} counts. Switching away pauses this timer.")
                if (!active) TextButton(onClick = permissions) { Text("Restore monitoring") }
                else Button(onClick = {
                    val launch = context.packageManager.getLaunchIntentForPackage(s.pkg)
                    if (launch == null || runCatching { context.startActivity(launch) }.isFailure)
                        repo.warnings.value = "Can't launch this app. Check that it's still installed."
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Open ${s.label}") }
            }
            Row(horizontalArrangement = gap) {
                FilledTonalButton(onClick = { runAction { repo.pause(s.id, !paused) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(if (paused) "Resume" else "Pause") }
                OutlinedButton(onClick = { if (stopwatch) finish(true) else confirmStop = true },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(if (stopwatch) "Finish" else "End") }
            }
            SwitchRow("Soft noise on this screen", noise) { toggleNoise() }
        }
    }
}

@Composable
private fun LiveDial(s: FocusSession, label: String) {
    val owner = LocalLifecycleOwner.current
    var tick by remember(s) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(owner, s) {
        if (s.since != null) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                tick = SystemClock.elapsedRealtime()
                delay(1_000L - ((tick - s.since).coerceAtLeast(0) % 1_000L))
            }
        }
    }
    FocusDial(s.target, s.measured(tick), label)
}

@Composable
private fun FocusDial(target: Long, elapsed: Long, label: String) {
    val ms = if (target == 0L) elapsed else (target - elapsed + 999).coerceAtLeast(0)
    val fraction = if (target == 0L) (elapsed % FocusMath.MIN) / 60000f else elapsed.toFloat() / target
    val progress by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(230), label = "Time")
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 272.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            val dialWidth = maxWidth.value
            Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                val w = 9.dp.toPx()
                val radius = size.minDimension / 2 - w
                val start = Offset(center.x - radius, center.y - radius)
                val rect = Size(radius * 2, radius * 2)
                drawCircle(muted, radius, style = Stroke(w))
                drawArc(primary, -90f, progress * 360, false, start, rect, style = Stroke(w, cap = StrokeCap.Round))
                repeat(60) { n ->
                    val angle = (n * PI / 30 - PI / 2)
                    val d = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    drawLine(if (n % 5 == 0) primary else muted,
                        center + d * (radius - w * 1.45f), center + d * (radius - w * if (n % 5 == 0) 2.2f else 1.8f),
                        1.4.dp.toPx(), StrokeCap.Round)
                }
            }
            Column(Modifier.fillMaxWidth(0.72f), horizontalAlignment = Alignment.CenterHorizontally) {
                val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                val digits = duration(ms)
                Text(digits, maxLines = 1, fontSize = (dialWidth * 0.96f / digits.length / scale.coerceAtLeast(1f)).sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                Text(label, style = MaterialTheme.typography.labelLarge, color = primary, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun AppDialog(
    limits: LimitRepository, block: Boolean, excluded: Set<String>, essential: Set<String>,
    onDismiss: () -> Unit, choose: (String?) -> Unit, toggle: (String) -> Unit
) {
    val apps by limits.apps.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (block) "Block in focus" else "Choose a work app") },
        text = {
            Column(verticalArrangement = gap) {
                GlassField(query, { query = it }, search = true, modifier=Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search apps") })
                if (!block) TextButton(onClick = { choose(null) }) { Text("Timer only · no rewards") }
                val list = apps.filter { it.pkg !in essential && (block || it.pkg !in excluded) &&
                    (it.label.contains(query, true) || it.pkg.contains(query, true)) }
                LazyColumn(Modifier.heightIn(max = 328.dp)) {
                    if (list.isEmpty()) item { Hint("No matching apps") }
                    items(list, key = { it.pkg }) { a ->
                        val icon by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, a.pkg) { value = limits.icon(a.pkg) }
                        Row(Modifier.fillMaxWidth().clickable { if (block) toggle(a.pkg) else choose(a.pkg) }
                            .heightIn(min = 56.dp).padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                            icon?.let { Image(it, null, Modifier.size(32.dp)) }
                            Column(Modifier.weight(1f)) { Text(a.label); Hint(a.pkg) }
                            if (block) Checkbox(a.pkg in excluded, null)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = onDismiss) { Text(if (block) "Done" else "Cancel") } })
}
