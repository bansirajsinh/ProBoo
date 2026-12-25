package com.proboo.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val disclosure = "ProBoo receives app package names and window change times through Android Accessibility. It uses them to time visits, pause selected-app focus, show limit alerts and return Home when your own rules apply. It stores sessions and blocked attempts on this phone. It never reads messages, typed text, screen content or screenshots. Nothing is sent to anyone. You can turn it off in Accessibility settings at any time."

@Composable
private fun PermissionRow(icon:ImageVector,title:String,why:String,on:Boolean,request:()->Unit) {
    Panel {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Symbol(icon)
            Column(Modifier.weight(1f)) {
                Heading(title)
                Text(if(on)"Active" else "Inactive",style=fonts.labelMedium,
                    color=if(on) colors.primary else colors.onSurfaceVariant)
            }
        }
        Hint(why)
        OutlinedButton(request,Modifier.heightIn(min=48.dp)) { Text(if(on) "Manage access" else "Set up") }
    }
}

@Composable
fun PermissionCentre(vm:MainModel,active:Boolean) {
    val context=LocalContext.current
    val a by vm.access.collectAsStateWithLifecycle()
    var consent by rememberSaveable { mutableStateOf(false) }
    val uri=Uri.parse("package:${context.packageName}")
    val info=Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,uri)
    val notifications=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.refresh()
        if(!granted) vm.message.value="Notifications are off. You can enable them in App info."
    }
    fun launch(vararg intents:Intent) {
        for(i in intents.toList()+info+Intent(Settings.ACTION_SETTINGS)) {
            if(runCatching { context.startActivity(i) }.isSuccess) return
        }
        vm.message.value="Open Android Settings and find ProBoo under Apps."
    }
    LazyColumn(contentPadding=gutter,verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Hint("Choose only the features you want. You can change any access later in Android Settings.") }
        item { PermissionRow(Icons.Rounded.QueryStats,"Usage access",
            "Select ProBoo and allow usage access to see foreground time and openings. Without it, screen-time reports cannot update.",a.usage) {
            launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,uri),Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } }
        item { PermissionRow(Icons.Rounded.LockClock,"App limits",
            "Enable ProBoo app limits under Accessibility. Without a connected service, blocking and selected-app focus are inactive.",active) { consent=true } }
        item { PermissionRow(Icons.Rounded.NotificationsNone,"Notifications",
            "Allow task reminders, alarm controls and focus alerts. Check individual channels if alerts are silent.",a.alerts) {
            if(Build.VERSION.SDK_INT>=33 && !a.alerts) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))
        } }
        item { PermissionRow(Icons.Rounded.Alarm,"Alarms & reminders",
            "Allow precise ringing times and focus alerts. Reminders may be delayed without exact scheduling.",a.alarms) {
            if(Build.VERSION.SDK_INT>=31) launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,uri))
            else launch(info)
        } }
        item { PermissionRow(Icons.Rounded.Fullscreen,"Full-screen alarms",
            "Let an incoming task alarm open over the lock screen when Android permits. Otherwise use its notification.",a.full) {
            if(Build.VERSION.SDK_INT>=34) launch(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,uri))
            else launch(info)
        } }
        item { Panel {
            Heading("If a setting is unavailable")
            Hint("Android may restrict sideloaded apps. Review the app source and follow Android’s security guidance. If access stays restricted, leave it off. Tasks still work.")
            Hint("Boot recovery, vibration and foreground audio during a ringing alarm use manifest permissions. Android manages them automatically. No general overlay access is needed.")
            TextButton({launch(info)}) { Text("Open app info") }
        } }
    }
    if(consent) AlertDialog(onDismissRequest={consent=false},title={Text("Allow package monitoring?")},
        text={Text(disclosure,Modifier.verticalScroll(rememberScrollState()))},dismissButton={TextButton({consent=false}){Text("Cancel")}},
        confirmButton={Button({consent=false; launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}){
            Text(if(active)"Review settings" else "I agree, open settings")
        }})
}

@Composable fun Privacy(vm:MainModel) {
    var removing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(gutter),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Panel {
            Heading("On this device")
            Hint("ProBoo has no account, advertising, internet permission or analytics service. It stores your profile, tasks, alarm choices, focus objectives and outcomes, habits and wallet in private app storage.")
            Heading("App activity")
            Hint(disclosure)
            Hint("With Usage access, ProBoo imports recent Android activity times. It lists launchable apps for classification. Only an explicit CSV export writes usage data to a location you select. Other apps or a cloud provider may then be able to read that file.")
            Heading("Retention")
            Hint("History is retained until cleared. Notifications may show task titles. You can hide these in Android settings. Clearing storage removes ProBoo’s data and schedules. Android’s own usage history and exports are separate.")
        }
        OutlinedButton({removing=true},Modifier.fillMaxWidth().heightIn(min=52.dp)) {
            Text("Delete all ProBoo data",color=colors.error)
        }
    }
    if(removing) AlertDialog(onDismissRequest={removing=false},title={Text("Erase everything?")},
        text={Text("This permanently removes tasks, habits, app limits, alarms, history, rewards and preferences. ProBoo will close.")},
        confirmButton={TextButton({removing=false; vm.erase()}) { Text("Delete permanently",color=colors.error) }},
        dismissButton={TextButton({removing=false}){Text("Cancel")}})
}
