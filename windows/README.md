# ProBoo for Windows 11

[Download the portable Windows app](https://github.com/bansirajsinh/ProBoo/releases/download/windows-v6.3.0/ProBoo-Windows-v6.3.0.exe) · [Release and checksums](https://github.com/bansirajsinh/ProBoo/releases/tag/windows-v6.3.0)

Save the EXE in a permanent folder and open it. The ZIP contains the same program, its SHA-256 checksum and this guide. Extract it before running. ProBoo runs as your Windows user without an installer or an account. This build is unsigned, so Windows may show an unknown publisher warning.

**Updating from a previous Windows build** — Exit ProBoo from the tray before replacing the EXE. Keep the installed filename and path for existing shortcuts. If moving the file, disable start at sign-in before moving it and re-enable it from the new location. Your existing Windows workspace opens automatically. Make a backup before updating. Avoid reopening an older build once you save new data.

## Learn Python and machine learning

Open **Learn**, press **Ctrl + 5** or use **Learn Python & ML** in the tray. Switch tracks, expand a chapter, or search by title, chapter and number. Star a lesson for later. The star next to the progress bar filters saved lessons. Use **Alt + Left** and **Alt + Right** to move between lessons. Each track remembers your last selection. Completing a lesson is independent of checking off a practice task.

The portable app includes 18 Python labs and 51 machine learning lessons across 11 chapters. Use **Show answer** to check your understanding, **Save study card** for spaced review in Projects & study, or **Create practice task** to schedule the exercise. Examples show recorded output. Copy them into your own Python environment to experiment. ProBoo never evaluates code in a book or starts a Python interpreter.

[Download the 55-page ML workbook](https://github.com/bansirajsinh/ProBoo/releases/download/windows-v6.3.0/ProBoo-ML-Workbook.pdf). The **Reading list** opens the [ISLP Python book and labs](https://www.statlearning.com/), [Stanford CS229 notes](https://cs229.stanford.edu/main_notes.pdf), [Google ML Crash Course](https://developers.google.com/machine-learning/crash-course), [Inria scikit-learn MOOC](https://inria.github.io/scikit-learn-mooc/), [Dive into Deep Learning](https://d2l.ai/) and more. These external titles remain on their publishers’ sites. Lessons work offline.

![Machine learning lesson on gradient descent](Learning.png)

### Optional local Python book

If you own the 365-page CodeWithNishchal Python edition with the 371-entry index, build your personal pack from the repository root. Replace the input path with your own copy.

```powershell
python -m pip install pypdfium2==5.16.1 Pillow
python windows/ImportPython.py "C:\path\to\python-notes.pdf" "$env:LOCALAPPDATA\ProBoo\python.proboo"
```

Reopen Learn. The sidebar now shows the full personal index. Select **Page** beside a lesson for original layouts, code indentation and tables. The extracted text can contain line wrapping and numbering discrepancies. Check the source page if in doubt. Examples may deliberately illustrate syntax errors. Use **Chapter lab** for a tested exercise. The book, page images and automatically extracted review prompts stay on the device. Saved cards and tasks are part of your local workspace. Keep personal packs and workspace backups private.

### Verify or regenerate study materials

The Windows build reads the reviewed static resources. For a separate exercise check, run `python windows/CheckExamples.py` with Python 3.10, numpy 2.2.6, pandas 2.3.3 and scikit-learn 1.7.2. This executes the repository’s built-in examples, so review changes before running. Use `--update` only after checking a deliberate change. To rebuild the original workbook on Windows, install ReportLab and run `python windows/Workbook.py`. Set `PROBOO_TEST_COURSE` to a private pack path for optional integration coverage when running `Build.ps1 -Test`.

## Custom reminders

Select **New reminder**, press **Ctrl + R**, use the tray menu or choose the bell in an open note. A note creates a separate reminder with a copy of its title and text. Enter a local time, select AM or PM and choose Once or Daily. Standalone reminders alert only at that time and are managed in Tasks. A new daily reminder whose time has passed starts tomorrow. Switch off **Remind me** to silence it.

A regular task can also repeat daily. With reminders enabled, it alerts five minutes before and at the due time. Marking a daily item done completes that day only. It returns to Open the next day. On the glass reminder, choose **Mark done** or **Edit**. Pausing notifications or changing a time clears stale alerts.

## Projects & study

Select **Projects & study** or press **Ctrl + 4**. This window can stay beside your editor. Your source code, datasets and other applications are never scanned.

- **Project board** — Create a task with a project name and search for that name to filter the board. Drag tasks between To do, In progress and Done or use the arrows. Changes also appear in Tasks and its widgets.
- **Focus** — Choose 25, 50 or 90 minutes and start independent study or use Focus on a task. Pause or resume at any time. The countdown uses elapsed time and survives closing the window. Sleep counts toward elapsed time. Finished focus blocks contribute to the daily total. On completion, start a five-minute break or mark the linked task done.
- **Study cards** — Write questions and answers or add 12 optional starter cards. Recall the answer, then reveal it. Again schedules a retry in ten minutes, Hard in six hours and Got it in 1, 3, 7, 14, 30 or 60 days. This is a fixed practice schedule. Editing the answer or question resets the interval.
- **ML experiments** — Record a model, dataset and validation split, metric, score, scoring direction and notes. Include parameters and the code revision for reproducibility. Copy a run to reuse its setup. Only runs with the same dataset/split label, metric and direction compete for the best score. This is a manual local log.
- **Glass controls** — Confirm deletion within ProBoo. Undo a move to Trash for notes, tasks or habits to restore the item and its previous sticky. Recover other deleted entries from their section’s Trash. Permanent deletion has a separate warning. Motion follows Windows animation and high contrast preferences.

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

Closing the main window leaves active widgets, timers and reminders in the tray. Choose **Exit ProBoo** to stop them. Sign-in launches with the workspace hidden. Widgets stay behind normal apps unless you explicitly pin one above them. Reminders are ProBoo panels, so they require the app running in an awake, signed-in desktop session. They do not enter Windows notification history. The app checks at minute boundaries and every 12 seconds, queues simultaneous reminders and drops alerts that are 15 minutes late.

| Shortcut | Action |
| --- | --- |
| Ctrl + 1, 2 or 3 | Open Notes, Tasks or Habits |
| Ctrl + 4 | Open Projects & study |
| Ctrl + 5 | Open Learn |
| Ctrl + R | Set a reminder |
| Ctrl + L | Browse the routine library |
| Ctrl + N | Create an item in this section |
| Ctrl + F | Search titles and text |
| Ctrl + S | Save in the editor |

## Local data

The Windows workspace is independent of Android. There is no phone sync, usage tracking or app limiting. Items, check-ins and widget positions stay in `%LOCALAPPDATA%\ProBoo`. Close ProBoo from the tray before copying this folder for a backup. The XML files are readable by your Windows account. The previous saved version remains in `workspace.xml.bak` for recovery and can contain recently removed items.

The local file `startup-status.txt` contains only the most recent tray launch time, app version, widget counts, workspace visibility and reminder status. It contains no item contents.

## Design references

- [GitHub Projects boards](https://docs.github.com/en/issues/planning-and-tracking-with-projects/customizing-views-in-your-project/customizing-the-board-layout) and [Windows Focus](https://support.microsoft.com/en-us/windows/experience/focus-stay-on-task-without-distractions-in-windows) informed task movement and focus blocks.
- [AERO on spacing and retrieval](https://www.edresearch.edu.au/guides-resources/practice-guides/spacing-and-retrieval-practice-guide-full-publication) and [Anki’s study guide](https://docs.ankiweb.net/manual/studying) informed the reveal and review flow.
- [MLflow experiment tracking](https://mlflow.org/docs/latest/ml/tracking/) informed dataset-specific metric comparisons. The practice prompts draw on [scikit-learn pitfalls](https://scikit-learn.org/stable/common_pitfalls.html), [time-series validation](https://scikit-learn.org/stable/modules/cross_validation.html), [Python’s FAQ](https://docs.python.org/3/faq/programming.html) and [PostgreSQL aggregation](https://www.postgresql.org/docs/current/tutorial-agg.html).
- [Microsoft window styles](https://learn.microsoft.com/en-us/windows/win32/winmsg/extended-window-styles) and [modeless windows](https://learn.microsoft.com/en-us/dotnet/desktop/wpf/windows/how-to-open-window-dialog-box) informed desktop widget and note editor behavior.

## Build from the repository

Use PowerShell on Windows 11 with .NET Framework 4.8 or later. The scripts use the Framework compiler and WPF. The icon is generated from `brand/proboo.svg`. The build embeds offline content from the Android source files RoutineIdeas.kt, ReadingShelf.kt and MotivationPlan.kt. No Android tools are required.

```powershell
.\windows\Build.ps1 -Test
.\windows\Build.ps1 -Package
```

Tests reference the compiled EXE, use isolated files under `windows/build` and render offscreen windows. They do not change sign-in settings. Packaging runs the checks first and writes the EXE, SHA-256 and ZIP under `windows/build/release`. A fresh build may have a different file hash.

Made with 🩷 by Bansirajsinh
