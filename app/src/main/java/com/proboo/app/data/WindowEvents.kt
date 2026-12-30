package com.proboo.app.data

import android.app.usage.UsageEvents
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.os.Build

// Keep all packages so a missed switch still protects the new foreground app.
// API 35+ can discard unrelated event types before Android copies them to us.
internal fun UsageStatsManager.windowEvents(
    from: Long, until: Long, history: Boolean, allowReturn: Boolean = false
): UsageEvents? {
    if (Build.VERSION.SDK_INT >= 35) {
        try {
            val query = UsageEventsQuery.Builder(from, until)
            if (history) {
                query.setEventTypes(Event.ACTIVITY_RESUMED, Event.ACTIVITY_PAUSED,
                    Event.SCREEN_NON_INTERACTIVE, Event.KEYGUARD_SHOWN, Event.SCREEN_INTERACTIVE,
                    Event.KEYGUARD_HIDDEN, Event.DEVICE_SHUTDOWN, Event.DEVICE_STARTUP)
            } else if (allowReturn) {
                query.setEventTypes(Event.ACTIVITY_RESUMED, Event.ACTIVITY_PAUSED,
                    Event.SCREEN_NON_INTERACTIVE, Event.KEYGUARD_SHOWN, Event.USER_INTERACTION)
            } else {
                query.setEventTypes(Event.ACTIVITY_RESUMED, Event.ACTIVITY_PAUSED,
                    Event.SCREEN_NON_INTERACTIVE, Event.KEYGUARD_SHOWN)
            }
            return queryEvents(query.build())
        } catch (_: IllegalArgumentException) {
            // Keep legacy OEM implementations working if they reject this filter.
        } catch (_: UnsupportedOperationException) {
            // Some builds expose the API without implementing filtered queries.
        }
    }
    return queryEvents(from, until)
}
