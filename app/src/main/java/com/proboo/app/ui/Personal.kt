package com.proboo.app.ui

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterOutline as FilledTonalButton
import com.proboo.app.ui.WaterChip as FilterChip
import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import com.proboo.app.data.ToneSettings
import kotlinx.coroutines.*

@Composable fun SoundSettings(vm:MainModel) {
    val context=LocalContext.current
    var use24 by remember { mutableStateOf(ToneSettings.use24(context)) }
    var sound by remember { mutableStateOf(ToneSettings.title(context)) }
    val document=rememberLauncherForActivityResult(OpenDocument()) { uri->
        if(uri!=null) vm.runAction {
            val label=withContext(Dispatchers.IO) {
                val resolver=context.contentResolver
                resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
                    if(it.moveToFirst())it.getString(0) else null
                } ?: "Custom audio"
            }
            ToneSettings.save(context,uri.toString(),label)
            sound=label
        }
    }
    val picker=rememberLauncherForActivityResult(StartActivityForResult()) { result->
        if(result.resultCode==Activity.RESULT_OK) {
            result.data?.let { IntentCompat.getParcelableExtra(it,RingtoneManager.EXTRA_RINGTONE_PICKED_URI,Uri::class.java) }?.let { uri->
                vm.runAction {
                    sound=withContext(Dispatchers.IO) {
                        RingtoneManager.getRingtone(context,uri)?.getTitle(context) ?: "Selected alarm"
                    }
                    ToneSettings.save(context,uri.toString(),sound)
                }
            }
        }
    }
    Panel {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Symbol(Icons.Rounded.MusicNote)
            Column(Modifier.weight(1f)) {
                Heading("Universal alarm sound")
                Hint(sound)
            }
        }
        Hint("One sound for every ringing task and habit, including the five-minute warning. Your phone controls the volume.")
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=controlSpacing) {
            FilledTonalButton({
                val intent=Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_ALARM)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT,true)
                runCatching { picker.launch(intent) }.onFailure { vm.message.value="No sound picker. Choose an audio file instead." }
            }) {Text("Ringtone")}
            OutlinedButton({runCatching {document.launch(arrayOf("audio/*"))}.onFailure {
                vm.message.value="File picker unavailable."
            }}) {Text("Audio file")}
            TextButton({ sound="Device alarm sound";ToneSettings.save(context,"",sound) }) { Text("Reset") }
        }
        HorizontalDivider()
        Heading("Clock format")
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            FilterChip(!use24,{use24=false; ToneSettings.use24(context,false)},{Text("AM / PM")})
            FilterChip(use24,{use24=true; ToneSettings.use24(context,true)},{Text("24 hour")})
        }
    }
}
@Composable fun ProfileEditor(p:Profile,vm:MainModel) {
    var name by rememberSaveable { mutableStateOf(p.name) }
    var role by rememberSaveable { mutableStateOf(p.role) }
    var place by rememberSaveable { mutableStateOf(p.place) }
    var mission by rememberSaveable { mutableStateOf(p.mission) }
    Panel {
        Box(Modifier.size(76.dp).background(colors.primaryContainer,CircleShape).align(Alignment.CenterHorizontally),
            contentAlignment=Alignment.Center) {
            Text(name.firstOrNull()?.uppercase() ?: "P",style=fonts.headlineLarge,color=colors.onPrimaryContainer)
        }
        Heading("Your profile")
        Hint("All fields are optional and stay on this device.")
        GlassField(name,{name=it.take(20)},Modifier.fillMaxWidth(),singleLine=true,label={Text("Preferred name")})
        GlassField(role,{role=it.take(60)},Modifier.fillMaxWidth(),singleLine=true,label={Text("Role or course")})
        GlassField(place,{place=it.take(80)},Modifier.fillMaxWidth(),singleLine=true,label={Text("College or workplace")})
        GlassField(mission,{mission=it.take(160)},Modifier.fillMaxWidth(),maxLines=4,label={Text("What I want more time for")})
        Button({vm.save(p.copy(name=name,role=role.trim(),place=place.trim(),mission=mission.trim()),"Profile saved")},
            Modifier.fillMaxWidth().heightIn(min=52.dp)) {Text("Save profile")}
    }
}
