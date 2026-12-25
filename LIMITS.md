# Using app limits

1. In Settings review the separate accessibility disclosure. Enable ProBoo in Android Accessibility only if you want automatic blocking. Return and check that the service reports an active connection. Usage access is independent and supplies the calendar-day usage figures.
2. Open App Limits. Search by name, package or category. The filter row scrolls sideways. Sort by name, openings or screen time. Use the refresh icon after installing an app.
3. Tap an app, choose a category and turn on **Apply limits**. Save the configuration. Disabling limits keeps earlier sessions for the day. **Essential** exempts an app from every rule. **Block during focus** is an independent switch.
4. Try the combined default on a nonessential app. Each visit gets at most five minutes. Eight visits or forty total minutes exhausts the regular allowance, whichever happens first. A two-minute visit consumes an opening. The next visit is still capped at five minutes.
5. The warning defaults to 30 seconds before expiry. Return Home ends the current visit. The alert is brief and doesn't require a response. Use Focus or Progress from the alert to review your day. If Rewards appears, it opens your wallet to check availability. An offered shortcut does not guarantee a sufficient balance.

## Rule details

| Mode | Effect |
| --- | --- |
| Combined | Apply visit count, per-visit timer and daily minutes together. |
| Session | Apply visit count and per-visit timer. |
| Strict daily lock | First full timeout locks all further openings through the reset. No passes. |
| Daily time | Any number of visits up to the total daily time. |
| Schedule | Block inside the chosen interval. Equal times mean all day. |
| Focus only | Block during an active work session. |

Allowed hours on timed rules use the opposite convention to scheduled blocks. Intervals include their start and exclude their end. Weekdays refer to the current local day, so select both days for overnight ranges. The reset defines the start of the accounting day. Midnight is the default. The strict option disallows reward passes. Cooldown begins when a visit ends. Setting warning or cooldown to zero disables it.

A pass can be redeemed in the wallet only for an exhausted, eligible rule. The next qualifying opening consumes the ticket in the same Room transaction as inserting the visit. It grants one visit up to five minutes. Leaving early ends the pass. Regular counts exclude the bonus. A pass never overrides a focus or schedule block.

## Engineering notes

- **LimitRepository** lists exported launcher activities using scoped package visibility. It excludes ProBoo, Android system UIDs, dialer, launcher, keyboard and administrative roles, with additional name exclusions for sensitive packages. It checks current roles again immediately before sending Home. These conservative filters may also exclude some ordinary apps.
- **Windows** filters duplicate transitions and gives each transition a serial number. An asynchronous decision from an earlier visit cannot send a later visit Home. **LimitService** processes a queue in arrival order. It never requests window content. It uses package names and window changes, plus the class of ProBoo’s own window to ignore its alerts. Temporary Android dialogs suspend enforcement until the next app transition. The visit clock continues during a temporary dialog and productive focus pauses.
- **AppSession** stores the start instant, elapsed-realtime anchor, boot counter, accounting date, budget and measured duration. The service saves the opening before showing the banner. Timed visits have a single delayed job for the next warning, expiry, schedule boundary or checkpoint, whichever comes first. There is no continuous usage polling or service wake lock. Screen off ends a visit. The first observed unlocked app window starts the next one.
- **LimitDao** aggregates visits by package and reset date. Android usage totals can differ from limit totals because monitoring begins when enforcement is active. Timed sessions checkpoint approximately once per minute. On a same-boot reconnect with the same package and date, elapsed time continues from the durable anchor. With another package or reboot, only the recorded duration is known. A disconnected gap can therefore overcount or undercount time. A reboot or process loss does not erase recorded openings.
- **LimitAlert** uses a temporary accessibility overlay. It does not request Draw over other apps. The service requests the supported Home action. Android retains control over the app and recent tasks.

## Platform limits and checks

This is a self-management aid. Android and device vendors can delay or omit transitions, stop the service or decline a Home action. A hidden or undelivered launcher event, an OEM permission window, split screen, picture-in-picture and notification shade transitions can leave the last observed package stale. The tracked package is the latest observed active app. The service cannot attribute simultaneous foreground use. Reopen the app or reconnect the service if no transition arrives after unlocking. Time-zone or manual clock changes can change the accounting bucket and cooldown. Elapsed visit timing uses a monotonic clock. There is no tamper protection.

For a physical test, start with a harmless app at two openings, one minute per opening and a ten-second warning. Switch activities inside it, leave early once, return once, wait for expiry, then try a third visit. Check the stored rows, verify the alert and Home response, and ensure Settings, the launcher and calls remain usable. Repeat after reboot, across reset and with accessibility disabled. Unit tests cover rule arithmetic and transition deduplication. System behavior requires Android device testing.

See Android's [AccessibilityService reference](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService), [overlay window types](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_ACCESSIBILITY_OVERLAY) and [package visibility guide](https://developer.android.com/training/package-visibility).
