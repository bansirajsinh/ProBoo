package com.proboo.app.ui

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterText as TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.BuildConfig
import com.proboo.app.R
import com.proboo.app.focus.RewardSettings
import com.proboo.app.limits.LimitsScreen
import com.proboo.app.tasks.TasksScreen

@Composable
private fun Goals(p: Profile, label:String, commit:(Profile)->Unit) {
    var name by rememberSaveable(p.name) { mutableStateOf(p.name) }
    var screen by rememberSaveable { mutableStateOf(p.goal.toString()) }
    var focus by rememberSaveable { mutableStateOf(p.focus.toString()) }
    val s=screen.toIntOrNull() ?: 0
    val f=focus.toIntOrNull() ?: 0
    Panel {
        Heading("Make it personal")
        GlassField(name,{name=it.take(20)},Modifier.fillMaxWidth(),singleLine=true,label={Text("First name")})
        GlassField(screen,{screen=it.filter(Char::isDigit).take(4)},Modifier.fillMaxWidth(),singleLine=true,
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),label={Text("Daily screen minutes")})
        GlassField(focus,{focus=it.filter(Char::isDigit).take(4)},Modifier.fillMaxWidth(),singleLine=true,
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),label={Text("Daily focus minutes")})
        val valid=s in 1..1440 && f in 1..1440
        Hint(if(valid) "Aim for ${duration(f*60000L)} of focus and keep screen time within ${duration(s*60000L)}."
            else "Choose between 1 and 1,440 minutes for each goal.")
        Button({commit(p.copy(name=name,goal=s,focus=f))}, Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=valid) { Text(label) }
    }
}

@Composable fun Welcome(vm: MainModel, p:Profile, active:Boolean) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val titles=listOf("Welcome to ProBoo","Set your goals","What pulls you away?","Where do you work?",
        "Set app limits","Choose your access","Plan your rewards","Your first task","Ready for today")
    BackHandler(step>0) { step-- }
    Column(Modifier.fillMaxSize().aurora().padding(vertical=8.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max=680.dp).fillMaxWidth().weight(1f)) {
            Row(Modifier.fillMaxWidth().padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("PROBOO    ${step+1} / 9",color=colors.primary,style=fonts.labelLarge,modifier=Modifier.weight(1f))
                if(step<8) TextButton({vm.save(p.copy(ready=true))}) { Text("Skip setup") }
            }
            LinearProgressIndicator(progress={(step+1)/9f},modifier=Modifier.fillMaxWidth().padding(horizontal=20.dp))
            if(step !in listOf(0,8)) Text(titles[step],Modifier.padding(horizontal=20.dp,vertical=12.dp),
                style=fonts.headlineSmall,color=colors.onBackground)
            Crossfade(step,Modifier.weight(1f),animationSpec=tween(180)) { index ->
                CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
                    when(index) {
                        0,8 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
                            verticalArrangement=Arrangement.spacedBy(18.dp,Alignment.CenterVertically)) {
                            Box(Modifier.size(88.dp).background(Brush.linearGradient(listOf(
                                Color(0xFF343480), Color(0xFF101D45), Color(0xFF030E22))), MaterialTheme.shapes.large)
                                .border(1.dp, Color(0x508CDFFF), MaterialTheme.shapes.large),
                                contentAlignment = Alignment.Center) {
                                Image(painterResource(R.drawable.mark), "ProBoo", Modifier.fillMaxSize().scale(1.44f))
                            }
                            Heading(titles[index])
                            Text(if(index==0)"Own your time.\nDesign your day." else "One thing\nat a time.",style=fonts.displayMedium)
                            Hint(if(index==0)"Set boundaries for distracting apps, turn focused work into extra minutes and keep your tasks together. Everything stays on this phone."
                                else "Adjust goals and permissions from Settings at any time. Start with one task or a short focus session.")
                            Signature()
                        }
                        1 -> Column(Modifier.verticalScroll(rememberScrollState()).padding(gutter)) {
                            Goals(p,"Save and continue") { vm.save(it); step=2 }
                        }
                        2,3 -> ChooseApps(vm,if(index==2)"Distracting" else "Productive")
                        4 -> {
                            val focusing by vm.focus.blocking.collectAsStateWithLifecycle(false)
                            LimitsScreen(vm.limits, active, focusing) { step=5 }
                        }
                        5 -> PermissionCentre(vm,active)
                        6 -> Column(Modifier.verticalScroll(rememberScrollState()).padding(gutter)) {
                            Panel {
                                Heading("Earn an intentional break")
                                Hint("Choose a productive app in Focus. Only time in that app counts toward its target. Confirm what you finished to earn minutes, then spend them on eligible locked apps.")
                                RewardSettings(vm.focus)
                            }
                        }
                        7 -> TasksScreen(vm.tasks,false,{}, {_,_ -> vm.save(p.copy(ready=true)) },{step=5})
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically) {
                if(step>0) TextButton({step--}) {Text("Back")}
                Spacer(Modifier.weight(1f))
                if(step!=1) Button({if(step==8) vm.save(p.copy(ready=true)) else step++},
                    Modifier.heightIn(min=52.dp)) { Text(when(step){0->"Get started";8->"Go to Home";else->"Continue"}) }
            }
        }
    }
}

