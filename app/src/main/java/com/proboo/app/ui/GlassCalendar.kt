package com.proboo.app.ui

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterIcon as IconButton
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.proboo.app.data.ToneSettings
import com.proboo.app.data.NotePreview
import com.proboo.app.domain.date
import com.proboo.app.tasks.TaskStat
import com.proboo.app.widgets.calendarGrid
import com.proboo.app.widgets.taskMarks
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private val selectedDay = Brush.linearGradient(listOf(Color(0xFFB4FFEB), Color(0xFF68E8CA), Color(0xFF81C4FF)))

@Composable
internal fun GlassMonth(
    selected: LocalDate, tasks: List<TaskStat> = emptyList(),
    minimum: LocalDate? = null, maximum: LocalDate? = null, notes: List<NotePreview> = emptyList(), choose: (LocalDate) -> Unit
) {
    val today = LocalDate.now()
    val locale = Locale.getDefault()
    val first = WeekFields.of(locale).firstDayOfWeek
    val grid = remember(selected.year, selected.month, first) { calendarGrid(YearMonth.from(selected), first.value) }
    val zone = ZoneId.systemDefault()
    val marks = remember(tasks, zone) { taskMarks(tasks, zone) }
    val noteDays = remember(notes) { notes.groupingBy { it.day }.eachCount() }
    fun allowed(d: LocalDate) = (minimum == null || d >= minimum) && (maximum == null || d <= maximum)
    fun shift(n: Long): LocalDate {
        val d = selected.plusMonths(n)
        return when {
            minimum != null && d < minimum -> minimum
            maximum != null && d > maximum -> maximum
            else -> d
        }
    }
    var years by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().glass().padding(horizontal = 10.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ choose(shift(if (years) -12 else -1)) }, enabled = shift(-1) < selected) {
                Icon(Icons.Rounded.ChevronLeft, if (years) "Previous year" else "Previous month")
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable { years = !years }
                .padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (years) selected.year.toString() else selected.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                    style = fonts.titleLarge, textAlign = TextAlign.Center, color = colors.onSurface)
                Text(if (years) "Select month" else "Change month or year", style = fonts.labelSmall, color = colors.primary)
            }
            IconButton({ choose(shift(if (years) 12 else 1)) }, enabled = shift(1) > selected) {
                Icon(Icons.Rounded.ChevronRight, if (years) "Next year" else "Next month")
            }
        }
        if (years) {
            repeat(4) { r ->
                Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(3) { i ->
                        val number = r * 3 + i + 1
                        val date = selected.withMonth(number)
                        val ok = (minimum == null || date.withDayOfMonth(date.lengthOfMonth()) >= minimum) &&
                            (maximum == null || date.withDayOfMonth(1) <= maximum)
                        Box(Modifier.weight(1f).plannerGlass(16, number == selected.monthValue)
                            .clickable(enabled = ok) { choose(shift((number-selected.monthValue).toLong())); years = false }
                            .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                            Text(date.month.getDisplayName(TextStyle.SHORT, locale), style = fonts.titleSmall,
                                color = if (ok) colors.onSurface else colors.onSurface.copy(alpha=.36f))
                        }
                    }
                }
            }
        } else {
            Row {
                repeat(7) { i ->
                    Text(first.plus(i.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                        Modifier.weight(1f), textAlign = TextAlign.Center, color = colors.onSurfaceVariant, style = fonts.labelMedium)
                }
            }
            grid.chunked(7).forEach { days ->
                Row {
                    for (date in days) {
                        val current = selected == date
                        val enabled = allowed(date)
                        val mark = marks[date]
                        val noteCount = noteDays[date.toString()] ?: 0
                        val tint = when {
                            current -> colors.onPrimary
                            !enabled -> colors.onSurface.copy(alpha=.25f)
                            date.month != selected.month -> colors.onSurfaceVariant.copy(alpha=.60f)
                            date == today -> colors.primary
                            else -> colors.onSurface
                        }
                        val shape = RoundedCornerShape(14.dp)
                        val name = date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy"))
                        Column(Modifier.weight(1f).padding(horizontal = 1.dp).clip(shape)
                            .then(when {
                                current -> Modifier.background(selectedDay).waterReflection()
                                date == today -> Modifier.border(1.dp, colors.primary, shape)
                                noteCount > 0 -> Modifier.background(colors.tertiary.copy(alpha=.18f))
                                mark != null -> Modifier.background(colors.secondary.copy(alpha=.09f))
                                else -> Modifier
                            }).clickable(enabled = enabled, role = Role.Button) { choose(date) }
                            .semantics(mergeDescendants = true) {
                                this.selected = current
                                contentDescription = name + (mark?.let { ", ${it.count} tasks, ${it.pending} pending" } ?: "") + if (noteCount>0) ", $noteCount notes" else ""
                            }.heightIn(min = 42.dp).padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(date.dayOfMonth.toString(), style=fonts.labelLarge, color=tint, maxLines=1)
                            Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (noteCount>0) Box(Modifier.size(5.dp).background(
                                    if(current) Color(0xFF6528A3) else Color(0xFFE4B3FF),CircleShape))
                                repeat(minOf(3, mark?.count ?: 0)) { index ->
                                    Box(Modifier.size(4.dp).background(when {
                                        current -> colors.onPrimary
                                        index < (mark?.pending ?: 0) -> colors.secondary
                                        else -> colors.primary
                                    }, CircleShape))
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start=6.dp)) {
                Text(selected.format(DateTimeFormatter.ofPattern("EEE, MMM d")), style=fonts.titleSmall)
                val count = marks[selected]
                if (marks.isNotEmpty()) Text(if (count == null) "No tasks" else
                    "${count.pending} pending  ·  ${count.count-count.pending} done", style=fonts.bodySmall, color=colors.onSurfaceVariant)
            }
            if (allowed(today)) TextButton({ years=false; choose(today) }) { Text("Today") }
        }
    }
}

@Composable
private fun PickerSheet(title: String, close: () -> Unit, save: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest=close, properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.padding(12.dp).widthIn(max=440.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp))
            .aurora().glass().padding(16.dp), verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Text(title, Modifier.padding(start=8.dp,top=6.dp),style=fonts.titleLarge)
            Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(8.dp)) { content() }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                OutlinedButton(close, Modifier.weight(1f)) { Text("Cancel") }
                Button(save, Modifier.weight(1f)) { Text("Apply") }
            }
        }
    }
}

