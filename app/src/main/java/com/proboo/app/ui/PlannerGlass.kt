package com.proboo.app.ui

import com.proboo.app.ui.WaterIcon as IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.proboo.app.tasks.TaskStat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val pearl = Brush.linearGradient(listOf(Color(0xFFA6FCE8), Color(0xFF69E2CD), Color(0xFF7DCBEE)))
private val ice = Brush.linearGradient(listOf(Color(0xA0EFFBFF), Color(0x279CC1EF), Color(0x706BA6F6)))
private val clear = Brush.linearGradient(listOf(Color(0x44466390), Color(0x8F0A1533), Color(0x443D4088)))
private val filled = Brush.linearGradient(listOf(Color(0x8860CFC1), Color(0xAA102942), Color(0x66477CDD)))

/** Compact translucent surfaces for time slots, jump buttons and habit chips. */
internal fun Modifier.plannerGlass(radius: Int, selected: Boolean = false) =
    RoundedCornerShape(radius.dp).let { shape ->
        clip(shape).background(if (selected) filled else clear).waterReflection()
            .border(if (selected) 1.5.dp else 1.dp,
                if (selected) Brush.linearGradient(listOf(Color(0xFFA9FFED), Color(0xB257C7FA))) else ice, shape)
    }

@Composable
internal fun PlannerDates(today: LocalDate, day: LocalDate, tasks: List<TaskStat>, notes: List<com.proboo.app.data.NotePreview>, choose: (LocalDate) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) GlassDatePicker(day, "Plan a day", tasks, minimum=today, notes=notes, close={picking=false}) {
        choose(it); picking=false
    }
    val month = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }
    val weekday = remember { DateTimeFormatter.ofPattern("EEE") }
    val fullDay = remember { DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy") }
    val scale = LocalDensity.current.fontScale
    Column(Modifier.fillMaxWidth().glass().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ choose(day.minusDays(1)) }, enabled = day > today,
                modifier = Modifier.plannerGlass(28)) {
                Icon(Icons.Rounded.ChevronLeft, "Previous day")
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable {
                picking = true
            }.padding(horizontal = 4.dp, vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(when (day) {
                    today -> "Today"
                    today.plusDays(1) -> "Tomorrow"
                    else -> day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
                }, style = if (scale > 1.2f) fonts.titleMedium else fonts.headlineSmall,
                    textAlign = TextAlign.Center)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Icon(Icons.Rounded.CalendarMonth, "Choose date", Modifier.size(15.dp), tint = colors.primary)
                    Text(day.format(month), style = fonts.labelLarge, color = colors.primary, textAlign = TextAlign.Center)
                }
            }
            IconButton({ choose(day.plusDays(1)) }, modifier = Modifier.plannerGlass(28)) {
                Icon(Icons.Rounded.ChevronRight, "Next day")
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val count = when {
                maxWidth >= 336.dp && scale <= 1.2f -> 7
                maxWidth >= 250.dp && scale <= 1.5f -> 5
                else -> 3
            }
            val offset = (day.toEpochDay() - today.toEpochDay()).coerceAtLeast(0)
            val first = today.plusDays(offset / count * count)
            Row(Modifier.fillMaxWidth()) {
                repeat(count) { index ->
                    val date = first.plusDays(index.toLong())
                    val chosen = date == day
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(17.dp))
                        .then(if (chosen) Modifier.background(pearl) else Modifier)
                        .clickable { choose(date) }
                        .clearAndSetSemantics {
                            contentDescription = date.format(fullDay)
                            selected = chosen
                            role = Role.Button
                            onClick { choose(date); true }
                        }.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(date.format(weekday), style = fonts.labelSmall,
                            color = if (chosen) colors.onPrimary else colors.onSurfaceVariant)
                        Text(date.dayOfMonth.toString(), style = fonts.titleMedium,
                            color = if (chosen) colors.onPrimary else colors.onSurface)
                        Box(Modifier.padding(top = 3.dp).size(4.dp).background(
                            if (date != today) Color.Transparent else if (chosen) colors.onPrimary else colors.primary,
                            CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlanHeading(label: String, detail: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = fonts.titleMedium)
        Text(detail, Modifier.clip(CircleShape).background(colors.primary.copy(alpha = .12f))
            .padding(horizontal = 12.dp, vertical = 5.dp), style = fonts.labelMedium, color = colors.primary)
    }
}
