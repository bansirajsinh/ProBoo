package com.proboo.app.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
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
            SnackbarHost(feedback, Modifier.align(Alignment.BottomCenter))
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
        if (screen != route) nav.navigate(screen) {
            if (tabs.any { it.id == screen }) {
                popUpTo("home") { saveState=true }
                restoreState=true
            }
            launchSingleTop=true
        }
    }
    LaunchedEffect(destination) {
        if (destination in tabs.map { it.id } + listOf("wallet","habits","calendar","access")) open(destination!!)
        consumed()
    }
    val large = LocalDensity.current.fontScale > 1.24f
    if(alarm) QuickAlarm(vm,{alarm=false}) {open("access")}
    Scaffold(
        modifier=Modifier.aurora().imePadding(),
        containerColor=androidx.compose.ui.graphics.Color.Transparent,
        contentColor=colors.onBackground,
        snackbarHost={ SnackbarHost(feedback) },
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
                        "access" -> "Permission centre"
                        else -> tab?.title.orEmpty()
                    },style=fonts.headlineMedium)
                }
                if(tab!=null) {
                    if(route=="home") IconButton(onClick={open("calendar")}) { Icon(Icons.Rounded.CalendarMonth,"Daily planner") }
                    IconButton(onClick={alarm=true}) { Icon(Icons.Rounded.Alarm,"Quick alarm") }
                    IconButton(onClick={open("settings")}) { Icon(Icons.Rounded.Settings,"Settings") }
                    if(!large && (route!="home" || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=390))
                    Box(Modifier.size(48.dp).clickable { open("profile") }
                        .semantics { contentDescription="Profile" }, contentAlignment=Alignment.Center) {
                        Box(Modifier.size(38.dp).background(colors.primaryContainer,CircleShape),
                            contentAlignment=Alignment.Center) {
                            Text(profile.name.firstOrNull()?.uppercase() ?: "P",color=colors.onPrimaryContainer,style=fonts.titleMedium)
                        }
                    }
                }
            }
        },
        bottomBar={
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Signature(Modifier.fillMaxWidth().padding(vertical=3.dp))
            if (tab!=null) BoxWithConstraints {
                val compact=large || maxWidth < 370.dp
                NavigationBar(modifier=Modifier.padding(horizontal=8.dp,vertical=4.dp).glass(),
                    windowInsets=WindowInsets(0,0,0,0),containerColor=androidx.compose.ui.graphics.Color.Transparent,
                    contentColor=colors.onSurface) {
                    tabs.forEach { b ->
                        val selected=b==tab
                        NavigationBarItem(selected,{open(b.id)},icon={ Icon(b.icon,if(compact) b.title else null) },
                            label=if(compact) null else {{ Text(b.title,style=fonts.labelSmall,maxLines=1) }})
                    }
                }
            }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),contentAlignment=Alignment.TopCenter) {
            NavHost(nav,"home",Modifier.widthIn(max=760.dp).fillMaxSize(),
                enterTransition={fadeIn(tween(180))+slideInHorizontally(tween(200)) { it/18 }},
                exitTransition={fadeOut(tween(150))}) {
                composable("home") { Home(vm,profile,active,open) }
                composable("limits") { LimitsScreen(vm.limits,active) {open("access")} }
                composable("tasks") { TasksScreen(vm.tasks,add,{add=false},{id,title ->
                    taskId=id; taskTitle=title; open("focus")
                }) { open("access") } }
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
                composable("calendar") { Planner(vm,open) }
                composable("profile") {
                    androidx.compose.foundation.lazy.LazyColumn(contentPadding=gutter) {
                        item { ProfileEditor(profile,vm) }
                        item { TextButton({open("settings")}) { Text("Settings and goals") } }
                    }
                }
            }
        }
    }
}
