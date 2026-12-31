package com.proboo.app.ui

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterOutline as FilledTonalButton
import com.proboo.app.ui.WaterDialog as AlertDialog
import com.proboo.app.ui.GlassClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.data.ToneSettings
import com.proboo.app.tasks.*
import java.time.*
import java.time.format.DateTimeFormatter

/** A quick alarm is an ordinary, editable task so it shares dismissal, history and boot recovery. */
@Composable fun QuickAlarm(vm: MainModel, close:()->Unit, permissions:()->Unit) {
    val context=LocalContext.current
    val access by vm.access.collectAsStateWithLifecycle()
    val initial=remember {LocalTime.now().plusMinutes(15)}
    var minute by rememberSaveable {mutableIntStateOf(initial.hour*60+initial.minute)}
    var title by rememberSaveable {mutableStateOf("")}
    var saving by remember {mutableStateOf(false)}
    val now by vm.limits.clock.collectAsStateWithLifecycle(ZonedDateTime.now())
    val time=now.toLocalDate().atTime(minute/60,minute%60).atZone(now.zone)
    val next=if(time>now)time else time.plusDays(1)
    val allowed=access.alarms && access.alerts
    var clockOpen by rememberSaveable { mutableStateOf(false) }
    if(clockOpen) GlassClock(minute,{clockOpen=false}) { minute=it; clockOpen=false }
    AlertDialog(onDismissRequest={if(!saving)close()},title={Text("Quick alarm")},
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Hint("Next occurrence  ·  ${next.format(DateTimeFormatter.ofPattern("EEE, d MMM"))}")
                FilledTonalButton({
                    clockOpen=true
                },Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text(ToneSettings.time(context,minute),style=fonts.headlineSmall) }
                GlassField(title,{title=it.take(80)},Modifier.fillMaxWidth(),label={ Text("Label (optional)") },singleLine=true)
                Hint("Sound  ·  ${ToneSettings.title(context)}")
                Hint("A notification appears five minutes before. The alarm rings at the selected time. Edit or cancel it in Tasks.")
                if(!allowed) Text("Allow notifications and exact alarms to set a ringing alarm.",color=colors.error)
            }
        },confirmButton={
            Button({
                if(!allowed) {close();permissions()}
                else {
                    saving=true
                    vm.runAction {
                        try {
                            val at=next.toInstant().toEpochMilli()
                            require(at>System.currentTimeMillis())
                            val task=TaskOccurrenceEntity(title=title.trim().ifBlank {"Alarm"},start=at,due=at)
                            val saved=vm.tasks.save(Plan(task,alarm=AlarmEntity(0,at),reminder=ReminderEntity(0,at)))
                            close()
                            vm.message.value=saved.alarm?.problem ?: saved.reminder?.problem ?: "Alarm saved in Tasks"
                        } finally {saving=false}
                    }
                }
            },enabled=!saving) {Text(if(allowed)"Set alarm" else "Review access")}
        },dismissButton={TextButton(close,enabled=!saving) {Text("Cancel")}})
}
