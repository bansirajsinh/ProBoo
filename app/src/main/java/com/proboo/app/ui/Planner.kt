package com.proboo.app.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.data.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Hit testing lives on the planner container. A dragged timeline cell may be recycled
 * during edge scrolling, so the source cell must not own the pointer gesture.
 */
private class DragTargets {
    var parent: LayoutCoordinates? = null
    var strip: LayoutCoordinates? = null
    val sources = mutableMapOf<String, Pair<Habit, LayoutCoordinates>>()

    fun bounds(node: LayoutCoordinates?): Rect? {
        val root = parent?.takeIf { it.isAttached } ?: return null
        return node?.takeIf { it.isAttached }?.let { root.localBoundingBoxOf(it, clipBounds = true) }
    }
    fun source(point: Offset): Habit? = sources.values.firstOrNull { (_, node) ->
        bounds(node)?.contains(point) == true
    }?.first

    fun target(point: Offset, timeline: LazyListState): Int? {
        val area = bounds(strip) ?: return null
        if (!area.contains(point)) return null
        val x = point.x - area.left
        return timeline.layoutInfo.visibleItemsInfo.minByOrNull {
            kotlin.math.abs(it.offset + it.size / 2f - x)
        }?.index
    }
}

@Composable
private fun Modifier.dragSource(targets: DragTargets, key: String, habit: Habit): Modifier {
    DisposableEffect(targets, key, habit) { onDispose { targets.sources.remove(key) } }
    return onGloballyPositioned { targets.sources[key] = habit to it }
}

