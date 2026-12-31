package com.proboo.app.tasks

import com.proboo.app.ui.GlassField

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterIcon as IconButton
import com.proboo.app.ui.WaterChip as FilterChip
import com.proboo.app.ui.GlassDatePicker
import com.proboo.app.ui.GlassClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.proboo.app.data.ToneSettings
import com.proboo.app.ui.glass
import java.time.*
import java.time.format.DateTimeFormatter

private val cycles = listOf("Once", "Daily", "Weekdays", "Weekly", "Monthly", "Selected days", "Interval")
private val categories = listOf("Personal", "Study", "College", "Career", "Coding", "Health", "Exercise", "Family", "Work")

@Composable
internal fun TaskEditor(draft: Plan, model: TaskDraftModel, permissions: () -> Unit, save: () -> Unit) {
    val t = draft.item
    val ctx = LocalContext.current
    var extra by rememberSaveable { mutableStateOf(t.notes.isNotEmpty() || t.tags.isNotEmpty()) }
    var checklist by rememberSaveable { mutableStateOf("") }
    fun update(task: TaskOccurrenceEntity) {
        model.draft = draft.copy(item = task)
    }
    fun due(value: Long, start: Long = t.start) {
        model.draft = draft.copy(item = t.copy(start = start, due = value, anchor = if (start == t.start) t.anchor else 0),
            reminder = draft.reminder?.let {
                if (it.time == t.due && !it.delivered && value != it.time)
                    it.copy(time = value, beforeDelivered = false, problem = null) else it
            },
            alarm = draft.alarm?.let {
                if (it.time == t.due && !it.delivered && value != it.time)
                    it.copy(time = value, beforeDelivered = false, problem = null, snooze = null) else it
            })
    }
    fun addStep() {
        if (checklist.isBlank()) return
        model.draft = draft.copy(steps = draft.steps + SubtaskEntity(t.id, draft.steps.size, checklist.trim()))
        checklist = ""
    }
    val issue = when {
        t.title.isBlank() -> "Give this task a title"
        t.start > t.due -> "Choose a due time after the start"
        t.cycle == "Selected days" && t.weekdays == 0 -> "Select at least one day"
        t.cycle == "Interval" && t.interval <= 0 -> "Choose a repeat interval of at least one day"
        draft.alarm != null && draft.alarm.maxMinutes !in 1..30 -> "Choose a safety limit of 1–30 minutes"
        draft.steps.any { it.title.isBlank() } -> "Fill in or remove empty checklist items"
        checklist.isNotBlank() -> "Tap + to add your checklist item or clear it"
        else -> null
    }
    Dialog(onDismissRequest = { if (!model.busy) model.open(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val cs = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = cs.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ model.open(null) }, enabled = !model.busy) { Icon(Icons.Outlined.Close, "Cancel") }
                    Text(if (t.id == 0L) "New task" else "Edit task", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge)
                    Button({
                        model.warning = null
                        val now = System.currentTimeMillis()
                        when {
                            draft.alarm != null && !draft.alarm.delivered &&
                                draft.alarm.trigger() <= now && t.completed == null ->
                                model.warning = "Set the alarm in the future or turn it off."
                            draft.reminder != null && !draft.reminder.delivered &&
                                draft.reminder.time <= now && t.completed == null ->
                                model.warning = "Set the reminder in the future or turn it off."
                            else -> save()
                        }
                    }, enabled = issue == null && !model.busy) { Text("Save") }
                }
                val warning = issue ?: model.warning
                if (warning != null && (warning != "Give this task a title" || model.warning != null)) {
                    Text(warning, Modifier.padding(horizontal = 20.dp), color = cs.error,
                        style = MaterialTheme.typography.labelMedium)
                }
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().weight(1f)
                    .verticalScroll(rememberScrollState()).padding(20.dp, 8.dp, 20.dp, 40.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.fillMaxWidth().glass().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Field("Task title", t.title) { update(t.copy(title = it)) }
                        Field("Description", t.description, multi = true) { update(t.copy(description = it)) }
                    }
                    Section("Priority")
                    Chips(priorities, priorities[t.priority]) {
                        val index = priorities.indexOf(it)
                        update(t.copy(priority = index, eligible = index < 2 && t.eligible))
                    }
                    if (t.priority < 2) {
                        Toggle("Reward on completion", t.eligible) { update(t.copy(eligible = it)) }
                        Small("Earn 5 minutes once per occurrence if your daily cap allows it.")
                    }
                    Field("Category or custom name", t.category) { update(t.copy(category = it)) }
                    Chips(categories, t.category) { update(t.copy(category = it)) }
                    Section("Schedule")
                    Moment("Start", t.start) {
                        due(if (it > t.due || it.local().toLocalDate() != t.start.local().toLocalDate())
                            it + (t.due - t.start).coerceAtLeast(0) else t.due, it)
                    }
                    Moment("Due", t.due) { due(it) }
                    if (!t.spawned) {
                        Text("Repeat", style = MaterialTheme.typography.labelLarge)
                        Chips(cycles, t.cycle) { update(t.copy(cycle = it, anchor = 0)) }
                        if (t.cycle == "Selected days") {
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                DayOfWeek.values().forEach { day ->
                                    val selected = t.weekdays and day.bit() != 0
                                    FilterChip(selected, { update(t.copy(weekdays = t.weekdays xor day.bit())) },
                                        { Text(day.name.lowercase().take(3).replaceFirstChar(Char::uppercase)) },
                                        Modifier.padding(end = 4.dp))
                                }
                            }
                        }
                        if (t.cycle == "Interval") NumberField("Repeat every N days", t.interval) {
                            update(t.copy(interval = it))
                        }
                        if (t.cycle != "Once") Small("The next task is created on completion. Missed dates are skipped.")
                    } else Small("A later occurrence already exists. Edit that task to change the schedule.")
                    Column(Modifier.fillMaxWidth().glass().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Alerts", style = MaterialTheme.typography.titleMedium, color = cs.primary)
                        Small("Five minutes before, you get a notification only. The alarm rings and requests full screen at the scheduled time if enabled.")
                    }
                    Toggle("Enable reminder", draft.reminder != null) {
                        model.draft = draft.copy(reminder = if (it) ReminderEntity(t.id, t.due) else null)
                    }
                    draft.reminder?.let { r ->
                        Moment("Notify", r.time) {
                            model.draft = draft.copy(reminder = ReminderEntity(t.id, it))
                        }
                        AlertSchedule(r.time, r.beforeDelivered, r.delivered, r.problem)
                    }
                    HorizontalDivider()
                    Toggle("Enable ringing alarm", draft.alarm != null) {
                        model.draft = draft.copy(alarm = if (it) AlarmEntity(t.id, t.due) else null)
                    }
                    draft.alarm?.let { alarm ->
                        Moment("Ring", alarm.trigger()) {
                            model.draft = draft.copy(alarm = alarm.copy(time = it, snooze = null, delivered = false,
                                beforeDelivered = false, problem = null))
                        }
                        AlertSchedule(alarm.trigger(), alarm.beforeDelivered, alarm.delivered, alarm.problem,
                            alarm.snooze != null)
                        Toggle("Vibrate", alarm.vibrate) {
                            model.draft = draft.copy(alarm = alarm.copy(vibrate = it))
                        }
                        Small("Sound · ${ToneSettings.title(ctx)}")
                        Small("Change the tone for all task and habit alarms in Settings.")
                        NumberField("Stop after 1–30 minutes", alarm.maxMinutes) {
                            model.draft = draft.copy(alarm = alarm.copy(maxMinutes = it))
                        }
                        Small("Allow notifications, exact alarms and full-screen alarms. Anyone at the lock screen can see the title, complete, snooze or silence. Descriptions and individual checklist entries stay hidden while locked.")
                    }
                    if (draft.reminder != null || draft.alarm != null) {
                        TextButton(permissions) { Text("Review permissions") }
                    }
                    Section("Checklist")
                    draft.steps.forEachIndexed { index, s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            fun change(value: SubtaskEntity?) {
                                val steps = draft.steps.toMutableList()
                                if (value == null) steps.removeAt(index) else steps[index] = value
                                model.draft = draft.copy(steps = steps)
                            }
                            Checkbox(s.done, { change(s.copy(done = it)) },
                                Modifier.semantics { contentDescription = "Check ${s.title}" })
                            Box(Modifier.weight(1f)) {
                                Field("Step ${index + 1}", s.title) { change(s.copy(title = it)) }
                            }
                            IconButton({ change(null) }) { Icon(Icons.Outlined.Close, "Remove step ${index + 1}") }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Field("New checklist item", checklist) { checklist = it } }
                        IconButton(::addStep, enabled = checklist.isNotBlank()) { Icon(Icons.Outlined.Add, "Add checklist item") }
                    }
                    TextButton({ extra = !extra }) {
                        Text(if (extra) "Hide details" else "Duration, tags & notes")
                        Icon(if (extra) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                    }
                    AnimatedVisibility(extra) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            NumberField("Estimated minutes", t.estimate) { update(t.copy(estimate = it)) }
                            NumberField("Actual minutes", t.actual) { update(t.copy(actual = it)) }
                            Field("Tags", t.tags) { update(t.copy(tags = it)) }
                            Field("Notes", t.notes, multi = true) { update(t.copy(notes = it)) }
                            t.completed?.let { Small("Completed ${it.label()}") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, multi: Boolean = false, update: (String) -> Unit) {
    GlassField(value, update, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = !multi,
        shape = RoundedCornerShape(16.dp))
}

@Composable
private fun NumberField(label: String, value: Int, update: (Int) -> Unit) {
    GlassField(if (value == 0) "" else value.toString(),
        { if (it.length <= 5 && it.all(Char::isDigit)) update(it.toIntOrNull() ?: 0) },
        Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(16.dp))
}

@Composable
private fun Toggle(title: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(enabled, change, Modifier.semantics { contentDescription = title })
    }
}

