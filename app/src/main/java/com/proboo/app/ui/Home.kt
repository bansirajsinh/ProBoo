package com.proboo.app.ui

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.data.*
import com.proboo.app.domain.*
import com.proboo.app.tasks.Upcoming
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import kotlin.math.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Home(vm: MainModel, profile:Profile, active:Boolean, open:(String)->Unit) {
    val state by vm.facts.collectAsStateWithLifecycle()
    val facts = state ?: return Loading()
    val today by vm.today.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val balance by vm.focus.balance.collectAsStateWithLifecycle(0)
    val usage=facts.byDay[today].orEmpty()
    val total=usage.sumOf { it.ms }
    val yesterday=facts.byDay[today.minusDays(1)]?.sumOf { it.ms }
    val goal=profile.goal*60000L
    val work=remember(facts, today) {
        facts.work.sumOf { if ((it.finished ?: it.started).date() == today) it.elapsed else 0L }
    }
    val score=remember(facts, today, profile, active) { facts.scoreFor(today,profile,active) }
    val streak=remember(facts.activity, today) { streaks(facts.activity, today) }
    val due=remember(facts, today) { facts.tasks.filter {it.due.date()==today} }
    val scope=rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val tracked=access.usage && usage.isNotEmpty()
    val blocked=remember(facts, today) { facts.blocks.count { it.at.date()==today } }
    PullToRefreshBox(refreshing,onRefresh={
        refreshing=true
        scope.launch { vm.runAction { vm.history.refresh() }.join(); refreshing=false }
    }) {
        LazyColumn(Modifier.fillMaxSize(),contentPadding=gutter,verticalArrangement=sectionSpacing) {
            item("routine-library") {
                Row(Modifier.fillMaxWidth().glass()
                    .clickable(role = Role.Button) { open("library") }
                    .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).background(colors.secondary.copy(alpha = .14f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.AutoStories, null, tint = colors.secondary)
                    }
                    Column(Modifier.weight(1f)) {
                        Heading("Routine library")
                        Text("Browse ideas for habits and tasks", style = fonts.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = colors.primary)
                }
            }
            item("time") { Panel {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Heading("Screen time")
                    Spacer(Modifier.weight(1f))
                    val accent = if (tracked && total > goal) colors.error else colors.primary
                    Text(if(tracked)"${(100.0*total/goal.coerceAtLeast(1L)).roundToInt()}% of goal" else "Today",
                        modifier = Modifier.background(accent.copy(alpha = .12f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        style=fonts.labelMedium,color=accent)
                }
                val fraction by animateFloatAsState(if(tracked) (total.toFloat()/goal.coerceAtLeast(1L)).coerceAtMost(1f) else 0f,tween(300))
                val seconds by animateIntAsState((total/1000).toInt(),tween(300))
                Dial(listOf(fraction to if(total<=goal)colors.primary else colors.error),
                    Modifier.align(Alignment.CenterHorizontally).widthIn(max=210.dp).fillMaxWidth().padding(8.dp)) {
                    Column(Modifier.fillMaxWidth(.78f),horizontalAlignment=Alignment.CenterHorizontally) {
                        Text(if(tracked) duration(seconds*1000L) else "—",
                            style=if(LocalDensity.current.fontScale<=1.15f)fonts.displaySmall else fonts.titleLarge,
                            textAlign=TextAlign.Center)
                        Hint("of ${duration(goal)}")
                    }
                }
                if(tracked) {
                    Text(if(total<=goal)"${duration(goal-total)} left today" else "${duration(total-goal)} over goal",
                        style=fonts.titleMedium,modifier=Modifier.align(Alignment.CenterHorizontally))
                    Hint(if(yesterday!=null) "${duration(abs(total-yesterday))} ${if(total>yesterday)"more" else "less"} than yesterday’s total"
                        else "Yesterday’s history is unavailable",Modifier.align(Alignment.CenterHorizontally))
                } else if(!access.usage) {
                    Button({open("access")},Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("Connect screen time") }
                } else Hint("No usage intervals reported yet. Pull down to refresh.")
            } }
            item("actions") {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Button({open("focus")},Modifier.weight(1f).heightIn(min=52.dp),contentPadding=PaddingValues(8.dp)) {
                        Icon(Icons.Rounded.PlayArrow,null); Text("Start focus")
                    }
                    OutlinedButton({open("add")},Modifier.weight(1f).heightIn(min=52.dp),contentPadding=PaddingValues(8.dp)) {
                        Icon(Icons.Rounded.Add,null); Text("Add task")
                    }
                }
            }
            if(!active) item("service") {
                Row(Modifier.fillMaxWidth().glass()
                    .clickable { open("access") }.padding(14.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Symbol(Icons.Rounded.Shield)
                    Column(Modifier.weight(1f)) {
                        Text(com.proboo.app.limits.rememberLimitAccess(active).title,style=fonts.titleSmall)
                        Hint("Set up app limits")
                    }
                    Icon(Icons.Rounded.ChevronRight,null)
                }
            }
            item("habit") { Panel { HabitHome(vm,open) } }
            item("quote") { MotivationHome(vm) }
            item("quick") {
                Panel {
                    Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        QuickStat(Icons.Rounded.CenterFocusStrong,"Focus",duration(work),Modifier.weight(1f)) {open("focus")}
                        QuickStat(Icons.Rounded.TaskAlt,"Tasks done","${due.count { it.completed!=null }}/${due.size}",Modifier.weight(1f)) {open("tasks")}
                    }
                    HorizontalDivider()
                    Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        QuickStat(Icons.Rounded.Block,"Blocked","$blocked",Modifier.weight(1f)) {open("limits")}
                        QuickStat(Icons.Rounded.CardGiftcard,"Rewards","${balance}m",Modifier.weight(1f)) {open("wallet")}
                    }
                    Hint("${due.count {it.completed==null}} pending today  ·  ${usage.sumOf { it.opens }} recorded openings")
                }
            }
            item("next") { Panel { Upcoming(vm.tasks) {open("tasks")} } }
            item("apps") { Panel {
                Heading("Most used")
                Ranking(vm,usage.take(3),facts.category)
                val productive=usage.filter { facts.category[it.pkg]=="Productive" }.sumOf { it.ms }
                val distract=usage.filter { facts.category[it.pkg]=="Distracting" }.sumOf { it.ms }
                if(usage.isNotEmpty()) Hint("${duration(productive)} productive  ·  ${duration(distract)} distracting")
                TextButton({open("limits")}) {Text("Set app limits")}
            } }
            item("week") { Panel {
                Heading("Last seven days")
                val days=(6 downTo 0).map { today.minusDays(it.toLong()) }
                Chart(days.map { it.format(DateTimeFormatter.ofPattern("EEE d")) },
                    days.map { d->facts.byDay[d]?.sumOf { it.ms } }, ::duration)
                TextButton({open("analytics")}) { Text("See analytics") }
            } }
            item("score") { Panel {
                Row {
                    Metric("Daily score","${score.value ?: 0} / 100",Modifier.weight(1f))
                    Metric("Current streak","${streak.first} days",Modifier.weight(1f))
                }
                if(profile.mission.isNotBlank()) Hint("Make time for ${profile.mission}")
                OutlinedButton({open("habits")}) { Text("Habits and routines") }
            } }
        }
    }
}

