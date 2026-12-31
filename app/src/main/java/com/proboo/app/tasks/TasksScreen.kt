package com.proboo.app.tasks

import com.proboo.app.ui.GlassField

import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterIcon as IconButton
import com.proboo.app.ui.WaterChip as FilterChip
import com.proboo.app.ui.GlassMonth
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import com.proboo.app.ui.ProSnackbarHost
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.proboo.app.data.ToneSettings
import com.proboo.app.ui.glass
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.*

internal val priorities = listOf("Urgent", "High", "Medium", "Low")
private val views = listOf("Today", "Tomorrow", "Calendar", "Upcoming", "All tasks", "Completed", "Pending",
    "Overdue", "Priority", "Category", "Archived")
private val sortOptions = listOf("Due date", "Priority", "Category", "Title", "Newest", "Manual")
@Composable
internal fun Long.label(): String {
    val date = local()
    return date.format(DateTimeFormatter.ofPattern("d MMM")) + " · " +
        date.format(taskTime(ToneSettings.use24(LocalContext.current)))
}

class TaskDraftModel : ViewModel() {
    var draft by mutableStateOf<Plan?>(null)
    var busy by mutableStateOf(false)
    var warning by mutableStateOf<String?>(null)
    fun open(plan: Plan?) {
        draft = plan
        warning = null
    }
}

private fun CoroutineScope.update(repo: TaskRepository, action: suspend () -> Unit) = launch {
    try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        repo.error.value = "Could not update your tasks. Check device storage and try again."
    }
}

@Composable
private fun taskPlans(repo: TaskRepository): List<Plan> {
    val flow = remember(repo) {
        repo.plans.catch { repo.error.value = "Unable to load tasks. Check storage and reopen ProBoo." }
    }
    val list by flow.collectAsStateWithLifecycle(emptyList())
    return list
}

