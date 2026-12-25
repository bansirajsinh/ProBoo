# Tasks and alarms

## Plan a day

Open **Tasks** and choose **Add task**. Enter a title. Choose a category from the chips or type your own. Set the start and due dates and times independently. The due date controls the Today, Tomorrow and Calendar lists. Tap a date to open the system calendar or a time to use the 24-hour clock. Dates and times use the phone's local time zone.

Use **+** next to a checklist item to add it. Under **Duration, tags & notes**, enter estimated and actual minutes manually. **Save** writes the occurrence to Room. Neither alert is required.

* Tap a row to edit it. A checkbox or a right swipe completes or reopens it. Expand the checklist bar to check individual steps.
* Swipe left to delete. **Undo** is available while the message stays visible on this screen. The row menu also offers archive, duplicate and Start focus. A duplicate opens an unsaved copy with unchecked steps. Check the dates before saving the copy.
* Search matches titles, categories, descriptions, tags and notes within the selected view. Scroll the top filter strip horizontally for additional views. Under Calendar, tap the date to jump to any day. Choose **Sort → Manual** and drag a handle to another visible row to reorder. Screen reader users can use Move up and Move down.
* Use **Archived** to restore a task. Archived tasks are excluded from scheduled alerts and dashboard counts.

## Set a wake-up task

1. Grant notifications and exact alarms in the Permission Centre. Check the **Ringing alarms** channel. Enable full-screen notifications if available and desired.
2. Add **Wake up**, set tomorrow as both dates, and choose 09:00 for start and due. Select **Daily**.
3. Turn on **Enable ringing alarm** and verify the date and time beside Ring. Choose a sound, vibration and a safety timeout from 1 to 30 minutes. Leave the reminder off if a second notification would be distracting. Save.
4. At ring time, use **Complete task & stop alarm**, snooze for 5 or 10 minutes, or silence without completing. If a full-screen alert is unavailable, tap the ongoing notification. Simultaneous alarms queue. Completing or silencing the first plays the next. The timeout applies separately to each alarm. Snooze changes only this occurrence.

Always check the alarm volume, Do Not Disturb and any device-specific restrictions before relying on an alarm. A phone that is off or force-stopped cannot deliver normal alarms. This app uses credential-protected storage and restores schedules after reboot and first unlock. It does not play missed alarms retroactively. Open Tasks after boot or permission changes to review any paused or missed alerts. A recently dispatched alert has a one-minute grace period during restoration.

## How this works

Each task series has a row in `tasks`. Each editable occurrence has its own task fields, checklist, reminder and alarm. Completion writes a timestamp and creates the next occurrence inside one transaction. A unique series and ordinal index plus the stored successor flag prevent a repeated completion from creating another copy. Reopening a prior task keeps the existing successor. Deleting or archiving the current uncompleted occurrence stops that chain. Future occurrences are generated on completion, so an uncompleted wake-up task needs an explicit completion before its next alarm can be scheduled.

Repeats advance from the start date by calendar days, weeks or months, keeping the same local time where possible. Invalid times during daylight-saving changes follow Java time zone rules. A day such as the 31st clamps to the last valid day of a short month and returns to the original day in a longer month. Missed due dates are skipped. Selected weekdays govern subsequent starts. The chosen start date is always the first occurrence.

The repository cancels prior pending intents on edits, completion, deletion or archive. Each alert intent includes the occurrence, type and trigger time. The receiver or playback service checks the live database before delivery, so obsolete alarm times are ignored. The Room change and Android scheduling are separate operations. Returning to ProBoo reconciles pending records. Delivery receipts and errors are visible on the task.

Ringing alarms use [Android alarm clocks](https://developer.android.com/develop/background-work/services/alarms) with an explicit immutable foreground-service intent. A user-requested exact alarm can start a [foreground service](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start). Playback uses alarm audio attributes, a bounded safety timer and a player-managed wake lock while sound plays. It never turns up the volume. A missing custom tone falls back to the device alarm tone. Notification-only reminders use an exact idle-capable alarm when allowed and a visibly labeled approximate alarm otherwise. Ringing alarms pause if exact access is missing. Android controls whether a [full-screen notification](https://developer.android.com/develop/ui/views/notifications/build-notification#urgent-message) shows over the lock screen. Anyone able to access the alarm screen can see the task title and use its controls.

**Reward on completion** is optional for High and Urgent tasks. Completion adds five minutes to the wallet if at least five minutes remain under the shared daily earning cap. The wallet identifies the source by occurrence number. Completion, duplicate checking and credit share one Room transaction. Reopening and completing the same occurrence cannot issue a second credit. A new recurring occurrence is eligible independently. Linked focus rewards have their own confirmation workflow.

## Test safely

Run `gradlew.bat :app:testDebugUnitTest --tests "com.proboo.app.tasks.*"` to exercise deterministic time, recurrence and permission rules. Run `gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=com.proboo.app.tasks` on an isolated test device for in-memory Room and Compose tests. These tests do not request a live ringing alarm. Test lock-screen delivery, Doze, sound selection, vibration, snooze, simultaneous alarms, reboot and the emergency action separately on hardware before relying on them.
