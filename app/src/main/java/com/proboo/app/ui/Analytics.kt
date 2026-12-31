package com.proboo.app.ui

import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterChip as FilterChip
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.domain.*
import com.proboo.app.data.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.*

@Composable fun Analytics(vm:MainModel,profile:Profile,active:Boolean,open:(String)->Unit) {
    val state by vm.facts.collectAsStateWithLifecycle()
    val facts=state ?: return Loading()
    val access by vm.access.collectAsStateWithLifecycle()
    val transactions by vm.focus.transactions.collectAsStateWithLifecycle(emptyList())
    val today by vm.today.collectAsStateWithLifecycle()
    val context=LocalContext.current
    fun hourLabel(h:Int)=ToneSettings.time(context,h*60)
    var period by rememberSaveable { mutableStateOf("7 days") }
    var a by rememberSaveable { mutableLongStateOf(today.minusDays(6).toEpochDay()) }
    var b by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val from=when(period) {
        "Today"->today
        "Yesterday"->today.minusDays(1)
        "30 days"->today.minusDays(29)
        "Month"->today.withDayOfMonth(1)
        "Year"->today.withDayOfYear(1)
        "Custom"->LocalDate.ofEpochDay(a)
        else->today.minusDays(6)
    }
    val to=when(period) { "Yesterday"->from; "Custom"->LocalDate.ofEpochDay(b); else->today }
    val span=ChronoUnit.DAYS.between(from,to)+1
    val range=from..to
    val days=remember(from,to) { List(span.toInt()) {from.plusDays(it.toLong())} }
    val rows=remember(facts,from,to) {days.flatMap {facts.byDay[it].orEmpty()}}
    val ranked=remember(rows) { rows.groupBy {it.pkg}.map { (_,r)->
        r.first().copy(ms=r.sumOf {it.ms}, opens=r.sumOf {it.opens}, longest=r.maxOf {it.longest})
    }.sortedByDescending {it.ms} }
    val total=rows.sumOf {it.ms}
    val count=rows.sumOf {it.opens}
    val internal=vm.history
    val hours by produceState<List<Long>>(emptyList(),from,to,rows) {
        value=emptyList()
        runCatching {internal.hours(from,to)}.onSuccess {value=it}
    }
    val groups=remember(from,to) { days.chunked(ceil(days.size/31.0).toInt()) }
    val labels=groups.map { it.first().format(DateTimeFormatter.ofPattern("d MMM")) }
    val usage=groups.map { group-> group.flatMap {facts.byDay[it].orEmpty()}.takeIf {it.isNotEmpty()}?.sumOf {it.ms} }
    val taskDays=facts.tasks.mapNotNull {it.completed?.date()}.groupingBy {it}.eachCount()
    val workDays=facts.work.groupBy {(it.finished ?: it.started).date()}
    val work=groups.map {g->g.sumOf {d->workDays[d].orEmpty().sumOf {it.elapsed}}}
    val tasks=groups.map {g->g.sumOf {d->taskDays[d]?.toLong() ?: 0L}}
    val rewards=transactions.filter {it.at.date() in range}
    val saved=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {uri->
        if(uri!=null)vm.export(uri,rows)
    }
    var all by rememberSaveable { mutableStateOf(false) }
    var line by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableIntStateOf(0) }
    var startKey by rememberSaveable { mutableLongStateOf(0L) }
    if(picking==1) GlassDatePicker(from, "Start date", facts.tasks, maximum=today, close={picking=0}) {
        startKey=it.toEpochDay(); picking=2
    }
    if(picking==2) {
        val start = LocalDate.ofEpochDay(startKey)
        val last = minOf(today, start.plusDays(365))
        GlassDatePicker(to.coerceIn(start,last), "End date", facts.tasks, start, last, {picking=0}) {
            a=startKey; b=it.toEpochDay(); period="Custom"; picking=0
        }
    }
    fun week(end:LocalDate): Long? {
        val list=(0..6).map {facts.byDay[end.minusDays(it.toLong())] ?: return null}
        return list.flatten().sumOf {it.ms}
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=gutter,verticalArrangement=sectionSpacing) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=controlSpacing) {
                listOf("Today","Yesterday","7 days","30 days","Month","Year","Custom").forEach { label->
                    FilterChip(period==label,{
                        if(label=="Custom") picking=1 else period=label
                    },{Text(label)})
                }
            }
            Hint("$from  –  $to")
        }
        item { Panel {
            Heading("How you spent your time")
            Categories(ranked.groupBy { facts.category[it.pkg] ?: "Neutral" }.mapValues {(_,list)->list.sumOf {it.ms}})
            val recorded=days.count {facts.byDay.containsKey(it)}
            Hint("$recorded of $span days with records. Android history can be partial. Reports use current categories and exclude the launcher.")
            if(!access.usage) TextButton({open("access")}) { Text("Usage access is off") }
            Row {
                Metric("Openings",count.toString(),Modifier.weight(1f))
                Metric("Average visit",if(count>0)duration(total/count) else "—",Modifier.weight(1f))
                Metric("Longest",ranked.maxOfOrNull {it.longest}?.let(::duration) ?: "—",Modifier.weight(1f))
            }
        } }
        item { MotivationReport(vm,total,days.count { facts.byDay.containsKey(it) }) }
        item { Panel {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Screen time",Modifier.weight(1f),style=fonts.titleMedium)
                TextButton({line=!line}) {Text(if(line)"Bars" else "Trend")}
            }
            if(groups.first().size>1) Hint("Totals grouped by ${groups.first().size} days from each label.")
            Chart(labels,usage,::duration,line)
            val under=days.count { (facts.byDay[it]?.sumOf {r->r.ms} ?: Long.MAX_VALUE)<=profile.goal*60000L }
            Hint("$under recorded days within your current goal")
            val w=week(to); val prev=week(to.minusDays(7))
            if(w!=null && prev!=null) Hint(if(w<prev)"Estimated time saved over the previous week · ${duration(prev-w)}"
                else "Weekly increase · ${duration(w-prev)}")
        } }
        item { Panel {
            Heading("By hour")
            if(hours.size==24 && total>0) {
                Chart((0..23).map { hourLabel(it) },hours,::duration,heat=true)
                Hint("Top row starts at midnight. Bottom row starts at noon. Peak hour starts at ${hourLabel(hours.indices.maxBy {hours[it]})}.")
            } else Hint("An hourly breakdown needs recorded usage.")
        } }
        item { Panel {
            Heading("App ranking")
            Ranking(vm,if(all)ranked else ranked.take(5),facts.category)
            if(ranked.size>5) TextButton({all=!all}) {Text(if(all)"Show fewer" else "All ${ranked.size} apps")}
            listOf("Productive","Distracting").forEach { c->
                ranked.firstOrNull {facts.category[it.pkg]==c}?.let { Hint("Top $c · ${it.pkg}") }
            }
            Hint("${facts.blocks.count {it.at.date() in range}} blocked attempts")
        } }
        item { Panel {
            Heading("Completed focus")
            Chart(labels,work,::duration,line=true)
            Hint("${duration(work.sum())} confirmed  ·  ${workDays.filterKeys {it in range}.values.sumOf {it.size}} completed sessions")
            Hint("${facts.sessions.count {it.started.date() in range && it.kind!="Break"}} work timers started")
            HorizontalDivider()
            Heading("Tasks finished")
            Chart(labels,tasks,{it.toString()})
            val overdue=facts.tasks.count {it.completed==null && it.due<System.currentTimeMillis() && it.due.date() in range}
            Hint("${tasks.sum()} completed  ·  $overdue still overdue")
            Hint("Rewards  ·  ${rewards.sumOf {maxOf(0,it.minutes)}}m earned  ·  ${-rewards.sumOf {minOf(0,it.minutes)}}m spent")
        } }
        item { Panel {
            val score=facts.scoreFor(to,profile,active)
            Heading("Daily score  ·  $to")
            Text("${score.value ?: 0} / 100",style=fonts.headlineLarge)
            score.parts.forEach { (name,part)->
                Text("$name  ·  ${(part.second*100).roundToInt()}%  ×  ${part.first}",style=fonts.bodyMedium)
                LinearProgressIndicator(progress={part.second.toFloat()},modifier=Modifier.fillMaxWidth())
            }
            val streak=streaks(facts.activity,to)
            Hint("${streak.first} days in a row  ·  best ${streak.second}")
            Hint("Finish tasks due that day, reach your focus goal and stay within your screen budget. Five blocked attempts use up the adherence points. Seven active days earn full consistency. Missing tasks, usage or active limits are omitted and the other weights rescaled. This is a personal guide, not a scientific measure.")
            TextButton({open("habits")}) {Text("View daily habits")}
        } }
        item { Achievements(vm) }
        item { OutlinedButton({saved.launch("ProBoo-$from-$to.csv")},Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=rows.isNotEmpty()) {
            Text("Export app usage as CSV")
        } }
    }
}
