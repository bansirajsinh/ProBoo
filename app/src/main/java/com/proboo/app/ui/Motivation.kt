package com.proboo.app.ui

import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterChip as FilterChip
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.data.ToneSettings
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.catch

@Composable
fun MotivationSettings(vm: MainModel, permissions: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val access by vm.access.collectAsStateWithLifecycle()
    val schedule = remember(vm, app) {
        DailyMotivation.setting(app).catch {
            vm.message.value = "Can't read daily reminders. Check available storage and reopen Settings."
            emit(null)
        }
    }
    val active by schedule.collectAsStateWithLifecycle(null)
    val twice by remember(app) { DailyMotivation.twiceDaily(app) }.collectAsStateWithLifecycle(true)
    var channelBlocked by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LifecycleResumeEffect(app) {
        channelBlocked = app.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(DailyMotivation.CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        onPauseOrDispose { }
    }

    fun setReminder(value: ReminderWindow?, both: Boolean = false) {
        if (saving) return
        if (value != null && !access.alerts) {
            permissions()
            return
        }
        saving = true
        vm.runAction {
            try {
                DailyMotivation.schedule(app, value, both)
            } finally {
                saving = false
            }
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Heading("Daily motivation")
            Hint(if (active != null && !access.alerts) "Allow notifications to receive your readings."
                else "Tap a notification to open the reading library.")
        }
        Switch(checked = active != null, onCheckedChange = { setReminder(if (it) ReminderWindow.MORNING else null, it) },
            enabled = !saving && (active != null || (access.alerts && !channelBlocked)),
            modifier = Modifier.semantics { contentDescription = "Daily motivation reminders" })
    }
    if (!access.alerts) {
        TextButton(onClick = permissions) { Text("Review notification access") }
    } else if (channelBlocked) {
        TextButton(onClick = {
            val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, DailyMotivation.CHANNEL)
            if (runCatching { context.startActivity(intent) }.isFailure) permissions()
        }) { Text("Review muted motivation channel") }
    }
    active?.let { current ->
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = controlSpacing) {
            FilterChip(selected=twice, onClick={setReminder(ReminderWindow.MORNING,true)},
                enabled=!saving && access.alerts && !channelBlocked, label={Text("Every 12 hours")})
            ReminderWindow.entries.forEach { window ->
                FilterChip(selected = !twice && current == window, label = { Text(window.title) },
                    enabled = !saving && access.alerts && !channelBlocked,
                    onClick = { if (twice || current != window) setReminder(window) })
            }
        }
        val fmt = DateTimeFormatter.ofPattern(if (ToneSettings.use24(context)) "HH:mm" else "h:mm a")
        val start = LocalTime.of(current.from, 0).format(fmt)
        val end = LocalTime.of(current.until, 0).format(fmt)
        if (twice) Hint("At ${LocalTime.of(8,0).format(fmt)} and ${LocalTime.of(20,0).format(fmt)}. Battery saving may delay a reminder.")
        else Hint("Between $start and $end, local time. If Android delays delivery past this window, the reminder is skipped.")
    }
}

@Composable
fun MotivationHome(vm: MainModel) {
    val reading = currentReading(vm)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.FormatQuote, null, tint = colors.primary)
            Text("Daily motivation", style = fonts.labelLarge, color = colors.primary)
        }
        Text(reading.display, style = fonts.titleMedium)
        Text(reading.credit, style=fonts.titleSmall, color=colors.primary)
        Text(reading.book, style=fonts.bodySmall, color=colors.onSurfaceVariant)
    }
}

private fun yearLabel(value: Double): String {
    if (value < 0.05) return "Less than 0.1 years"
    val rounded = String.format(Locale.getDefault(), "%.1f", value)
    return rounded + if (value >= 0.95 && value < 1.05) " year" else " years"
}

@Composable
fun MotivationReport(vm: MainModel, totalMs: Long, recordedDays: Int) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val reading = currentReading(vm)
    val years = MotivationPlan.years(totalMs, recordedDays)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.HourglassEmpty, null, tint = colors.primary)
            Heading("Your time in perspective")
        }
        if (years == null) {
            Hint("Choose a range with recorded screen time to see a 60-year projection.")
            Text(reading.display + "  ·  " + reading.credit,style=fonts.titleMedium)
            return@Panel
        }
        val daily = totalMs / recordedDays
        Text(reading.display + "  ·  " + reading.credit,style=fonts.titleMedium)
        val count = if (recordedDays == 1) "1 recorded day" else "$recordedDays recorded days"
        Text(yearLabel(years), style = fonts.headlineLarge, color = colors.primary)
        Text("of screen time over the next 60 years if you kept this pace.", style = fonts.bodyLarge)
        LinearProgressIndicator(progress = { (years / 60.0).toFloat() }, modifier = Modifier.fillMaxWidth())
        Hint("Projection based on ${duration(daily)} per day across $count. It counts full 24-hour days, including time spent working on your phone. Partial records may understate the average.")
        val goal = profile?.goal?.times(60_000L)
        if (goal != null && daily - goal >= 60_000L) {
            val extraPerYear = (daily - goal) * 365.0 / 3_600_000.0
            Text("Meeting your ${duration(goal)} daily goal would free about ${String.format(Locale.getDefault(), "%.0f", extraPerYear)} hours a year. Which activity would you make room for?",
                style = fonts.titleSmall)
        } else {
            Text("Protect a little time today. Put the phone away for your next meal.", style = fonts.titleSmall)
        }
    }
}
