package com.proboo.app.ui

import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterIcon as IconButton
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.*
import com.proboo.app.focus.*
import com.proboo.app.limits.*
import com.proboo.app.tasks.*
import java.time.format.DateTimeFormatter

private data class Tab(val id: String,val title:String,val icon:ImageVector)
private val tabs = listOf(
    Tab("home","Home",Icons.Rounded.Home),
    Tab("limits","App limits",Icons.Rounded.Timelapse),
    Tab("focus","Focus",Icons.Rounded.CenterFocusStrong),
    Tab("tasks","Tasks",Icons.Rounded.CheckCircleOutline),
    Tab("notes","Notes",Icons.Rounded.EditNote),
    Tab("analytics","Analytics",Icons.Rounded.BarChart)
)
private val tabRoutes = tabs.map { it.id }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Shell(vm: MainModel, profile: Profile, destination:String?, consumed:()->Unit) {
    val active by LimitService.connected.collectAsStateWithLifecycle()
    val feedback = remember { SnackbarHostState() }
    val notice by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(notice) {
        notice?.let { feedback.showSnackbar(it); vm.message.value=null }
    }
    if (!profile.ready) {
        Box(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().imePadding()) {
            Welcome(vm,profile,active)
            ProSnackbarHost(feedback, Modifier.align(Alignment.BottomCenter))
        }
        return
    }

    val nav = rememberNavController()
    val current by nav.currentBackStackEntryAsState()
    val route = current?.destination?.route ?: "home"
    val tab = tabs.find { it.id == route }
    var noteRequest by rememberSaveable { mutableStateOf<String?>(null) }
    var taskDate by rememberSaveable { mutableStateOf<Long?>(null) }
    var add by rememberSaveable { mutableStateOf(false) }
    var alarm by rememberSaveable { mutableStateOf(false) }
    var wallet by rememberSaveable { mutableStateOf(false) }
    var taskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var taskTitle by rememberSaveable { mutableStateOf("") }
    val today by vm.today.collectAsStateWithLifecycle()
    val open: (String) -> Unit = { target ->
        val widgetDate = com.proboo.app.widgets.widgetDay(target)
        val screen = if (validNoteRoute(target)) {
            noteRequest=target
            "notes"
        } else if (widgetDate != null) {
            taskDate = widgetDate.toEpochDay()
            "tasks"
        } else when (target) {
            "add" -> { add = true; "tasks" }
            "wallet" -> { wallet = true; "focus" }
            else -> target
        }
        val isTab = screen in tabRoutes
        if (isTab) {
            // A shortcut can switch tabs while a detail screen is open. Save
            // only the tab itself so returning to Tasks cannot reopen Habits.
            while (nav.currentDestination?.route !in tabRoutes && nav.previousBackStackEntry != null) {
                if (!nav.popBackStack()) break
            }
        }
        if (screen != nav.currentDestination?.route) nav.navigate(screen) {
            if (isTab) {
                popUpTo("home") { saveState=true }
                restoreState = screen != "home"
            }
            launchSingleTop=true
        }
    }
    LaunchedEffect(destination) {
        if (validNoteRoute(destination) || com.proboo.app.widgets.widgetDay(destination) != null || destination in tabRoutes + listOf("readings","widgets","add","wallet","habits","calendar","access","library","task-library")) open(destination!!)
        consumed()
    }
    val large = LocalDensity.current.fontScale > 1.24f
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    TaskAlarmPrompt(vm.tasks)
    FocusCompletion(vm)
    if(alarm) QuickAlarm(vm,{alarm=false}) {open("access")}
    Scaffold(
        modifier=Modifier.aurora().imePadding(),
        containerColor=androidx.compose.ui.graphics.Color.Transparent,
        contentColor=colors.onBackground,
        snackbarHost={ ProSnackbarHost(feedback) },
        topBar={
            Row(Modifier.fillMaxWidth().statusBarsPadding().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start=if(tab==null) 8.dp else 20.dp,end=14.dp,top=10.dp,bottom=6.dp),
                horizontalArrangement=Arrangement.spacedBy(5.dp),
                verticalAlignment=Alignment.CenterVertically) {
                if(tab==null) IconButton(onClick={ nav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack,"Go back")
                }
                Column(Modifier.weight(1f)) {
                    if(route=="home") Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),
                        style=fonts.bodySmall,color=colors.onSurfaceVariant)
                    Text(when(route) {
                        "home" -> "Hello" + profile.name.takeIf { it.isNotBlank() }?.let { ", $it" }.orEmpty()
                        "readings" -> "Reading library"
                        "notes" -> "Notes"
                        "widgets" -> "Home screen widgets"
                        "settings" -> "Your space"
                        "profile" -> "Profile"
                        "calendar" -> "Daily planner"
                        "privacy" -> "Privacy"
                        "habits" -> "Habits"
                        "library", "task-library" -> "Routine library"
                        "access" -> "Permission centre"
                        else -> tab?.title.orEmpty()
                    },style=fonts.headlineMedium, maxLines=2, overflow=TextOverflow.Ellipsis)
                }
                if(tab!=null) {
                    if(route=="home") IconButton(onClick={open("calendar")}) { Icon(Icons.Rounded.CalendarMonth,"Daily planner") }
                    IconButton(onClick={alarm=true}) { Icon(Icons.Rounded.Alarm,"Quick alarm") }
                    IconButton(onClick={open("settings")}) { Icon(Icons.Rounded.Settings,"Settings") }
                    if(!large && width >= (if(route=="home") 410.dp else 360.dp)) {
                        Box(Modifier.size(48.dp).clip(CircleShape).clickable { open("profile") }
                            .semantics { contentDescription="Profile" }, contentAlignment=Alignment.Center) {
                            Box(Modifier.size(38.dp).lens(),
                                contentAlignment=Alignment.Center) {
                                Text(profile.name.firstOrNull()?.uppercase() ?: "P",color=colors.onPrimaryContainer,style=fonts.titleMedium)
                            }
                        }
                    }
                }
            }
        },
        bottomBar={
            if (!WindowInsets.isImeVisible) Column(Modifier.fillMaxWidth().navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                horizontalAlignment=Alignment.CenterHorizontally) {
                if(tab!=null) FloatingTabs(tab,open)
                Signature(Modifier.padding(bottom=4.dp))
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),contentAlignment=Alignment.TopCenter) {
            NavHost(nav,"home",Modifier.widthIn(max=760.dp).fillMaxSize(),
                enterTransition={fadeIn(tween(180))+slideInHorizontally(tween(200)) { it/18 }},
                exitTransition={fadeOut(tween(150))}) {
                composable("home") { Home(vm,profile,active,open) }
                composable("limits") {
                    val focusing by vm.focus.blocking.collectAsStateWithLifecycle(false)
                    LimitsScreen(vm.limits, active, focusing) { open("access") }
                }
                composable("tasks") { TasksScreen(vm.tasks,add,{add=false},{id,title ->
                    taskId=id; taskTitle=title; open("focus")
                }, { open("access") }, { open("task-library") },taskDate,vm.database.notes(),open) { taskDate=null } }
                composable("focus") {
                    FocusScreen(vm.focus,vm.limits,active,{open("access")},taskId?.let { it to taskTitle }, wallet) {
                        taskId=null; wallet=false
                    }
                }
                composable("analytics") { Analytics(vm,profile,active,open) }
                composable("readings") { ReadingsScreen(vm) }
                composable("notes") { Notes(vm,noteRequest,{noteRequest=null},open) }
                composable("widgets") { WidgetGallery() }
                composable("settings") { SettingsPanel(vm,profile,open) }
                composable("access") { PermissionCentre(vm,active) }
                composable("privacy") { Privacy(vm) }
                composable("habits") { HabitScreen(vm,open) }
                composable("library") { RoutineLibrary(vm, false, open) }
                composable("task-library") { RoutineLibrary(vm, true, open) }
                composable("calendar") { Planner(vm,open) }
                composable("profile") {
                    androidx.compose.foundation.lazy.LazyColumn(contentPadding=gutter, verticalArrangement=sectionSpacing) {
                        item { ProfileEditor(profile,vm) }
                        item { Achievements(vm) }
                        item { TextButton({open("settings")}) { Text("Settings and goals") } }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingTabs(active: Tab, open:(String)->Unit) {
    val haptic=LocalHapticFeedback.current
    val scale=LocalDensity.current.fontScale
    val glass=listOf(Color(0xB02A426C),Color(0xDB070D22),Color(0x9F241B4B))
    val rim=Brush.linearGradient(listOf(Color(0xA6E4EFFF),Color(0x28B6D8FF),
        Color(0x4CDAF5FF),Color(0x81CBB1FF)))
    val accent=Color(0xFFB7FFF0)
    val fg=Color(0xFFF0F7FF)
    val line=Color(0x9693A4ED)
    val selected=listOf(Color(0x9265A5C2),Color(0x64425C9C))
    val short=with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() < 490.dp }
    BoxWithConstraints(Modifier.padding(horizontal=12.dp,vertical=10.dp)
        .widthIn(max=520.dp).fillMaxWidth()
        .shadow(12.dp,CircleShape,clip=false,ambientColor=Color(0x441D5446),spotColor=Color(0x55041720))
        .clip(CircleShape).background(Brush.linearGradient(glass)).waterReflection()
        .drawWithCache {
            val shine=Brush.verticalGradient(listOf(Color.White.copy(.16f),Color.Transparent,Color.Transparent,Color.White.copy(.06f)))
            val streak=Brush.horizontalGradient(listOf(Color.Transparent,Color.White.copy(.5f),Color.Transparent))
            onDrawBehind {
                drawRect(shine)
                drawLine(streak,Offset(0f,1.dp.toPx()),Offset(size.width*.72f,1.dp.toPx()),1.dp.toPx())
            }
        }.border(1.dp,rim,CircleShape).padding(6.dp)) {
        val cell=maxWidth/tabs.size
        val compact=short || cell < (55f*scale).dp
        val height=if(compact)52.dp else 64.dp
        val x by animateDpAsState(cell*tabs.indexOf(active),spring(dampingRatio=.86f,stiffness=420f))
        Box(Modifier.offset {IntOffset(x.roundToPx(),0)}.width(cell).height(height)
            .clip(CircleShape).background(Brush.verticalGradient(selected))
            .border(1.dp,Brush.verticalGradient(listOf(Color.White.copy(.62f),line)),CircleShape))
        Row(Modifier.fillMaxWidth().height(height).selectableGroup()) {
            for (item in tabs) {
                val current=item==active
                val ink by animateColorAsState(if(current)accent else fg,tween(180))
                val zoom by animateFloatAsState(if(current)1.09f else 1f,tween(180))
                Column(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                    .selectable(current,role=Role.Tab,onClick={
                        if(!current) {haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove);open(item.id)}
                    }),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    val shortLabel = item.id=="limits" && cell < (72f*scale).dp
                    Icon(item.icon,if(compact || shortLabel)item.title else null,Modifier.size(23.dp)
                        .graphicsLayer {scaleX=zoom;scaleY=zoom},tint=ink)
                    if(!compact) {
                        Spacer(Modifier.height(4.dp))
                        Text(if(shortLabel) "Limits" else item.title,style=fonts.labelSmall.copy(fontSize=11.sp),
                            color=ink,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
