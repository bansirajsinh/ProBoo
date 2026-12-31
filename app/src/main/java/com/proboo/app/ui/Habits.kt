package com.proboo.app.ui

import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterOutline as FilledTonalButton
import com.proboo.app.ui.WaterIcon as IconButton
import com.proboo.app.ui.WaterChip as FilterChip
import com.proboo.app.ui.WaterDialog as AlertDialog
import com.proboo.app.ui.GlassClock
import android.database.sqlite.SQLiteConstraintException
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.data.*
import com.proboo.app.domain.streaks
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun rememberRoutine(vm: MainModel): Routine {
    val value by remember(vm) { vm.database.habits().routine() }.collectAsStateWithLifecycle(Routine())
    return value
}

internal fun MainModel.habitActions() = HabitCoordinator(database, tasks)

@Composable
internal fun habitTime(minute: Int) = ToneSettings.time(LocalContext.current, minute)

@Composable
internal fun HabitPermissionHint(vm: MainModel, remind: Boolean, ring: Boolean, open: (String) -> Unit) {
    val access by vm.access.collectAsStateWithLifecycle()
    val issue = when {
        (remind || ring) && !access.alerts -> "Allow notifications for habit alerts"
        ring && !access.alarms -> "Allow Alarms & reminders to ring"
        remind && !access.alarms -> "Reminders may arrive late without exact access"
        else -> null
    }
    if (issue != null) TextButton({ open("access") }) { Text("$issue  ›") }
}

@Composable
fun HabitHome(vm: MainModel, open: (String) -> Unit) {
    val routine = rememberRoutine(vm)
    val now by vm.limits.clock.collectAsStateWithLifecycle(java.time.ZonedDateTime.now())
    val today = now.toLocalDate()
    val upcoming = remember(routine, today) { routine.pending(today) }
    val next = upcoming.firstOrNull { it.at(now.zone) >= now.toInstant().toEpochMilli() - 59_999L }
    var add by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Habits", Modifier.weight(1f), style = fonts.titleMedium)
        IconButton({ add = true }) { Icon(Icons.Rounded.Add, "Add habit") }
        TextButton({ open("habits") }) { Text("View all") }
    }
    if (routine.habits.isEmpty()) {
        Hint("Choose a small daily action and a time to follow it.")
        OutlinedButton({ add = true }) { Text("Add a habit") }
    } else {
        val complete = routine.habits.count { routine.checked(it.id, today) }
        val progress = complete.toFloat() / routine.habits.size
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Hint("$complete of ${routine.habits.size} done today")
        val overdue = upcoming.lastOrNull { it.date == today && it.at(now.zone) < now.toInstant().toEpochMilli() - 59_999L }
        val target = next ?: overdue
        if (target != null) {
            val whenText = when (target.date) {
                today -> if (next == null) "Earlier today" else "Up next"
                today.plusDays(1) -> "Tomorrow"
                else -> target.date.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Symbol(if (target.alert.ring) Icons.Rounded.Alarm else Icons.Rounded.Schedule)
                Column(Modifier.weight(1f)) {
                    Text("$whenText  ·  ${habitTime(target.minute)}", style = fonts.labelMedium, color = colors.primary)
                    Heading(target.habit.name)
                }
                if (target.date == today) IconButton({
                    vm.runAction { vm.habitActions().mark(target.habit.id, today, true) }
                }) { Icon(Icons.Rounded.Check, "Complete ${target.habit.name}") }
            }
            HabitPermissionHint(vm, target.alert.remind, target.alert.ring, open)
        }
        TextButton({ open("calendar") }) { Text("Plan tomorrow  ›") }
    }
    if (add) HabitEditor(vm, null, null, open) { add = false }
}