@Composable fun Loading() {
    Column(Modifier.padding(gutter),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        listOf(300,80,160).forEach { Spacer(Modifier.fillMaxWidth().height(it.dp)
            .background(colors.surface,RoundedCornerShape(24.dp)).semantics { contentDescription="Loading" }) }
    }
}

@Composable private fun QuickStat(icon: ImageVector,title:String,value:String,modifier:Modifier,click:()->Unit) {
    Column(modifier.clickable(onClick=click).padding(vertical=6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Icon(icon,null,Modifier.size(20.dp),tint=colors.primary)
        Metric(title,value)
    }
}

@Composable fun Ranking(vm:MainModel, rows: List<DailyUsage>, categories:Map<String,String>) {
    val apps by vm.limits.apps.collectAsStateWithLifecycle()
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val max=rows.maxOfOrNull { it.ms } ?: 1L
    if(rows.isEmpty()) Hint("Recorded app visits will appear here.")
    for(row in rows) {
        val label=apps.find {it.pkg==row.pkg}?.label ?: if(row.pkg=="com.proboo.app") "ProBoo" else row.pkg.substringAfterLast('.')
        Row(Modifier.fillMaxWidth().clickable { detail=if(detail==row.pkg)null else row.pkg }.heightIn(min=52.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            AppIcon(row.pkg,vm.limits)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text(label,Modifier.weight(1f),style=fonts.titleSmall)
                    Text(duration(row.ms),style=fonts.labelLarge)
                }
                LinearProgressIndicator(progress={row.ms.toFloat()/max},modifier=Modifier.fillMaxWidth(),
                    trackColor=colors.surfaceVariant,drawStopIndicator={})
                AnimatedVisibility(detail==row.pkg) {
                    Hint("${categories[row.pkg] ?: "Neutral"}  ·  ${row.opens} openings  ·  longest ${duration(row.longest)}\n${row.pkg}")
                }
            }
        }
    }
}
