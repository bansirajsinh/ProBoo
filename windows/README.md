# ProBoo for Windows 11

[Download the portable Windows app](https://github.com/bansirajsinh/ProBoo/releases/download/windows-v6.1.0/ProBoo-Windows-v6.1.0.exe) · [Release and checksums](https://github.com/bansirajsinh/ProBoo/releases/tag/windows-v6.1.0)

Save the EXE in a permanent folder and open it. The ZIP contains the same program, its SHA-256 checksum and this guide. Extract it before running. ProBoo runs as your Windows user without an installer or an account. This build is unsigned, so Windows may show an unknown publisher warning.

**Updating from Windows v6.0** — If you enabled start at sign-in, turn it off in the old version first. Choose **Exit ProBoo** in the tray and open the new EXE. Your existing Windows workspace opens automatically. Re-enable sign-in in the new version if you wish.

## Routine library

Open **Routine library** from any section, press **Ctrl + L** or click the books icon on your task or habit widget. Choose Tasks or Habits. Search by title, description, topic or number. Browse 150 daily ideas, 15 priorities and 20 questions. Workday selects 18 of these for a work-from-home day.

Select **+** to review the prefilled title, description, time and reminder. Workday suggestions between 10 AM and 5 PM default to weekday habits or a one-time task at the next available weekday time. Other habits default to every day. Adjust any details and use **Save**. Cancel leaves your lists unchanged.

## Daily motivation

The reading changes at 8 AM and 8 PM local time. The 111 readings consist of 28 short excerpts, 58 labeled reflections and 25 ProBoo prompts. Select **+** on the reading to save a copy with its credit as a note. Pin it to see the current reading on your desktop. Notifications start enabled. Turn them off in **Settings → Daily motivation notifications** if you only want to read in the app and widget.

## Desktop widgets

- In the left sidebar, click **+** beside Notes, Tasks or Habits to add a list widget. Use the same control beside Motivation to add the current reading.
- Use **Stick on desktop** in an editor or the pin beside an item to give it its own sticky window.
- Use **+** on a list to create another item. On a single sticky, **+** starts another sticky of that type. Select a title or the pencil to edit. The trash can moves the item to Trash after confirmation. Restore or permanently delete it from its section in the main app.
- Select the circle to complete or undo a task or habit. Scheduled habits use the current local day.
- Move a widget by its header. Drag its bottom-right corner to resize. The sun adds contrast on bright wallpaper. The bottom pin keeps the widget above other windows. **×** removes only the widget.
- Desktop widgets are independent transparent windows. They normally stay behind your work. If Show Desktop hides them, use **Bring widgets forward** on the ProBoo tray menu. Settings also has **Show my widgets**.
- Enable **Settings → Start ProBoo when I sign in** to restore widgets at sign-in. Keep the EXE in place while enabled. Disable this setting before moving or removing the program.

## Work with your lists

**Notes** save automatically after a short pause, when the editor loses focus and when you close it. Titles are optional. Use a star or add a date to make notes easier to find.

**Tasks** can have a description, priority, due date and time. Enable **Remind me** for an advance reminder five minutes before the due time and another when due. Complete a task to silence its pending reminders.

**Habits** can repeat on any combination of weekdays from a start date. Set an optional reminder for the selected time. Use the seven days in the main list to review or correct recent check-ins. Streaks count scheduled days.

When widgets, daily motivation notifications or active reminders are enabled, closing the main window leaves ProBoo running in the system tray. Use the tray icon to reopen it or **Exit ProBoo** to stop it. Reminders need a running app and an awake PC. Windows notification settings can delay or suppress them. The app checks every 12 seconds, spaces out simultaneous reminders and drops alerts that are 15 minutes late.

| Shortcut | Action |
| --- | --- |
| Ctrl + 1, 2 or 3 | Open Notes, Tasks or Habits |
| Ctrl + L | Browse the routine library |
| Ctrl + N | Create an item in this section |
| Ctrl + F | Search titles and text |
| Ctrl + S | Save in the editor |

## Local data

The Windows workspace is independent of Android. There is no phone sync, usage tracking or app limiting. Items, check-ins and widget positions stay in `%LOCALAPPDATA%\ProBoo`. Close ProBoo from the tray before copying this folder for a backup. The XML files are readable by your Windows account. The previous saved version remains in `workspace.xml.bak` for recovery and can contain recently removed items.

## Build from the repository

Use PowerShell on Windows 11 with .NET Framework 4.8 or later. The scripts use the Framework compiler and WPF. The icon is generated from `brand/proboo.svg`. The build embeds offline content from the Android source files RoutineIdeas.kt, ReadingShelf.kt and MotivationPlan.kt. No Android tools are required.

```powershell
.\windows\Build.ps1 -Test
.\windows\Build.ps1 -Package
```

Tests reference the compiled EXE, use isolated files under `windows/build` and render offscreen windows. They do not change sign-in settings. Packaging runs the checks first and writes the EXE, SHA-256 and ZIP under `windows/build/release`. A fresh build may have a different file hash.

Made with 🩷 by Bansirajsinh