@Composable
fun HabitScreen(vm: MainModel, open: (String) -> Unit) {
    val dao = vm.database.tasks()
    val routine = rememberRoutine(vm)
    val today by vm.today.collectAsStateWithLifecycle()
    val linked by remember(dao) { dao.habitPlans() }.collectAsStateWithLifecycle(emptyList())
    val problems = remember(linked) { linked.mapNotNull { item ->
        val id = item.item.habitKey?.substringBefore('/')?.toLongOrNull() ?: return@mapNotNull null
        val issue = item.alarm?.problem ?: item.reminder?.problem ?: return@mapNotNull null
        id to issue
    }.toMap() }
    var editId by rememberSaveable { mutableStateOf<Long?>(null) }
    var delete by remember { mutableStateOf<Habit?>(null) }
    val ordered = remember(routine, today) {
        routine.habits.sortedBy { routine.minute(it.id, today) ?: Int.MAX_VALUE }
    }
    val complete = ordered.count { routine.checked(it.id, today) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = gutter, verticalArrangement = sectionSpacing) {
        item("intro") {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Today's routine", style = fonts.titleLarge)
                        Hint(if (ordered.isEmpty()) "Build your first habit" else "$complete of ${ordered.size} done")
                    }
                    FilledTonalButton({ editId = 0L }, Modifier.semantics { contentDescription = "Add habit" }) {
                        Icon(Icons.Rounded.Add, null)
                        Text("Habit")
                    }
                }
                OutlinedButton({ open("calendar") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.CalendarMonth, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Plan tomorrow")
                }
                LibraryButton { open("library") }
                HabitPermissionHint(vm, routine.alerts.any { it.remind }, routine.alerts.any { it.ring }, open)
            }
        }
        items(ordered, key = { it.id }) { habit ->
            val days = remember(habit.id, routine.checks) {
                routine.checks.filter { it.habit == habit.id }.map { LocalDate.parse(it.day) }.toSet()
            }
            val (streak, best) = streaks(days, today)
            val alert = routine.alert(habit.id)
            val minute = routine.minute(habit.id, today)
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(today in days, { done ->
                        vm.runAction { vm.habitActions().mark(habit.id, today, done) }
                    }, Modifier.semantics { contentDescription = "Complete ${habit.name} today" })
                    Column(Modifier.weight(1f)) {
                        Heading(habit.name)
                        val time = if (minute == null) "No time today" else habitTime(minute)
                        Hint("${habit.period}  ·  $time")
                    }
                    IconButton({ editId = habit.id }) { Icon(Icons.Rounded.Edit, "Edit ${habit.name}") }
                    IconButton({ delete = habit }) { Icon(Icons.Rounded.DeleteOutline, "Delete ${habit.name}") }
                }
                if (habit.description.isNotBlank()) Hint(habit.description)
                if (alert.remind || alert.ring) {
                    val flags = listOfNotNull("Notify".takeIf { alert.remind }, "Ring".takeIf { alert.ring })
                    val timing = if (alert.minute != null) "Daily at ${habitTime(alert.minute)}" else "On planned days"
                    Text("$timing  ·  ${flags.joinToString(" + ")}", style = fonts.labelMedium, color = colors.primary)
                }
                problems[habit.id]?.let { issue ->
                    TextButton({ open("access") }) { Text("$issue  ›", color = colors.error) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (i in 27 downTo 0) {
                        val d = today.minusDays(i.toLong())
                        Box(Modifier.weight(1f).height(19.dp).background(
                            if (d in days) colors.primary else colors.surfaceVariant, RoundedCornerShape(4.dp)))
                    }
                }
                Hint("${days.count { it >= today.minusDays(27) }}/28 days  ·  Streak $streak  ·  Best $best")
                var selected by rememberSaveable(today.toString()) { mutableStateOf(today.toString()) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = controlSpacing) {
                    repeat(7) {
                        val date = today.minusDays((6 - it).toLong())
                        FilterChip(selected == date.toString(), { selected = date.toString() },
                            { Text(date.format(DateTimeFormatter.ofPattern("EEE d"))) })
                    }
                }
                val day = LocalDate.parse(selected)
                TextButton({ vm.runAction { vm.habitActions().mark(habit.id, day, day !in days) } }) {
                    Text(if (day in days) "Undo check-in for $day" else "Check in for $day")
                }
            }
        }
    }
    editId?.let { id ->
        val existing = ordered.firstOrNull { it.id == id }
        if (id == 0L || existing != null) {
            HabitEditor(vm, existing, if (id == 0L) null else routine.alert(id), open) { editId = null }
        }
    }
    delete?.let { h -> AlertDialog(onDismissRequest = { delete = null }, title = { Text("Remove ${h.name}?") },
        text = { Text("This removes its history, calendar entries and future alerts.") },
        confirmButton = { TextButton({ vm.runAction { vm.habitActions().remove(h) }; delete = null }) { Text("Remove") } },
        dismissButton = { TextButton({ delete = null }) { Text("Keep") } }) }
}

