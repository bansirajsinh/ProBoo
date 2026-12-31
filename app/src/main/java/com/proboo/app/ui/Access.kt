package com.proboo.app.ui

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterDialog as AlertDialog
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
import com.proboo.app.limits.rememberLimitAccess
import com.proboo.app.limits.hasXiaomiControls
import com.proboo.app.limits.openAutostart

private const val disclosure = "ProBoo uses Android Accessibility to receive app package names and window change times. It times visits, pauses selected-app focus, shows reminders over apps you mark as distracting and returns Home when your limits apply. Optional Usage access helps verify missed switches. Sessions and blocked attempts stay on this phone. ProBoo never reads messages, typed text, screen content or screenshots. Nothing is shared. Turn it off at any time in Accessibility settings."

@Composable
private fun PermissionRow(icon:ImageVector,title:String,why:String,on:Boolean,request:()->Unit) {
    val context=LocalContext.current
    var details by rememberSaveable(title) { mutableStateOf(title=="App limits" && !on) }
    val steps=when(title) {
        "App limits" -> listOf(
            "Tap Set up, read the separate disclosure and agree only if you want package monitoring.",
            "In Android Settings, open Accessibility. Look under Downloaded apps, Installed apps or Installed services. On some phones it is under Additional settings → Accessibility.",
            "Choose ProBoo app limits, enable Use ProBoo app limits and review Android’s confirmation. A shortcut alone does not turn on the service.",
            "Return here and look for Active. In App limits, select a nonessential app, enable Apply limits, then save. Test a short rule and leave the app before trying again."
        )
        "Usage access" -> listOf("Open Special app access → Usage access.", "Choose ProBoo and switch on Permit usage access.", "Return to Home and pull down to update. This allows reports. Blocking is separate.")
        "Notifications" -> listOf("Choose Allow in the notification prompt. If no prompt appears, open App info → Notifications.", "Enable notifications and the individual channels for reminders, ringing alarms, focus and motivation as needed.", "Check Do Not Disturb if alerts are quiet.")
        "Alarms & reminders" -> listOf("Open Special app access → Alarms & reminders.", "Select ProBoo and enable Allow setting alarms. Android 10 and 11 manage this automatically.", "Return here, allow notifications and choose a ringing alarm on a task or habit.")
        else -> listOf("Open Special app access → Full-screen notifications or Full-screen alerts.", "Select ProBoo and enable full-screen intents if available. On Android 13 or earlier, Android controls this automatically.", "When unlocked, a heads-up notification can appear instead. Check alarm notifications and lock-screen visibility.")
    }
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
        Row(verticalAlignment=Alignment.CenterVertically) {
            Button(request,Modifier.heightIn(min=48.dp)) { Text(if(on) "Manage access" else "Set up") }
            TextButton({details=!details}) { Text(if(details)"Hide guide" else "Step-by-step guide") }
        }
        if(details) {
            steps.forEachIndexed { i,step ->
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text((i+1).toString(),style=fonts.titleSmall,color=colors.primary)
                    Hint(step)
                }
            }
            if(title=="App limits") {
                Heading("Missing or greyed out?")
                Hint("Search Android Settings for Accessibility, not App limits. If Android restricts a sideloaded app, verify its source first. App info → ⋮ may offer Allow restricted settings. Read Android’s warning and decide whether you trust this build. If the control is unavailable, keep it off. No permission is granted automatically.")
                TextButton({
                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
                }) {Text("Open ProBoo app info")}
                Hint("If the switch is on but monitoring is paused, check App limits → Connection & battery help. On POCO, allow Background autostart for ProBoo. Unlock after restarting and wait for Connected.")
            }
        }
    }
}

@Composable
internal fun LimitHelp() {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val xiaomi = remember { hasXiaomiControls() }
    fun launch(intent: Intent, fallback: String) {
        runCatching { context.startActivity(intent) }.onFailure {
            android.widget.Toast.makeText(context, fallback, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    Panel {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Symbol(Icons.Rounded.HealthAndSafety)
            Column(Modifier.weight(1f)) {
                Heading("App limits troubleshooting")
                Hint(if (expanded) "Hide the five checks" else "Five checks if blocking stops")
            }
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
        if (expanded) {
            HorizontalDivider()
            Heading("Developer options")
            Hint("Only check these if Developer options are already on. You can skip this section if the menu is hidden.")
            Text("1. Background process limit → Standard limit")
            Text("2. Don't keep activities → Off")
            Text("3. Wait for debugger → Off")
            TextButton({
                launch(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                    "Search Android Settings for Developer options if already enabled.")
            }) { Text("Open Developer options") }
            HorizontalDivider()
            Heading("Background activity")
            Text("4. ProBoo battery saver → No restrictions")
            Hint("In ProBoo app info, open Battery or Battery saver. Some phones call this Unrestricted. It can increase battery use.")
            OutlinedButton({
                launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                    "Open Android Settings → Apps → ProBoo → Battery.")
            }, Modifier.fillMaxWidth()) { Text("Open ProBoo app info") }
            Text("5. Background autostart → On, if available")
            Hint("On POCO and Xiaomi, open Settings → Apps → Permissions → Background autostart and allow ProBoo.")
            if (xiaomi) OutlinedButton({ openAutostart(context) }, Modifier.fillMaxWidth()) {
                Text("Open Background autostart")
            }
            HorizontalDivider()
            Heading("Try a saved rule")
            Hint("Check Accessibility and Usage access. In App limits, turn on “Keep limits active”. Use “Check this rule” on an app that should be blocked now. Lock the phone, unlock it and try again. Read “Last check” for the result.")
            TextButton({ expanded = false }) { Text("Close troubleshooting") }
        }
    }
}

@Composable
fun PermissionCentre(vm:MainModel,active:Boolean) {
    val context=LocalContext.current
    val connection = rememberLimitAccess(active)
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
    LazyColumn(contentPadding=gutter,verticalArrangement=sectionSpacing) {
        item { Hint("Choose only the features you want. You can change any access later in Android Settings.") }
        item("limit-help") { LimitHelp() }
        item { PermissionRow(Icons.Rounded.LockClock,"App limits",
            if(active) "Connected. This service enforces rules and times selected-app focus."
            else "${connection.title}. ${connection.guide}",active) { consent=true } }
        item { PermissionRow(Icons.Rounded.QueryStats,"Usage access",
            "Allow usage access for screen-time reports and to help verify app switches that Android Accessibility may miss.",a.usage) {
            launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,uri),Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } }
        item { PermissionRow(Icons.Rounded.NotificationsNone,"Notifications",
            "Allow task, habit, focus and break alerts. Check each alarm channel and enable pop-up alerts if available.",a.alerts) {
            if(Build.VERSION.SDK_INT>=33 && !a.alerts) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))
        } }
        item { PermissionRow(Icons.Rounded.Alarm,"Alarms & reminders",
            "Allow precise ringing times and focus alerts. Reminders may be delayed without exact scheduling.",a.alarms) {
            if(Build.VERSION.SDK_INT>=31) launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,uri))
            else launch(info)
        } }
        item { PermissionRow(Icons.Rounded.Fullscreen,"Full-screen alarms",
            "Let ringing alarms and timer completions appear over the lock screen. While unlocked in another app, Android normally shows a banner. Review notification channels too.",a.full) {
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
