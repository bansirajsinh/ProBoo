package com.proboo.app.limits

import android.content.Context
import androidx.core.content.edit

/** One banner per visit and allowance state. Pause and resume events alone do
 * not prove that the user left the app. Keep only the current visit in memory. */
internal class VisitBanners {
    private var last: Pair<AppLimit, BannerKind>? = null
    private var awaySince: Long? = null

    fun foreground(pkg: String?, tick: Long) {
        val owner = last?.first?.pkg ?: return
        when {
            pkg == null || pkg == "android" || pkg.endsWith(".systemui") ||
                pkg.contains("permissioncontroller") || pkg.contains("packageinstaller") -> return
            pkg != owner -> if (awaySince == null) awaySince = tick
            else -> {
                // Some OEMs briefly report a launcher or media helper during an
                // activity swap. Use the event timestamp, not the queue latency.
                if (awaySince?.let { tick - it > 750L } == true) last = null
                awaySince = null
            }
        }
    }

    fun first(rule: AppLimit, kind: BannerKind): Boolean {
        val next = rule to kind
        if (last == next) return false
        last = next
        awaySince = null
        return true
    }

    fun end() {
        last = null
        awaySince = null
    }
}

/** The interval can still refresh the shade while the warning takes the banner. */
internal fun progressBanner(intervalDue: Boolean, warningDue: Boolean): ProgressBanner = when {
    warningDue -> ProgressBanner.WARNING
    intervalDue -> ProgressBanner.INTERVAL
    else -> ProgressBanner.NONE
}
internal enum class ProgressBanner { NONE, INTERVAL, WARNING }

internal enum class BannerKind { FREE, TIMED, REWARD, NUDGE }

internal enum class AlertOption(val key: String, val label: String, val detail: String) {
    OPEN("open", "App openings", "Show available time or a nudge when you enter an app."),
    FREE("free", "Free hours", "Show the end time once when a free visit starts."),
    INTERVAL("interval", "Timed intervals", "Show progress when an opening finishes and the next one begins."),
    WARNING("warning", "Time warning", "Use each app’s warning time before its final limit.");

    private fun prefs(c: Context) = c.getSharedPreferences("app_limit_alerts", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean(key, true)
    fun save(c: Context, value: Boolean) = prefs(c).edit { putBoolean(key, value) }
}
