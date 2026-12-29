package com.proboo.app.ui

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
    Tab("analytics","Analytics",Icons.Rounded.BarChart)
)
private val tabRoutes = tabs.map { it.id }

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
    var add by rememberSaveable { mutableStateOf(false) }
    var alarm by rememberSaveable { mutableStateOf(false) }
    var wallet by rememberSaveable { mutableStateOf(false) }
    var taskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var taskTitle by rememberSaveable { mutableStateOf("") }
    val today by vm.today.collectAsStateWithLifecycle()
    val open: (String) -> Unit = { target ->
        val screen = when (target) {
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
        if (destination in tabRoutes + listOf("wallet","habits","calendar","access","library","task-library")) open(destination!!)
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
                .padding(start=if(tab==null) 4.dp else 20.dp,end=12.dp,top=6.dp,bottom=6.dp),
                verticalAlignment=Alignment.CenterVertically) {
                if(tab==null) IconButton(onClick={ nav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack,"Go back")
                }
                Column(Modifier.weight(1f)) {
                    if(route=="home") Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),
                        style=fonts.bodySmall,color=colors.onSurfaceVariant)
                    Text(when(route) {
                        "home" -> "Hello" + profile.name.takeIf { it.isNotBlank() }?.let { ", $it" }.orEmpty()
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
                    if(!large && (route!="home" || width>=390.dp)) {
                        Box(Modifier.size(48.dp).clip(CircleShape).clickable { open("profile") }
                            .semantics { contentDescription="Profile" }, contentAlignment=Alignment.Center) {
                            Box(Modifier.size(38.dp).background(colors.primaryContainer,CircleShape),
                                contentAlignment=Alignment.Center) {
                                Text(profile.name.firstOrNull()?.uppercase() ?: "P",color=colors.onPrimaryContainer,style=fonts.titleMedium)
                            }
                        }
                    }
                }
            }
        },
        bottomBar={
            Column(Modifier.fillMaxWidth().navigationBarsPadding()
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
                }, { open("access") }, { open("task-library") }) }
                composable("focus") {
                    FocusScreen(vm.focus,vm.limits,active,{open("access")},taskId?.let { it to taskTitle }, wallet) {
                        taskId=null; wallet=false
                    }
                }
                composable("analytics") { Analytics(vm,profile,active,open) }
                composable("settings") { SettingsPanel(vm,profile,open) }
                composable("access") { PermissionCentre(vm,active) }
                composable("privacy") { Privacy(vm) }
                composable("habits") { HabitScreen(vm,open) }
                composable("library") { RoutineLibrary(vm, false, open) }
                composable("task-library") { RoutineLibrary(vm, true, open) }
                composable("calendar") { Planner(vm,open) }
                composable("profile") {
                    androidx.compose.foundation.lazy.LazyColumn(contentPadding=gutter) {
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
    val dark=colors.background.luminance()<.5f
    val glass=if(dark) listOf(Color(0x66348491),Color(0x78172841),Color(0x7846346D))
        else listOf(Color(0xCAFFFFFF),Color(0x97E8F8FF),Color(0xCAB9E8EF))
    val rim=Brush.linearGradient(if(dark)listOf(Color(0x9AE4FFF9),Color(0x287EDACC),
        Color(0x4CDAF5FF),Color(0x81CBB1FF)) else listOf(Color.White,Color(0x8525817F),Color.White))
    val accent=if(dark)Color(0xFFD4FFBD) else Color(0xFF004D39)
    val fg=if(dark)Color(0xFFF0F7FF) else Color(0xFF173A42)
    val line=if(dark)Color(0x663AFAE1) else Color.White
    val selected=if(dark)listOf(Color(0x7857BEC1),Color(0x4D589B75))
        else listOf(Color(0xCC8CE2CE),Color(0x82B1E9C8))
    val short=with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() < 490.dp }
    BoxWithConstraints(Modifier.padding(horizontal=14.dp,vertical=7.dp)
        .widthIn(max=520.dp).fillMaxWidth()
        .shadow(12.dp,CircleShape,clip=false,ambientColor=Color(0x441D5446),spotColor=Color(0x55041720))
        .clip(CircleShape).background(Brush.linearGradient(glass))
        .drawWithCache {
            val shine=Brush.verticalGradient(listOf(Color.White.copy(.16f),Color.Transparent,Color.Transparent,Color.White.copy(.06f)))
            val streak=Brush.horizontalGradient(listOf(Color.Transparent,Color.White.copy(.5f),Color.Transparent))
            onDrawBehind {
                drawRect(shine)
                drawLine(streak,Offset(0f,1.dp.toPx()),Offset(size.width*.72f,1.dp.toPx()),1.dp.toPx())
            }
        }.border(1.dp,rim,CircleShape).padding(6.dp)) {
        val compact=short || maxWidth/5 < (61f*scale).dp
        val cell=maxWidth/tabs.size
        val height=if(compact)50.dp else 62.dp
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
                    Icon(item.icon,if(compact)item.title else null,Modifier.size(24.dp)
                        .graphicsLayer {scaleX=zoom;scaleY=zoom},tint=ink)
                    if(!compact) Text(item.title,style=fonts.labelSmall,color=ink,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}