@Composable
private fun HabitSwitch(text: String, selected: Boolean, action: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(
        value = selected, role = Role.Switch, onValueChange = action),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        Switch(selected, null)
    }
}

@Composable
internal fun HabitEditor(
    vm: MainModel, habit: Habit?, alert: HabitAlert?, open: (String) -> Unit,
    dailyDefault: Boolean = true, idea: RoutineIdea? = null, saved: () -> Unit = {}, close: () -> Unit
) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(habit?.name ?: idea?.name.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(habit?.description ?: idea?.description.orEmpty()) }
    var period by rememberSaveable { mutableStateOf(habit?.period ?: idea?.period ?: "Morning") }
    var daily by rememberSaveable { mutableStateOf(if (habit == null) dailyDefault else alert?.minute != null) }
    var minute by rememberSaveable { mutableIntStateOf(alert?.minute ?: idea?.minute ?: 540) }
    var notification by rememberSaveable { mutableStateOf(alert?.remind ?: true) }
    var ring by rememberSaveable { mutableStateOf(alert?.ring ?: false) }
    var saving by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!saving) close() },
        title = { Text(if (habit == null) "New habit" else "Edit habit") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = controlSpacing) {
                GlassField(name, { name = it.take(64) }, Modifier.fillMaxWidth(),
                    label = { Text("Habit name") }, singleLine = true)
                GlassField(description, { description = it.take(500) }, Modifier.fillMaxWidth(),
                    label = { Text("Description") }, minLines = 2, maxLines = 5)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = controlSpacing) {
                    listOf("Morning", "Anytime", "Evening").forEach { label ->
                        FilterChip(period == label, {
                            period = label
                            if (habit == null && idea == null) minute = when (label) {
                                "Morning" -> 540
                                "Evening" -> 1080
                                else -> 720
                            }
                        }, { Text(label) })
                    }
                }
                HabitSwitch("Daily time", daily) { daily = it }
                var clockOpen by rememberSaveable { mutableStateOf(false) }
                if (clockOpen) GlassClock(minute,{clockOpen=false}) { minute=it; clockOpen=false }
                if (daily) OutlinedButton({
                    clockOpen=true
                }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Every day  ·  ${habitTime(minute)}")
                }
                Hint(if (daily) "A calendar change overrides this time for one date."
                    else "Use the calendar to set individual days. Alerts need a planned time.")
                HabitSwitch("Send notification", notification) { notification = it }
                HabitSwitch("Ringing alarm", ring) { ring = it }
                if (notification || ring) Hint("Five minutes before, you get a notification only. At the planned time, the alarm rings if enabled.")
                if (ring) Hint("Uses the alarm sound from Settings.")
                HabitPermissionHint(vm, notification, ring, open)
                issue?.let { Text(it, color = colors.error) }
            }
        },
        confirmButton = { TextButton({
            saving = true
            scope.launch {
                try {
                    val value = Habit(habit?.id ?: 0, name.trim(), period, description.trim())
                    if (vm.habitActions().save(value, minute.takeIf { daily }, notification, ring)) {
                        saved()
                        close()
                    } else issue = "This name is already used in that routine."
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SQLiteConstraintException) {
                    issue = "Choose another name or routine."
                } catch (_: Exception) {
                    issue = "Check your storage and reopen Habits to verify this change."
                } finally { saving = false }
            }
        }, enabled = name.isNotBlank() && !saving) { Text(if (saving) "Saving…" else "Save habit") } },
        dismissButton = { TextButton(close, enabled = !saving) { Text("Cancel") } })
}
