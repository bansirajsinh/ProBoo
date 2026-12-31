package com.proboo.app.ui

import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterIcon as IconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.proboo.app.tasks.Chips
import com.proboo.app.tasks.TaskDraftModel
import com.proboo.app.tasks.TaskEditor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun LibraryButton(open: () -> Unit) {
    OutlinedButton(open, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(Icons.Rounded.AutoStories, null, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text("Routine library")
    }
}

private val sections = listOf("Workday", "All 150", "Top 15", "Questions")
private val topics = listOf("All topics") + RoutineIdeas.groups

@Composable
internal fun RoutineLibrary(vm: MainModel, startWithTasks: Boolean, open: (String) -> Unit) {
    var tasks by rememberSaveable { mutableStateOf(startWithTasks) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    var group by rememberSaveable { mutableIntStateOf(-1) }
    var search by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val workday = section == 0 && search.isBlank()
    val results = remember(section, group, search) { RoutineIdeas.matching(search, section, group) }
    var habitId by rememberSaveable { mutableStateOf<Int?>(null) }
    val draft: TaskDraftModel = viewModel()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val routine = rememberRoutine(vm)
    val habitNames = remember(routine.habits) { routine.habits.map { it.name.lowercase() }.toSet() }
    val taskList by vm.tasks.plans.collectAsStateWithLifecycle(emptyList())
    val taskNames = remember(taskList) { taskList.filter { !it.item.archived && it.item.completed == null }
        .map { it.item.title.lowercase() }.toSet() }
    val list = rememberLazyListState()
    fun resetScroll() { list.requestScrollToItem(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().glass().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(false, true).forEach { isTask ->
                val picked = tasks == isTask
                Surface(onClick = { tasks = isTask; focus.clearFocus() }, modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(19.dp),
                    color = if (picked) colors.primary else androidx.compose.ui.graphics.Color.Transparent,
                    contentColor = if (picked) colors.onPrimary else colors.onSurface) {
                    Row(Modifier.heightIn(min = 48.dp).padding(6.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (isTask) Icons.Rounded.TaskAlt else Icons.Rounded.Repeat, null, Modifier.size(19.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(if (isTask) "Tasks" else "Habits", style = fonts.titleSmall)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        GlassField(search, { search = it; resetScroll() }, search = true, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Search all 185 ideas") }, shape = RoundedCornerShape(20.dp),
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (search.isNotEmpty()) IconButton({ search = ""; focus.clearFocus(); resetScroll() }) {
                    Icon(Icons.Rounded.Close, "Clear search")
                }
            })
        if (search.isBlank()) Chips(sections, sections[section]) {
            section = sections.indexOf(it)
            focus.clearFocus()
            resetScroll()
        }
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(top = 16.dp, bottom = 36.dp),
            verticalArrangement = sectionSpacing) {
            item("heading") {
                when {
                    search.isNotBlank() -> {
                        Heading(when (results.size) {
                            0 -> "No matching ideas"
                            1 -> "1 result"
                            else -> "${results.size} results"
                        })
                        if (results.isEmpty()) Hint("Try a shorter word or an idea number.")
                    }
                    section == 0 -> Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Symbol(Icons.Rounded.LaptopMac)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Heading("Work from home")
                                Text("${habitTime(600)} – ${habitTime(1020)}", style = fonts.titleMedium,
                                    color = colors.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                        Hint(if (tasks) "Study and work tasks repeat on weekdays. Other tasks start as one-time events. Change any schedule before saving."
                            else "Choose a few daily habits for learning, breaks and a quiet evening. Tap + to adjust the time and alerts before saving.")
                    }
                    section == 1 -> Box {
                        OutlinedButton({ menu = true }, Modifier.fillMaxWidth()) {
                            Text(topics[group + 1], Modifier.weight(1f))
                            Icon(Icons.Rounded.ExpandMore, null)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            topics.forEachIndexed { index, label ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    menu = false; group = index - 1; resetScroll()
                                })
                            }
                        }
                    }
                    section == 2 -> Heading("15 starting priorities")
                    else -> Heading("20 questions for reflection")
                }
            }
            items(results, key = { it.id }) { idea ->
                val exists = idea.name.lowercase() in if (tasks) taskNames else habitNames
                val caption = when {
                    workday -> when (idea.id) {
                        1 -> "Before work"
                        92 -> "Learning & focus"
                        12 -> "Lunch & afternoon"
                        19 -> "After work"
                        185 -> "Night routine"
                        else -> null
                    }
                    section == 1 && group < 0 && search.isBlank() && (idea.id - 1) % 10 == 0 ->
                        RoutineIdeas.groups[(idea.id - 1) / 10]
                    else -> null
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (caption != null) Text(caption, Modifier.padding(top = 8.dp),
                        style = fonts.titleMedium, color = colors.primary)
                    Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text((if (workday) "" else "#${idea.id}   ·   ") + habitTime(idea.minute),
                                    style = fonts.labelLarge, color = colors.primary)
                                Heading(idea.name)
                            }
                            Spacer(Modifier.width(10.dp))
                            IconButton({
                                focus.clearFocus()
                                if (tasks) draft.open(idea.task(workday)) else habitId = idea.id
                            }, Modifier.size(48.dp).background(colors.primary.copy(alpha = .15f), CircleShape)) {
                                Icon(Icons.Rounded.Add, if (tasks) "Add task · ${idea.name}" else "Add habit · ${idea.name}",
                                    tint = colors.primary)
                            }
                        }
                        Hint(idea.description)
                        if (exists) Text(if (tasks) "Already in your tasks" else "Already in your habits",
                            style = fonts.labelMedium, color = colors.primary)
                    }
                }
            }
        }
    }
    habitId?.let { id ->
        val idea = RoutineIdeas.all[id - 1]
        HabitEditor(vm, null, null, open, idea = idea, saved = { vm.message.value = "Habit saved" }) {
            habitId = null
        }
    }
    draft.draft?.let { plan ->
        TaskEditor(plan, draft, { open("access") }) {
            if (!draft.busy) {
                draft.busy = true
                scope.launch {
                    try {
                        val result = vm.tasks.save(plan)
                        draft.open(null)
                        vm.message.value = result.alarm?.problem ?: result.reminder?.problem ?: "Task saved"
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        draft.warning = "Could not save this task. Check storage and try again."
                    } finally { draft.busy = false }
                }
            }
        }
    }
}