@Composable private fun ChooseApps(vm: MainModel,category:String) {
    val apps by vm.limits.apps.collectAsStateWithLifecycle()
    val rules by vm.limits.rules.collectAsStateWithLifecycle(emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    LazyColumn(contentPadding=gutter,verticalArrangement=sectionSpacing) {
        item {
            Hint("Mark apps as $category. Distractions get a short reminder when Accessibility is active. To block an app, enable Apply limits and save the rule.")
            GlassField(query, {query=it}, search = true, modifier = Modifier.fillMaxWidth(),label={Text("Find an app")},singleLine=true)
        }
        items(apps.filter { it.label.contains(query,true) },key={it.pkg}) {app->
            val rule=rules.find { it.pkg==app.pkg }
            val checked=rule?.category==category
            val toggle={ vm.runAction { vm.limits.categorize(app.pkg,if(checked)"Neutral" else category) }; Unit }
            Row(Modifier.fillMaxWidth().clickable(onClick=toggle).padding(vertical=4.dp),
                horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) {
                AppIcon(app.pkg,vm.limits)
                Text(app.label,Modifier.weight(1f))
                Checkbox(checked,{toggle()})
            }
        }
    }
}

@Composable fun SettingsPanel(vm: MainModel,p:Profile,open:(String)->Unit) {
    LazyColumn(contentPadding=gutter,verticalArrangement=sectionSpacing) {
        item("limit-help") { LimitHelp() }
        item { Panel {
            listOf(Triple(Icons.Rounded.AdminPanelSettings,"Permission centre","access"),
                Triple(Icons.Rounded.PersonOutline,"Edit profile","profile"),
                Triple(Icons.Rounded.FormatQuote,"Reading library","readings"),
                Triple(Icons.Rounded.Widgets,"Home screen widgets","widgets"),
                Triple(Icons.Rounded.CalendarMonth,"Daily planner","calendar"),
                Triple(Icons.Rounded.Spa,"Habits and routines","habits"),
                Triple(Icons.Rounded.PrivacyTip,"Privacy and data","privacy")).forEach { (icon,label,id) ->
                Row(Modifier.fillMaxWidth().clickable {open(id)}.heightIn(min=52.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Symbol(icon)
                    Text(label,Modifier.weight(1f),style=fonts.titleSmall)
                    Icon(Icons.Rounded.ChevronRight,null)
                }
            }
            RewardSettings(vm.focus)
        } }
        item("motivation") { Panel { MotivationSettings(vm) {open("access")} } }
        item { SoundSettings(vm) }
        item { Goals(p,"Save goals") { vm.save(it,"Goals updated") } }
        item { Hint("ProBoo  /  ${BuildConfig.VERSION_NAME}     ·     Own your time. Design your day.") }
    }
}