@Composable
fun Planner(vm: MainModel, open: (String) -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val routine = rememberRoutine(vm)
    val today by vm.today.collectAsStateWithLifecycle()
    var dayKey by rememberSaveable { mutableStateOf(today.plusDays(1).toString()) }
    val day = LocalDate.parse(dayKey)
    val list = remember(routine, day) { routine.schedule(day) }
    val bySlot = remember(list) { list.groupBy { it.minute / 30 } }
    val timeline = rememberLazyListState(initialFirstVisibleItemIndex = 18)
    val scope = rememberCoroutineScope()
    val targets = remember { DragTargets() }
    var selected by rememberSaveable(dayKey) { mutableStateOf<Long?>(null) }
    var dragging by remember { mutableStateOf<Habit?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var slotChoice by rememberSaveable(dayKey) { mutableStateOf<Int?>(null) }
    var editId by rememberSaveable { mutableStateOf<Long?>(null) }
    val current = routine.habits.firstOrNull { it.id == selected }
    val density = LocalDensity.current
    val edge = with(density) { 35.dp.toPx() }
    val highlighted by remember { derivedStateOf {
        if (dragging == null) null else targets.target(pointer, timeline)
    } }

    fun place(habit: Habit, index: Int) {
        selected = null
        slotChoice = null
        val minute = index * 30
        val label = ToneSettings.time(context, minute)
        vm.runAction {
            vm.habitActions().move(habit.id, day, minute)
            val past = day.atTime(minute / 60, minute % 60).atZone(ZoneId.systemDefault())
                .toInstant().toEpochMilli() <= System.currentTimeMillis()
            if (past) vm.message.value = "Saved $label. This time has passed, so no alert will fire."
        }
    }
    val drop by rememberUpdatedState<(Habit, Int) -> Unit> { h, i -> place(h, i) }

    // Use elapsed frame time for equivalent edge scrolling on 60 and 120 Hz devices.
    LaunchedEffect(dragging?.id) {
        if (dragging == null) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (dragging != null) {
            val time = withFrameNanos { it }
            val elapsed = (time - previous).coerceAtMost(50_000_000L) / 1e9f
            previous = time
            val area = targets.bounds(targets.strip) ?: continue
            if (pointer.y !in area.top..area.bottom) continue
            val direction = when {
                pointer.x < area.left + edge -> -1
                pointer.x > area.right - edge -> 1
                else -> 0
            }
            if (direction != 0) timeline.scrollBy(direction * elapsed * edge * 10)
        }
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { targets.parent = it }
        .pointerInput(dayKey) {
            detectDragGesturesAfterLongPress(
                onDragStart = { at ->
                    val habit = targets.source(at)
                    if (habit != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        pointer = at
                        dragging = habit
                    }
                },
                onDrag = { change, _ ->
                    if (dragging != null) {
                        change.consume()
                        pointer = change.position
                    }
                },
                onDragCancel = { dragging = null },
                onDragEnd = {
                    val habit = dragging
                    val index = targets.target(pointer, timeline)
                    dragging = null
                    if (habit != null && index != null) drop(habit, index)
                }
            )
        }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(gutter),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ dayKey = day.minusDays(1).toString() }, enabled = day > today) {
                    Icon(Icons.Rounded.ChevronLeft, "Previous day")
                }
                Surface(onClick = {
                    DatePickerDialog(context, { _, year, month, date ->
                        dayKey = LocalDate.of(year, month + 1, date).toString()
                    }, day.year, day.monthValue - 1, day.dayOfMonth).apply {
                        datePicker.minDate = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }.show()
                }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp), color = colors.surface) {
                    Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(when (day) {
                            today -> "Today"
                            today.plusDays(1) -> "Tomorrow"
                            else -> day.format(DateTimeFormatter.ofPattern("EEEE"))
                        }, style = fonts.titleMedium)
                        Text(day.format(DateTimeFormatter.ofPattern("MMM d, yyyy")),
                            style = fonts.labelMedium, color = colors.primary)
                    }
                }
                IconButton({ dayKey = day.plusDays(1).toString() }) {
                    Icon(Icons.Rounded.ChevronRight, "Next day")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Habits", Modifier.weight(1f), style = fonts.titleMedium)
                TextButton({ open("habits") }) { Text("Manage") }
                FilledTonalIconButton({ editId = 0L }) { Icon(Icons.Rounded.Add, "Create a habit") }
            }
            if (routine.habits.isEmpty()) {
                Hint("Add a habit, then place it on your day.")
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(routine.habits, key = { it.id }) { habit ->
                        val active = current?.id == habit.id
                        Surface(onClick = { selected = if (active) null else habit.id },
                            modifier = Modifier.dragSource(targets, "tray-${habit.id}", habit)
                                .semantics { this.selected = active },
                            shape = RoundedCornerShape(18.dp),
                            color = if (active) colors.primaryContainer else colors.surface) {
                            Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.DragIndicator, null, tint = colors.primary)
                                Text(habit.name, style = fonts.titleSmall, modifier = Modifier.widthIn(max = 180.dp),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Hint(if (current == null) "Hold and drag a habit onto a time, or tap a habit and then a time."
                    else "Choose a time for ${current.name}. Tap the habit again to cancel.")
            }
            LazyRow(state = timeline, modifier = Modifier.fillMaxWidth()
                .onGloballyPositioned { targets.strip = it },
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(48, key = { it }) { index ->
                    val scheduled = bySlot[index].orEmpty()
                    val first = scheduled.firstOrNull()
                    val active = highlighted == index
                    val time = habitTime(index * 30)
                    Surface(onClick = {
                        if (current == null) slotChoice = index else place(current, index)
                    }, modifier = Modifier.width(134.dp).heightIn(min = 112.dp),
                        color = when {
                            active -> colors.primaryContainer
                            first != null -> colors.primary.copy(alpha = .11f)
                            else -> colors.surface
                        }, border = BorderStroke(if (active) 2.dp else 1.dp,
                            if (active || first != null) colors.primary else colors.outlineVariant),
                        shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(time, style = fonts.titleSmall, color = colors.primary)
                            if (first == null) Icon(Icons.Rounded.Add, "Plan at $time",
                                Modifier.size(24.dp), tint = colors.onSurfaceVariant)
                            scheduled.forEach { record ->
                                Row(Modifier.dragSource(targets, "slot-${record.habit.id}", record.habit)
                                    .fillMaxWidth().heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.DragIndicator, null, Modifier.size(16.dp))
                                    Text(record.habit.name, style = fonts.bodySmall,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 12, 18, 24, 30, 36, 42, 47).forEach { index ->
                    OutlinedButton({ scope.launch { timeline.animateScrollToItem(index) } }) {
                        Text(habitTime(index * 30))
                    }
                }
            }
            Panel {
                Heading("Day plan  ·  ${list.size}")
                if (list.isEmpty()) Hint("Choose a habit above to start planning.")
                list.forEach { entry ->
                    val h = entry.habit
                    val alert = entry.alert
                    val custom = routine.override(h.id, day) != null
                    val label = habitTime(entry.minute)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.dragSource(targets, "row-${h.id}", h).weight(1f)
                            .clip(RoundedCornerShape(14.dp)).clickable {
                                selected = h.id
                                scope.launch { timeline.animateScrollToItem(entry.minute / 30) }
                            }.heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.DragIndicator, "Move ${h.name}", tint = colors.primary)
                            Column {
                                Text(label, style = fonts.labelLarge, color = colors.primary)
                                Text(h.name, style = fonts.titleSmall)
                                val tags = listOfNotNull(if (custom) "This day" else "Daily",
                                    "Notify".takeIf { alert.remind }, "Ring".takeIf { alert.ring })
                                Text(tags.joinToString(" · "), style = fonts.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        IconButton({ editId = h.id }) { Icon(Icons.Rounded.Edit, "Edit habit and alerts") }
                        IconButton({ vm.runAction { vm.habitActions().move(h.id, day, null) } }) {
                            Icon(Icons.Rounded.Close, "Remove ${h.name} for this day")
                        }
                    }
                }
                val changed = routine.habits.filter { routine.override(it.id, day) != null }
                changed.forEach { h ->
                    TextButton({ vm.runAction { vm.habitActions().reset(h.id, day) } }) {
                        Text("Undo day change  ·  ${h.name}")
                    }
                }
                HabitPermissionHint(vm, list.any { it.alert.remind }, list.any { it.alert.ring }, open)
            }
            Hint("One time per habit per day. Moving or removing a habit here changes only the selected date. " +
                "Use Edit for its daily default and alerts.")
        }
        dragging?.let { h ->
            val hover = highlighted
            Surface(Modifier.offset {
                IntOffset((pointer.x - 70.dp.toPx()).roundToInt(), (pointer.y - 80.dp.toPx()).roundToInt())
            }.widthIn(max = 165.dp), color = colors.primary, contentColor = colors.onPrimary,
                shape = RoundedCornerShape(16.dp), shadowElevation = 8.dp) {
                Column(Modifier.padding(10.dp)) {
                    Text(h.name, style = fonts.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (hover != null) Text(habitTime(hover * 30), style = fonts.labelMedium)
                }
            }
        }
    }
    slotChoice?.let { index ->
        AlertDialog(onDismissRequest = { slotChoice = null },
            title = { Text("Plan at ${habitTime(index * 30)}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (routine.habits.isEmpty()) Hint("Create a habit first, then choose its time.")
                    routine.habits.forEach { habit ->
                        val m = routine.minute(habit.id, day)
                        TextButton({ place(habit, index) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(habit.name, Modifier.weight(1f))
                            if (m != null) Text("From ${habitTime(m)}", style = fonts.labelMedium)
                        }
                    }
                }
            }, confirmButton = { TextButton({ slotChoice = null }) { Text("Close") } })
    }
    editId?.let { id ->
        val item = routine.habits.firstOrNull { it.id == id }
        if (id == 0L || item != null) {
            HabitEditor(vm, item, if (item == null) null else routine.alert(id), open, dailyDefault = false) {
                editId = null
            }
        }
    }
}
