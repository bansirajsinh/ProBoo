package com.proboo.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.proboo.app.data.*
import com.proboo.app.tasks.*
import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterIcon as IconButton
import com.proboo.app.ui.WaterChip as FilterChip
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterDialog as AlertDialog
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val noteDate = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")

internal fun validNoteRoute(route: String?): Boolean {
    if (route == null) return false
    if (route in listOf("notes","notes/new")) return true
    val value=route.substringAfterLast('/')
    return when(route.substringBeforeLast('/')) {
        "notes/id" -> runCatching { UUID.fromString(value).toString()==value }.getOrDefault(false)
        "notes/new", "notes/day" -> com.proboo.app.widgets.widgetDay("tasks/$value") != null
        else -> false
    }
}

/** The bundle carries only the key. The full text lives in Room, including autosaved drafts. */
class NoteEditorModel(private val saved: SavedStateHandle) : ViewModel() {
    var draft by mutableStateOf<Note?>(null)
        private set
    var status by mutableStateOf("")
        private set
    var closing by mutableStateOf(false)
        private set
    private var pending: Job?=null
    private var persisted: Note?=null
    private val lock=Mutex()

    suspend fun restore(dao: NoteDao) {
        val id=saved.get<String>("editing") ?: return
        if (draft==null) {
            val value=dao.get(id)?.takeUnless { it.trashed }
            if (draft==null && saved.get<String>("editing")==id) open(value)
        }
    }

    fun open(item: Note?) {
        pending?.cancel()
        saved["editing"]=item?.id
        draft=item
        persisted=item?.takeUnless { it.blank }
        status=if (persisted!=null) "Saved" else ""
    }

    fun change(dao: NoteDao, item: Note) {
        if (closing) return
        draft=item.copy(updated=System.currentTimeMillis())
        status=if (item.blank) "Empty" else "Saving…"
        pending?.cancel()
        pending=viewModelScope.launch {
            delay(280)
            flush(dao)
        }
    }

    suspend fun flush(dao: NoteDao): Boolean = lock.withLock {
        val value=draft ?: return@withLock true
        if (value.blank) return@withLock persisted==null
        if (value==persisted) return@withLock true
        try {
            withContext(NonCancellable) {
                dao.put(value)
                if (draft?.id==value.id) persisted=value
                if (draft==value) status="Saved"
            }
            true
        } catch (_: Exception) {
            status="Save failed. Check storage and retry."
            false
        }
    }

    fun background(dao: NoteDao) {
        if (draft!=null) viewModelScope.launch { flush(dao) }
    }

    fun finish(dao: NoteDao) {
        if (closing) return
        closing=true
        pending?.cancel()
        viewModelScope.launch {
            try { if (flush(dao)) open(null) } finally { closing=false }
        }
    }
    fun clearedExisting() = draft?.blank==true && persisted!=null
}

@Composable
private fun NoteEditor(editor: NoteEditorModel, dao: NoteDao, item: Note) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val date=item.day?.let(LocalDate::parse)
    fun finish() {
        if(editor.clearedExisting()) discard=true else editor.finish(dao)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { editor.background(dao) }
    Dialog(onDismissRequest=::finish, properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        BoxWithConstraints(Modifier.fillMaxSize().aurora().safeDrawingPadding().imePadding()
            .padding(horizontal=20.dp,vertical=12.dp)) {
          val short = maxHeight < (382 * LocalDensity.current.fontScale).dp
          val body = if (short) Modifier.fillMaxWidth().verticalScroll(rememberScrollState()) else Modifier.fillMaxSize()
          Column(body, verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                IconButton(::finish) { Icon(Icons.Rounded.Close,"Close note") }
                Text(editor.status,Modifier.weight(1f).padding(horizontal=8.dp),style=fonts.labelMedium,
                    color=if(editor.status.startsWith("Save failed")) colors.error else colors.primary)
                IconButton({editor.change(dao,(editor.draft ?: item).copy(pinned=!item.pinned))}) {
                    Icon(Icons.Rounded.PushPin,if(item.pinned) "Unpin note" else "Pin note",
                        tint=if(item.pinned) colors.primary else colors.onSurfaceVariant)
                }
                Button(::finish,enabled=!editor.closing) { Text("Done") }
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton({calendar=true},Modifier.weight(1f)) {
                    Icon(Icons.Rounded.CalendarMonth,null)
                    Spacer(Modifier.width(8.dp))
                    Text(date?.format(noteDate) ?: "Add a date")
                }
                if(date!=null) IconButton({editor.change(dao,(editor.draft ?: item).copy(day=null))}) {
                    Icon(Icons.Rounded.EventBusy,"Remove date")
                }
            }
            GlassField(item.title,{editor.change(dao,(editor.draft ?: item).copy(title=it.take(180)))},
                Modifier.fillMaxWidth(),label={Text("Note title")},singleLine=true,textStyle=fonts.titleLarge)
            GlassField(item.body,{editor.change(dao,(editor.draft ?: item).copy(body=it))},
                if (short) Modifier.fillMaxWidth().height(200.dp) else Modifier.fillMaxWidth().weight(1f),
                label={Text("Note text")},textStyle=fonts.bodyLarge)
          }
        }
        if (calendar) GlassDatePicker(date ?: LocalDate.now(),"Note date",close={calendar=false}) {
            editor.change(dao,(editor.draft ?: item).copy(day=it.toString())); calendar=false
        }
        if (discard) AlertDialog({discard=false}, title={Text("Keep the last saved version?")},
            text={Text("Both fields are empty. Close to keep your saved note, or continue editing.")},
            confirmButton={TextButton({editor.open(null)}) {Text("Keep saved note")}},
            dismissButton={TextButton({discard=false}) {Text("Edit")}})
    }
}