@Composable
fun Upcoming(repo: TaskRepository, openTasks: () -> Unit) {
    val list = taskPlans(repo)
    val scope = rememberCoroutineScope()
    val pending = list.filter { !it.item.archived && it.item.completed == null }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Up next", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(openTasks) { Text("View tasks") }
        }
        if (pending.isEmpty()) {
            Text("Your list is clear. Add a task when you're ready.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        pending.take(3).forEach { p ->
            Row(Modifier.fillMaxWidth().clickable(onClick = openTasks).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                CheckTask(p.item) { scope.update(repo) { repo.setDone(p.item.id, true) } }
                Column(Modifier.weight(1f)) {
                    Text(p.item.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(p.item.due.label(), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val next = pending.filter { it.alarm?.delivered == false && it.alarm.problem == null &&
            it.alarm.trigger() > System.currentTimeMillis() }.minByOrNull { it.alarm!!.trigger() }
        next?.let {
            Row(Modifier.fillMaxWidth().clickable(onClick = openTasks).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Alarm, "Next alarm", tint = MaterialTheme.colorScheme.primary)
                Text("${it.alarm!!.trigger().label()} · ${it.item.title}", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private fun visibleTasks(
    all: List<Plan>, filter: String, today: LocalDate, selected: LocalDate,
    query: String, facet: String, sort: String, now: Long
): List<Plan> {
    val matches = all.filter { p ->
        val t = p.item
        val date = t.due.local().toLocalDate()
        val pending = t.completed == null
        t.archived == (filter == "Archived") && when (filter) {
            "Today" -> date == today
            "Tomorrow" -> date == today.plusDays(1)
            "Upcoming" -> date > today && pending
            "Completed" -> !pending
            "Pending" -> pending
            "Overdue" -> pending && t.due < now
            "Calendar" -> date == selected
            "Priority" -> facet == "All" || priorities[t.priority] == facet
            "Category" -> facet == "All" || t.category == facet
            else -> true
        } && (query.isBlank() || listOf(t.title, t.notes, t.description, t.tags, t.category)
            .any { it.contains(query.trim(), ignoreCase = true) })
    }
    return when (sort) {
        "Priority" -> matches.sortedBy { it.item.priority }
        "Category" -> matches.sortedBy { it.item.category.lowercase() }
        "Newest" -> matches.sortedByDescending { it.item.id }
        "Title" -> matches.sortedBy { it.item.title.lowercase() }
        "Manual" -> matches.sortedBy { it.item.position }
        else -> matches.sortedBy { it.item.completed != null }
    }
}

@Composable
fun TasksScreen(repo: TaskRepository, add: Boolean, consumed: () -> Unit,
    focus: (Long, String) -> Unit, permissions: () -> Unit, library: (() -> Unit)? = null,
    requestedDate: Long? = null, noteDao: com.proboo.app.data.NoteDao? = null,
    open: (String) -> Unit = {}, dateConsumed: () -> Unit = {}) {
    val model: TaskDraftModel = viewModel()
    val list = taskPlans(repo)
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(30000) } }
    val today = now.local().toLocalDate()
    var view by rememberSaveable { mutableStateOf("Today") }
    var sort by rememberSaveable { mutableStateOf("Due date") }
    var facet by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var calendar by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val filterDay = when (view) {
        "Calendar" -> LocalDate.ofEpochDay(calendar)
        "Tomorrow" -> today.plusDays(1)
        else -> today
    }
    val rows = remember(list, view, filterDay, query, facet, sort, now) {
        visibleTasks(list, view, today, filterDay, query, facet, sort, now)
    }
    val error by repo.error.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val state = rememberLazyListState()

    fun create() {
        val start = if (filterDay == today) defaultTime() else filterDay.atTime(9, 0).millis()
        model.open(newTask(start))
    }

    LaunchedEffect(requestedDate) {
        if (requestedDate != null) {
            calendar = requestedDate
            view = "Calendar"
            query = ""
            sort = "Due date"
            state.scrollToItem(0)
            dateConsumed()
        }
    }
    LaunchedEffect(add) { if (add) { create(); consumed() } }
    LaunchedEffect(error) {
        error?.let { snack.showSnackbar(it); repo.error.value = null }
    }

    fun remove(p: Plan) {
        scope.update(repo) {
            repo.delete(p)
            if (snack.showSnackbar("Task deleted", "Undo", duration = SnackbarDuration.Long) ==
                SnackbarResult.ActionPerformed) repo.undo(p)
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = state, contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 112.dp),
            verticalArrangement = com.proboo.app.ui.sectionSpacing) {
            item("views") {
                Column(verticalArrangement = com.proboo.app.ui.controlSpacing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                        Text("${rows.count { it.item.completed != null }} of ${rows.size} done",
                            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (library != null) IconButton(library) {
                            Icon(Icons.Outlined.AutoStories, "Routine library")
                        }
                        IconButton({ search = !search; if (!search) query = "" }) {
                            Icon(if (search) Icons.Outlined.Close else Icons.Outlined.Search,
                                if (search) "Close search" else "Search tasks")
                        }
                        var sorting by remember { mutableStateOf(false) }
                        Box {
                            IconButton({ sorting = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "Sort by $sort") }
                            DropdownMenu(sorting, { sorting = false }) {
                                sortOptions.forEach { option ->
                                    DropdownMenuItem(text = { Text(if (sort == option) "✓  $option" else option) },
                                        onClick = {
                                            sort = option
                                            if (sort == "Manual") { view = "All tasks"; query = "" }
                                            sorting = false
                                        })
                                }
                            }
                        }
                    }
                    AnimatedVisibility(search) {
                        GlassField(query, { query = it }, search = true, label = { Text("Search this view") },
                            singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            shape = RoundedCornerShape(16.dp))
                    }
                    Chips(views, view) {
                        view = it
                        facet = "All"
                        if (it == "Category" || it == "Priority") sort = it
                        else if (sort == "Manual" && it != "All tasks") sort = "Due date"
                    }
                    if (view == "Priority" || view == "Category") {
                        Chips(listOf("All") + if (view == "Priority") priorities
                            else list.filterNot { it.item.archived }.map { it.item.category }.distinct().sorted(),
                            facet) { facet = it }
                    }
                    if (view == "Calendar") {
                        val dates = remember(list) { list.filterNot { it.item.archived }.map { p ->
                            val t = p.item
                            TaskStat(t.id,t.title,t.due,t.completed)
                        } }
                        val notes by remember(noteDao) {
                            noteDao?.calendar() ?: kotlinx.coroutines.flow.flowOf(emptyList())
                        }.collectAsStateWithLifecycle(emptyList())
                        GlassMonth(filterDay, dates, notes=notes) { calendar = it.toEpochDay() }
                        if (noteDao!=null) com.proboo.app.ui.CalendarNotes(filterDay,notes,open)
                    }
                    if (sort == "Manual" && query.isBlank())
                        Text("Drag the handles to reorder tasks", style = MaterialTheme.typography.bodySmall)
                    if (list.any { it.item.completed == null && !it.item.archived &&
                            (it.alarm?.problem != null || it.reminder?.problem != null) }) {
                        TextButton(permissions) { Text("Some alerts need attention · Check access") }
                    }
                }
            }
            if (rows.isEmpty()) item("empty") {
                Column(Modifier.fillMaxWidth().padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.TaskAlt, null, Modifier.size(34.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text(if (query.isNotEmpty()) "No matches" else "Nothing here yet",
                        style = MaterialTheme.typography.titleMedium)
                    Text(if (query.isNotEmpty()) "Try another word or view." else "Plan a small next step.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(::create) { Text("Add task") }
                }
            }
            itemsIndexed(rows, key = { _, plan -> plan.item.id }) { index, plan ->
                val item = plan.item
                val canDrag = sort == "Manual" && query.isBlank()
                fun move(target: Int) {
                    if (target in rows.indices && target != index) {
                        val ids = rows.map { it.item.id }.toMutableList()
                        ids.add(target, ids.removeAt(index))
                        scope.update(repo) { repo.reorder(ids) }
                    }
                }
                TaskRow(
                    plan, now, Modifier.animateItem(),
                    edit = { model.open(plan.copy(steps = plan.steps.sortedBy { it.step })) },
                    toggle = { scope.update(repo) { repo.setDone(item.id, item.completed == null) } },
                    step = { s -> scope.update(repo) { repo.step(s) } },
                    duplicate = {
                        model.open(plan.copy(item = item.copy(id = 0, taskId = 0, ordinal = 0,
                            title = "${item.title} (copy)", archived = false, actual = 0, completed = null,
                            spawned = false, position = System.currentTimeMillis()),
                            steps = plan.steps.sortedBy { it.step }.map { it.copy(done = false) },
                            reminder = plan.reminder?.copy(delivered = false, beforeDelivered = false, problem = null),
                            alarm = plan.alarm?.copy(delivered = false, beforeDelivered = false, problem = null, snooze = null)))
                    },
                    archive = { scope.update(repo) { repo.save(plan.copy(item = item.copy(archived = !item.archived))) } },
                    delete = { remove(plan) },
                    focus = { focus(item.id, item.title) },
                    handle = {
                        if (canDrag) DragHandle(state, index, item.id, ::move)
                    }
                )
            }
        }
        ExtendedFloatingActionButton(onClick = ::create, icon = { Icon(Icons.Outlined.Add, null) },
            text = { Text("Add task") }, containerColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
        ProSnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
    }

    model.draft?.let { draft ->
        TaskEditor(draft, model, permissions) {
            if (!model.busy) {
                model.busy = true
                // The repository writes on IO. All post-save changes to the
                // editor and list must run on Android's UI thread.
                scope.launch(Dispatchers.Main.immediate) {
                    try {
                        val result = repo.save(draft)
                        model.open(null)
                        // The observed list can still contain the pre-save rows.
                        val matchesView = visibleTasks(listOf(result), view, today, filterDay,
                            query, facet, sort, now).isNotEmpty()
                        if (!matchesView) {
                            view = if (result.item.archived) "Archived" else "Calendar"
                            calendar = result.item.due.local().toLocalDate().toEpochDay()
                            query = ""
                            if (sort == "Manual") sort = "Due date"
                        }
                        // Defer positioning until Compose measures the updated list.
                        if (!matchesView || draft.item.id == 0L) state.requestScrollToItem(0)
                        val problem = result.alarm?.problem ?: result.reminder?.problem
                        if (problem != null) launch { snack.showSnackbar(problem) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        model.warning = if (e.message?.startsWith("Task changed") == true) e.message
                            else "Could not save your task. Check storage and try again."
                    } finally {
                        model.busy = false
                    }
                }
            }
        }
    }
}

@Composable
internal fun Chips(items: List<String>, picked: String, select: (String) -> Unit) {
    val scroll = rememberScrollState()
    LaunchedEffect(picked) { if (picked == items.firstOrNull()) scroll.scrollTo(0) }
    Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { choice ->
            FilterChip(choice == picked, { select(choice) }, { Text(choice) }, shape = CircleShape)
        }
    }
}

@Composable
private fun DragHandle(state: LazyListState, index: Int, id: Long, move: (Int) -> Unit) {
    var distance by remember { mutableFloatStateOf(0f) }
    val current by rememberUpdatedState(move)
    Box(Modifier.size(48.dp).semantics {
        contentDescription = "Reorder task"
        customActions = listOf(
            CustomAccessibilityAction("Move up") { current(index - 1); true },
            CustomAccessibilityAction("Move down") { current(index + 1); true }
        )
    }.pointerInput(index) {
        detectVerticalDragGestures(
            onDragStart = { distance = 0f },
            onDragCancel = { distance = 0f },
            onDragEnd = {
                val options = state.layoutInfo.visibleItemsInfo.filter { it.key is Long }
                val centre = options.find { it.key == id }?.let { it.offset + it.size / 2 }
                if (centre != null) {
                    options.minByOrNull { abs(it.offset + it.size / 2 - centre - distance) }
                        ?.let { current(it.index - 1) }
                }
                distance = 0f
            }
        ) { change, dy -> change.consume(); distance += dy }
    }, contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.DragHandle, null, Modifier.offset { IntOffset(0, distance.roundToInt()) })
    }
}

@Composable
private fun CheckTask(item: TaskOccurrenceEntity, toggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Checkbox(checked = item.completed != null, onCheckedChange = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        toggle()
    }, modifier = Modifier.semantics { contentDescription = "Complete ${item.title}" })
}

@Composable
private fun TaskRow(
    plan: Plan, now: Long, modifier: Modifier,
    edit: () -> Unit, toggle: () -> Unit, step: (SubtaskEntity) -> Unit,
    duplicate: () -> Unit, archive: () -> Unit, delete: () -> Unit, focus: () -> Unit,
    handle: @Composable () -> Unit
) {
    val item = plan.item
    val done = item.completed != null
    val overdue = !done && item.due < now
    var menu by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var dx by remember { mutableFloatStateOf(0f) }
    val currentToggle by rememberUpdatedState(toggle)
    val currentDelete by rememberUpdatedState(delete)
    val alpha by animateFloatAsState(if (done) .7f else 1f, label = "Completion")
    val cs = MaterialTheme.colorScheme
    Box(modifier) {
        if (dx != 0f) Box(Modifier.matchParentSize().background(
            if (dx > 0) cs.primaryContainer else cs.errorContainer, RoundedCornerShape(20.dp)).padding(16.dp),
            contentAlignment = if (dx > 0) Alignment.CenterStart else Alignment.CenterEnd) {
            Icon(if (dx > 0) Icons.Outlined.TaskAlt else Icons.Outlined.Delete, null,
                tint = if (dx > 0) cs.onPrimaryContainer else cs.onErrorContainer)
        }
        Surface(onClick = edit, modifier = Modifier.fillMaxWidth().offset { IntOffset(dx.roundToInt(), 0) }
            .pointerInput(item.id) {
                detectHorizontalDragGestures(onDragEnd = {
                    if (dx > size.width * .34f) currentToggle()
                    if (dx < -size.width * .34f) currentDelete()
                    dx = 0f
                }, onDragCancel = { dx = 0f }) { change, offset ->
                    change.consume()
                    dx = (dx + offset).coerceIn(-size.width * .55f, size.width * .55f)
                }
            }.glass(), shape = RoundedCornerShape(24.dp), color = Color.Transparent, contentColor = cs.onSurface) {
            Column(Modifier.padding(vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CheckTask(item, toggle)
                    Column(Modifier.weight(1f).alpha(alpha), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.title, fontWeight = FontWeight.SemiBold,
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None)
                        Text("${item.due.label()}  ·  ${priorities[item.priority]}",
                            style = MaterialTheme.typography.labelMedium, color = if (overdue) cs.error else cs.onSurfaceVariant)
                        Text(item.category + if (item.cycle != "Once") "  /  ${item.cycle}" else "",
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        if (!done && !item.archived) {
                            plan.reminder?.let { AlertLine(false, it.time, it.delivered, it.problem) }
                            plan.alarm?.let { AlertLine(true, it.trigger(), it.delivered, it.problem) }
                        }
                    }
                    handle()
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, "Options for ${item.title}") }
                        DropdownMenu(menu, { menu = false }) {
                            @Composable fun option(label: String, action: () -> Unit) {
                                DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; action() })
                            }
                            option("Edit", edit)
                            if (!done && !item.archived) option("Start focus", focus)
                            option("Duplicate", duplicate)
                            option(if (item.archived) "Unarchive" else "Archive", archive)
                            option("Delete", delete)
                        }
                    }
                }
                if (plan.steps.isNotEmpty()) {
                    val progress = plan.steps.count { it.done } / plan.steps.size.toFloat()
                    Row(Modifier.clickable { expanded = !expanded }.heightIn(min = 48.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f))
                        Text("${(progress * 100).roundToInt()}% checklist", style = MaterialTheme.typography.labelMedium)
                        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, "Toggle checklist")
                    }
                    AnimatedVisibility(expanded) {
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            plan.steps.sortedBy { it.step }.forEach { sub ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(sub.done, { step(sub) }, Modifier.semantics { contentDescription = sub.title })
                                    Text(sub.title)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertLine(alarm: Boolean, time: Long, delivered: Boolean, issue: String?) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (alarm) Icons.Outlined.Alarm else Icons.Outlined.Notifications,
            if (alarm) "Alarm" else "Reminder", Modifier.size(16.dp))
        Text(issue ?: if (delivered) "Delivered" else time.label(), style = MaterialTheme.typography.labelSmall,
            color = if (issue != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