@Composable
private fun Moment(label: String, time: Long, selected: (Long) -> Unit) {
    val ctx = LocalContext.current
    val date = time.local()
    val use24 = ToneSettings.use24(ctx)
    var picker by rememberSaveable { mutableStateOf("") }
    if (picker=="date") GlassDatePicker(date.toLocalDate(), "$label date", close={picker=""}) {
        picker=""; selected(it.atTime(date.toLocalTime()).millis())
    }
    if (picker=="time") GlassClock(date.hour*60 + date.minute, {picker=""}) {
        picker=""; selected(date.toLocalDate().atTime(it/60, it%60).millis())
    }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({
                picker="date"
            }, Modifier.weight(1.5f).heightIn(min = 48.dp).semantics { contentDescription = "$label date" },
                contentPadding = PaddingValues(8.dp)) {
                Text(date.format(DateTimeFormatter.ofPattern("d MMM yyyy")))
            }
            OutlinedButton({
                picker="time"
            }, Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "$label time" },
                contentPadding = PaddingValues(8.dp)) {
                Text(date.format(taskTime(use24)))
            }
        }
    }
}

@Composable
private fun AlertSchedule(time: Long, early: Boolean, delivered: Boolean, issue: String?, snoozed: Boolean = false) {
    Small(when {
        issue != null -> issue
        delivered -> "Delivered"
        snoozed -> "Snoozed · only the next ring is pending"
        early -> "Advance notification sent"
        time - LEAD <= System.currentTimeMillis() -> "The advance notification time has passed."
        else -> "Notification only · ${(time - LEAD).label()}"
    })
}

@Composable
private fun Section(text: String) {
    Text(text, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Small(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

