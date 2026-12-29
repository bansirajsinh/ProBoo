package com.proboo.app.limits

import android.content.ComponentName
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The system switch and a live connection are different, especially after an update. */
internal enum class LimitAccess(val title: String, val guide: String) {
    READY("Connected", "Use Test alert, then open an app with a saved rule."),
    DISABLED("Accessibility is off", "Open Accessibility → Downloaded apps or Installed services → ProBoo app limits. Turn on Use ProBoo app limits. The shortcut alone won’t start monitoring."),
    DISCONNECTED("Monitoring paused", "Accessibility is switched on, but Android has disconnected ProBoo. Limits resume when Android reconnects the service."),
    MISSING("Service unavailable", "Check Accessibility in the same user profile as ProBoo. If Android has restricted this install, review App info and the setup guide."),
    UNKNOWN("Check Accessibility", "Android did not report the switch. Open Accessibility and check Use ProBoo app limits.")
}

internal fun hasXiaomiControls() = listOf(Build.MANUFACTURER, Build.BRAND).any {
    it.lowercase(java.util.Locale.ROOT) in setOf("xiaomi", "poco", "redmi")
}

internal fun openAutostart(context: Context) {
    runCatching {
        context.startActivity(Intent("miui.intent.action.OP_AUTO_START").setPackage("com.miui.securitycenter"))
    }.onFailure {
        android.widget.Toast.makeText(context,
            "Look in Settings → Apps → Permissions → Background autostart.", android.widget.Toast.LENGTH_LONG).show()
    }
}

// Show only this process's latest exit, without storing system logs or inferring
// the cause of a disconnection from a kill that happened before a later update.
internal suspend fun recentLimitExit(context: Context): String? = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < 30) return@withContext null
    val latest = runCatching {
        context.getSystemService(ActivityManager::class.java)
            ?.getHistoricalProcessExitReasons(context.packageName, 0, 1)?.firstOrNull()
    }.getOrNull() ?: return@withContext null
    if (latest.processName != context.packageName ||
        System.currentTimeMillis() - latest.timestamp !in 0L..86_400_000L) return@withContext null
    val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(latest.timestamp))
    when (latest.reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Android stopped ProBoo at $time to free memory."
        ApplicationExitInfo.REASON_OTHER -> "Android stopped ProBoo at $time. Review background restrictions."
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE ->
            "ProBoo closed unexpectedly at $time."
        else -> null
    }
}

internal fun limitAccess(connected: Boolean, enabled: Boolean?, installed: Boolean?) = when {
    connected -> LimitAccess.READY
    enabled == true -> LimitAccess.DISCONNECTED
    installed == false -> LimitAccess.MISSING
    enabled == false -> LimitAccess.DISABLED
    else -> LimitAccess.UNKNOWN
}

@Composable
internal fun rememberLimitAccess(connected: Boolean): LimitAccess {
    val context = LocalContext.current
    var state by remember { mutableStateOf(LimitAccess.UNKNOWN) }
    LifecycleResumeEffect(connected) {
        val component = ComponentName(context, LimitService::class.java)
        val manager = context.getSystemService(AccessibilityManager::class.java)
        fun refresh() {
            val installed = runCatching {
                manager.installedAccessibilityServiceList.any {
                    it.resolveInfo.serviceInfo.let { s -> s.name == component.className && s.packageName == component.packageName }
                }
            }.getOrNull()
            val enabled = serviceEnabled(context)
            state = limitAccess(connected, enabled, installed)
        }
        refresh()
        val listener = AccessibilityManager.AccessibilityStateChangeListener { refresh() }
        manager.addAccessibilityStateChangeListener(listener)
        onPauseOrDispose { manager.removeAccessibilityStateChangeListener(listener) }
    }
    return if (connected) LimitAccess.READY else state
}