@Composable
private fun NoteFilters(selected: String, choose: (String) -> Unit) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= (340 * scale).dp) 4 else 2
        Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            listOf("All notes","Pinned","By date","Trash").chunked(columns).forEach { labels ->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    labels.forEach { label ->
                        val active = label==selected
                        Box(Modifier.weight(1f).lens(active=active)
                            .selectable(active, role=Role.Tab, onClick={choose(label)})
                            .heightIn(min=48.dp).padding(horizontal=4.dp,vertical=10.dp),
                            contentAlignment=Alignment.Center) {
                            Text(label,style=fonts.labelLarge,color=if(active) colors.onPrimary else colors.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Notes(vm: MainModel, request: String?, consumed: () -> Unit, open: (String) -> Unit) {
    val editor: NoteEditorModel=viewModel()
    val tasks: TaskDraftModel=viewModel()
    val dao=vm.database.notes()
    val scope=rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    var pinnedOnly by rememberSaveable { mutableStateOf(false) }
    var trash by rememberSaveable { mutableStateOf(false) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<NotePreview?>(null) }
    DisposableEffect(vm) {
        onDispose {
            if (vm.message.value in listOf("Moved to Trash", "Note restored", "Note permanently deleted")) {
                vm.message.value = null
            }
        }
    }
    val matches by remember(dao,day,trash,query) { dao.list(day,trash,query.trim()) }.collectAsStateWithLifecycle(emptyList())
    val rows = remember(matches,pinnedOnly) { if (pinnedOnly) matches.filter { it.pinned } else matches }
    val list = rememberLazyListState()
    LaunchedEffect(day,trash,pinnedOnly,query) { if (list.firstVisibleItemIndex > 0) list.scrollToItem(0) }
    LaunchedEffect(request) {
        if (request==null) { editor.restore(dao); return@LaunchedEffect }
        if (!editor.flush(dao)) { consumed(); return@LaunchedEffect }
        editor.open(null)
        trash=false; pinnedOnly=false; query=""
        day=if (request.startsWith("notes/day/") || request.startsWith("notes/new/")) request.substringAfterLast('/') else null
        if (request.startsWith("notes/new")) editor.open(Note(day=day))
        if (request.startsWith("notes/id/")) {
            val note=dao.get(request.substringAfterLast('/'))?.takeUnless {it.trashed}
            if(note==null) vm.message.value="This note is no longer available." else editor.open(note)
        }
        consumed()
    }
    fun reminder(row: NotePreview) {
        scope.launch {
            val n=dao.get(row.id) ?: return@launch
            val today=LocalDate.now()
            val date=n.day?.let(LocalDate::parse)
            val start=if (date!=null && date>today) date.atTime(9,0).millis() else defaultTime()
            val plan=newTask(start)
            tasks.open(plan.copy(item=plan.item.copy(title=row.label.take(100),description=n.body.take(500))))
        }
    }
    LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=gutter,verticalArrangement=sectionSpacing) {
        item("note-tools") {
            Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
                GlassField(query, {query=it}, search = true, modifier = Modifier.fillMaxWidth(),
                    label={Text("Search notes")},singleLine=true)
                val selected = when { trash -> "Trash"; pinnedOnly -> "Pinned"; day != null -> "By date"; else -> "All notes" }
                NoteFilters(selected) { filter ->
                    if (filter=="By date") calendar=true
                    else {
                        day=null
                        pinnedOnly=filter=="Pinned"
                        trash=filter=="Trash"
                    }
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                        day?.let {
                            Text(LocalDate.parse(it).format(noteDate),style=fonts.titleSmall,color=colors.tertiary)
                        }
                        val count=rows.size
                        Text(if(count==1) "1 note" else "$count notes",style=fonts.titleMedium)
                    }
                    if (!trash) Button({pinnedOnly=false; query=""; editor.open(Note(day=day))}) {
                        Icon(Icons.Rounded.Add,null,Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("New note")
                    }
                }
            }
        }
        if (rows.isEmpty()) item {
            Panel {
                Symbol(Icons.Rounded.EditNote)
                Heading(when {query.isNotBlank() -> "No matching notes"; trash -> "Trash is empty"; pinnedOnly -> "No pinned notes"; day!=null -> "No notes for this date"; else -> "Room for an idea"})
                Hint(when {
                    query.isNotBlank() -> "Try a word from the title or text."
                    pinnedOnly -> "Use the pin on a note to keep it at the top."
                    day!=null -> "New notes will be saved to the selected date."
                    trash -> "Notes you remove stay here until you delete them permanently."
                    else -> "Write a thought, pin it or add a calendar date. Use the bell on a saved note to make a task reminder."
                })
            }
        }
        itemsIndexed(rows,key={_,note->note.id}) { index,row ->
            if (!trash && !pinnedOnly && (index==0 || rows[index-1].pinned != row.pinned)) {
                Text(if (row.pinned) "Pinned notes" else "Recent notes",Modifier.padding(bottom=12.dp),
                    style=fonts.labelLarge,color=colors.primary)
            }
            Column(Modifier.fillMaxWidth().glass().padding(20.dp),verticalArrangement=controlSpacing) {
                Column(Modifier.fillMaxWidth().clickable(enabled=!trash) {
                    scope.launch { dao.get(row.id)?.takeUnless { it.trashed }?.let(editor::open) }
                }.padding(vertical=4.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text(row.label,style=fonts.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                    if (row.title.isNotBlank() && row.preview.isNotBlank())
                        Text(row.preview,style=fonts.bodyMedium,color=colors.onSurfaceVariant,maxLines=4,overflow=TextOverflow.Ellipsis)
                    row.day?.let { Text(LocalDate.parse(it).format(noteDate),style=fonts.labelMedium,color=colors.secondary) }
                }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    if (trash) {
                        TextButton({vm.runAction { dao.trash(row.id,false); vm.message.value="Note restored" }}) { Text("Restore") }
                        TextButton({deleting=row}) { Text("Delete forever",color=colors.error) }
                    } else {
                        IconButton({vm.runAction { dao.pin(row.id,!row.pinned) }}) {
                            Icon(Icons.Rounded.PushPin,if(row.pinned) "Unpin" else "Pin", tint=if(row.pinned) colors.primary else colors.onSurfaceVariant)
                        }
                        IconButton({reminder(row)}) { Icon(Icons.Rounded.Notifications,"Create task reminder") }
                        Spacer(Modifier.weight(1f))
                        IconButton({vm.runAction { dao.trash(row.id,true); vm.message.value="Moved to Trash" }}) {
                            Icon(Icons.Rounded.DeleteOutline,"Move to Trash")
                        }
                    }
                }
            }
        }
    }
    editor.draft?.let { NoteEditor(editor,dao,it) }
    if(calendar) {
        val dated by remember(dao) {dao.calendar()}.collectAsStateWithLifecycle(emptyList())
        GlassDatePicker(day?.let(LocalDate::parse) ?: LocalDate.now(),"Notes by date", notes=dated,close={calendar=false}) {
            day=it.toString(); trash=false; pinnedOnly=false; calendar=false
        }
    }
    deleting?.let { row -> AlertDialog({deleting=null},title={Text("Delete permanently?")},text={Text(row.label)},
        confirmButton={TextButton({vm.runAction { dao.purge(row.id); vm.message.value="Note permanently deleted" }; deleting=null}){Text("Delete forever",color=colors.error)}},
        dismissButton={TextButton({deleting=null}){Text("Cancel")}}) }
    tasks.draft?.let { plan ->
        TaskEditor(plan,tasks,{open("access")}) {
            if (!tasks.busy) {
                tasks.busy=true
                scope.launch {
                    try {
                        val saved=vm.tasks.save(plan)
                        tasks.open(null)
                        vm.message.value=saved.alarm?.problem ?: saved.reminder?.problem ?: "Task saved"
                    } catch (_: Exception) { tasks.warning="Unable to save this task. Try again." }
                    finally { tasks.busy=false }
                }
            }
        }
    }
}

@Composable
internal fun CalendarNotes(day: LocalDate, notes: List<NotePreview>, open: (String)->Unit) {
    val entries=remember(day,notes) { notes.filter { it.day==day.toString() } }
    Column(Modifier.fillMaxWidth().plannerGlass(20).padding(horizontal=16.dp,vertical=12.dp),
        verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Notes  ·  ${entries.size}",Modifier.weight(1f).clickable { open("notes/day/$day") },
                style=fonts.titleSmall,color=colors.tertiary)
            TextButton({open("notes/new/$day")}) { Text("+ Add note") }
        }
        entries.take(3).forEach { n ->
            Text(n.label,Modifier.fillMaxWidth().clickable { open("notes/id/${n.id}") }.padding(vertical=10.dp),
                style=fonts.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        if(entries.size>3) TextButton({open("notes/day/$day")}) { Text("All ${entries.size} notes") }
    }
}
