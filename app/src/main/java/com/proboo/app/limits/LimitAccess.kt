package com.proboo.app.limits

import android.content.ComponentName
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** The system switch and a live connection are different, especially after an update. */
internal enum class LimitAccess(val title: String, val guide: String) {
    READY("Connected", "Use Test alert, then open an app with a saved rule."),
    DISABLED("Accessibility is off", "Open Accessibility → Downloaded apps or Installed services → ProBoo app limits. Turn on Use ProBoo app limits. The shortcut alone won’t start monitoring."),
    DISCONNECTED("Enabled, waiting for Android", "If this persists, turn Use ProBoo app limits off and back on. After updating, unlock your phone and reopen ProBoo. Check battery restrictions if it keeps disconnecting."),
    MISSING("Service unavailable", "Check Accessibility in the same user profile as ProBoo. If Android has restricted this install, review App info and the setup guide."),
    UNKNOWN("Check Accessibility", "Android did not report the switch. Open Accessibility and check Use ProBoo app limits.")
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
            val enabled = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                    .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == component }
            }.getOrNull()
            state = limitAccess(connected, enabled, installed)
        }
        refresh()
        val listener = AccessibilityManager.AccessibilityStateChangeListener { refresh() }
        manager.addAccessibilityStateChangeListener(listener)
        onPauseOrDispose { manager.removeAccessibilityStateChangeListener(listener) }
    }
    return if (connected) LimitAccess.READY else state
}