@Composable
internal fun GlassDatePicker(initial: LocalDate, title: String = "Choose date", tasks: List<TaskStat> = emptyList(),
    minimum: LocalDate? = null, maximum: LocalDate? = null, close: () -> Unit, notes: List<NotePreview> = emptyList(), apply: (LocalDate) -> Unit) {
    var key by rememberSaveable(initial) { mutableLongStateOf(initial.toEpochDay()) }
    val selected = LocalDate.ofEpochDay(key)
    val context = LocalContext.current
    PickerSheet(title, close, { apply(selected) }) {
        GlassMonth(selected, tasks, minimum, maximum, notes) { key = it.toEpochDay() }
        for (note in notes.filter { it.day==selected.toString() }) {
            Text("Note  ·  ${note.label}",Modifier.fillMaxWidth().plannerGlass(16).padding(12.dp),
                style=fonts.titleSmall,color=Color(0xFFE2C5FF),maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        val entries = remember(tasks, selected) { tasks.filter { it.due.date() == selected } }
        for (task in entries) {
            val time = Instant.ofEpochMilli(task.due).atZone(ZoneId.systemDefault())
            Row(Modifier.fillMaxWidth().plannerGlass(18).padding(12.dp), verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Icon(if (task.completed == null) Icons.Rounded.Schedule else Icons.Rounded.CheckCircle,
                    if (task.completed == null) "Pending" else "Done", Modifier.size(18.dp), tint=colors.primary)
                Text(task.title, Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis,style=fonts.titleSmall)
                Text(ToneSettings.time(context,time.hour*60+time.minute),style=fonts.labelMedium,color=colors.secondary)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassClock(initial: Int, close: () -> Unit, save: (Int) -> Unit) {
    val clock = rememberTimePickerState(initial/60,initial%60,ToneSettings.use24(LocalContext.current))
    var typing by rememberSaveable { mutableStateOf(false) }
    PickerSheet("Choose time", close, { save(clock.hour*60+clock.minute) }) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 320.dp
            Column(Modifier.fillMaxWidth().plannerGlass(22).padding(vertical=14.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                if (typing || !wide) TimeInput(clock) else TimePicker(clock)
                if (wide) TextButton({typing=!typing}) { Text(if (typing) "Use clock" else "Type time") }
            }
        }
    }
}
