package com.proboo.app.ui

import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterIcon as IconButton
import com.proboo.app.ui.WaterDialog as AlertDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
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
    val day = maxOf(today, LocalDate.parse(dayKey))
    val notes by remember(vm) { vm.database.notes().calendar() }.collectAsStateWithLifecycle(emptyList())
    val taskDates by vm.tasks.stats.collectAsStateWithLifecycle(emptyList())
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
            // Let taps and ordinary swipes through. After a hold on a habit,
            // take movement before the nested list or page can start scrolling.
            awaitEachGesture {
                // Finish the down event in Main so a child click cannot cancel the hold.
                val down = awaitFirstDown(requireUnconsumed = false)
                val habit = targets.source(down.position) ?: return@awaitEachGesture
                val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                pointer = held.position
                dragging = habit
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        pointer = change.position
                        val released = change.changedToUpIgnoreConsumed()
                        change.consume()
                        if (released) {
                            targets.target(pointer, timeline)?.let { drop(habit, it) }
                            break
                        }
                    }
                } finally {
                    dragging = null
                }
            }
        }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(gutter),
            verticalArrangement = sectionSpacing) {
            PlannerDates(today, day, taskDates, notes) { dayKey = it.toString() }
            Column(Modifier.fillMaxWidth().glass().padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = controlSpacing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Habits", Modifier.weight(1f), style = fonts.titleMedium)
                    TextButton({ open("habits") }) { Text("Manage") }
                    IconButton({ editId = 0L }, Modifier.plannerGlass(24, selected = true)) {
                        Icon(Icons.Rounded.Add, "Create a habit", tint = colors.primary)
                    }
                }
                if (routine.habits.isEmpty()) {
                    Row(Modifier.fillMaxWidth().plannerGlass(18).clickable { open("library") }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.AutoStories, null, tint = colors.secondary)
                        Column(Modifier.weight(1f)) {
                            Text("Routine library", style = fonts.titleSmall)
                            Text("Choose a habit for your day", style = fonts.bodySmall, color = colors.onSurfaceVariant)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = colors.primary)
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(routine.habits, key = { it.id }) { habit ->
                            val active = current?.id == habit.id
                            Row(Modifier.dragSource(targets, "tray-${habit.id}", habit)
                                .plannerGlass(18, active).clickable { selected = if (active) null else habit.id }
                                .semantics { this.selected = active }.heightIn(min = 52.dp).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (active) Icons.Rounded.Check else Icons.Rounded.DragIndicator,
                                    null, tint = colors.primary)
                                Text(habit.name, style = fonts.titleSmall, modifier = Modifier.widthIn(max = 180.dp),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Text(if (current == null) "Hold and drag a habit, or tap a habit and a time."
                        else "Choose a time for ${current.name}. Tap again to cancel.",
                        style = fonts.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            PlanHeading("Timeline", "30 min")
            LazyRow(state = timeline, modifier = Modifier.fillMaxWidth()
                .onGloballyPositioned { targets.strip = it },
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(48, key = { it }) { index ->
                    val scheduled = bySlot[index].orEmpty()
                    val first = scheduled.firstOrNull()
                    val active = highlighted == index
                    val time = habitTime(index * 30)
                    Column(Modifier.width(122.dp).plannerGlass(21, active || first != null)
                        .clickable {
                            if (current == null) slotChoice = index else place(current, index)
                        }.heightIn(min = 112.dp).padding(horizontal = 10.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = controlSpacing) {
                        Text(time, style = fonts.titleSmall, color = if (active || first != null) colors.primary
                            else colors.onSurface, textAlign = TextAlign.Center)
                        if (first == null) {
                            Icon(Icons.Rounded.Add, "Plan at $time",
                                Modifier.size(42.dp).plannerGlass(22, active).padding(10.dp),
                                tint = if (active) colors.primary else colors.secondary)
                        }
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
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(listOf(0, 12, 18, 24, 30, 36, 42, 47)) { index ->
                    val label = habitTime(index * 30)
                    val here by remember(index) { derivedStateOf { timeline.firstVisibleItemIndex == index } }
                    Box(Modifier.plannerGlass(26, here).clickable {
                        scope.launch { timeline.animateScrollToItem(index) }
                    }.semantics { contentDescription = "Jump to $label" }
                        .heightIn(min = 48.dp).padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center) {
                        Text(label, color = if (here) colors.primary else colors.onSurfaceVariant, style = fonts.labelLarge)
                    }
                }
            }
            Panel {
                PlanHeading("Day plan", "${list.size} scheduled")
                if (list.isEmpty()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Symbol(Icons.AutoMirrored.Rounded.EventNote)
                        Hint(if (routine.habits.isEmpty()) "Add a habit with + or choose one from the library."
                            else "Choose a time above to place your first habit.", Modifier.weight(1f))
                    }
                }
                list.forEach { entry ->
                    val h = entry.habit
                    val alert = entry.alert
                    val custom = routine.override(h.id, day) != null
                    val label = habitTime(entry.minute)
                    Row(Modifier.fillMaxWidth().plannerGlass(18).padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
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
            CalendarNotes(day, notes, open)
            if (routine.habits.isNotEmpty()) Text(
                "Moving a habit changes this date only. Edit its daily time and alerts with the pencil.",
                style = fonts.bodySmall, color = colors.onSurfaceVariant)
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
                    if (routine.habits.isEmpty()) {
                        Hint("Save a habit, then tap a time to schedule it.")
                        TextButton({ slotChoice = null; editId = 0L }) { Text("New habit") }
                    }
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
