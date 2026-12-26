<div align="center">

# ProBoo

**Own your time. Design your day.**

A personal, offline-first Android productivity app for intentional screen time, focus sessions, earned breaks, tasks, habits, and alarms — with **zero accounts, zero cloud sync, zero ads, and no internet permission**.

<p>
  <a href="https://github.com/bansirajsinh/ProBoo/actions/workflows/android.yml">
    <img src="https://github.com/bansirajsinh/ProBoo/actions/workflows/android.yml/badge.svg" alt="ProBoo Android CI" />
  </a>
  <img src="https://img.shields.io/badge/Version-1.1.0-8CE94C?style=flat" alt="Version 1.1.0" />
  <img src="https://img.shields.io/badge/Android-10%2B%20(API%2029–36)-3DDC84?style=flat&logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?style=flat&logo=kotlin&logoColor=white" alt="Kotlin 2.2.10" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3" />
  <img src="https://img.shields.io/badge/Offline--First-No%20Internet%20Permission-111827?style=flat" alt="Offline-First" />
</p>

</div>

---

## Highlights

- **100% On-Device & Private** — No sign-in, no telemetry, no ad SDK, no `INTERNET` permission, and `allowBackup="false"`. Your phone is the sole source of truth.
- **Layered Glass UI** — Dark, Light, and System themes built with Jetpack Compose Material 3, edge-to-edge layout, adaptive navigation, an original clock/checkmark icon, and the bundled **Manrope** typeface.
- **Real Focus Accountability** — Link focus sessions to productive apps, confirm completed work, and earn spendable break minutes inside a transactional reward wallet.
- **Tomorrow-First Habit Planner** — Schedule daily habits or per-date overrides across a horizontal 48-slot (half-hour) timeline with press-and-drag gestures.
- **Flexible App Limits** — Six enforcement modes powered by an opt-in Android Accessibility service with automatic exclusion of essential system apps.

---

## Features

| Area | What ProBoo Includes |
| --- | --- |
| **Home Dashboard** | Daily screen-time ring vs. yesterday, quick actions (**Start focus**, **Add task**, quick alarm clock), pending tasks, next ringing alarm, next scheduled habit, most-used apps, 7-day trend, daily score, and active streak. |
| **App Limits** | Search, filter, and sort installed apps with 6 limit modes: **Combined**, **Session**, **Strict daily lock**, **Daily time**, **Schedule**, and **Focus only**. Supports essential-app exemptions, 30-second timeout warnings, and automatic Home return on expiry. |
| **Focus & Reward Wallet** | Work/break/custom timers and stopwatch, optional ambient sound, productive-app foreground tracking, atomic Room reward credit claims, daily caps, expiration tracking, and single-visit bonus passes for eligible locked apps. |
| **Habits & Tomorrow Planner** | Routine groups (*Morning*, *Anytime*, *Evening*), daily times or calendar-only entries, Home check-ins, 4-week heatmap, current/best streaks, and a horizontal midnight–11:30 PM (48 half-hour slots) planner with drag-and-drop, tap-to-place, per-date overrides, and one-tap undo. |
| **Tasks & Quick Alarms** | CRUD tasks with checklists/subtasks, recurrence, independent reminders and ringing alarms, quick alarm creation from the top bar, 5-minute advance alerts + on-time triggers, **Universal alarm sound** picker, snooze, and a **12/24-hour** clock toggle. |
| **Analytics & Export** | Today, yesterday, 7/30-day, month, year, and custom ranges; category ring, app rankings, trend bars, hourly heatmap, explicit 60-year usage projection, and **CSV export** (`date,package,foreground_ms,openings,longest_session_ms`) via Android's file picker. |
| **Profile & Controls** | Optional profile fields (name, role/course, school/workplace, intention), daily rotating Home quote, opt-in **Daily motivation** notification windows, step-by-step **Permission centre**, and one-tap permanent data wipe. |

### How the Daily Score Works

The daily score is a personal progress indicator (normalized over available components when a metric is missing):

| Component | Weight | Basis |
| --- | ---: | --- |
| Tasks | 30 | Completed vs. due tasks for the day |
| Focus | 25 | Completed work time vs. focus goal (capped at 100%, breaks excluded) |
| Screen budget | 20 | Full score up to the screen goal; scaled by `goal / actual` above it |
| Limit adherence | 15 | Deducts 1/5 per blocked attempt (active when monitoring + rules are enabled) |
| Consistency | 10 | Scales by consecutive active days up to 7 days |

---

## Architecture

ProBoo follows an offline-first, single-activity Compose architecture backed by a shared **Room** database and **DataStore** preferences injected via **Hilt**.

```mermaid
flowchart TD
    UI["Jetpack Compose UI (ui/Shell, Home, Analytics, Habits, Welcome)"] --> VM["MainModel (HiltViewModel)"]
    UI --> FR["Feature Screens (limits/, focus/, tasks/)"]
    VM --> REPO["Repositories (History, HabitCoordinator, Limit, Focus, Task)"]
    FR --> REPO
    REPO --> DB["Room Database v3 (proboo_database)"]
    REPO --> DS["DataStore (preferences & tone settings)"]
    LS["LimitService (AccessibilityService)"] --> REPO
    RS["RingService & AlarmActivity"] --> REPO
    WM["WorkManager (ImportWorker, MotivationWorker)"] --> REPO
```

### Project Structure

```text
ProBoo/
├── app/
│   ├── schemas/com.proboo.app.data.ProDatabase/   # Exported Room schemas (v1, v2, v3)
│   └── src/
│       ├── main/java/com/proboo/app/
│       │   ├── ProBoo.kt                          # @HiltAndroidApp + background scheduling
│       │   ├── MainActivity.kt                    # Single-activity Compose + SplashScreen host
│       │   ├── data/                              # Room DB, Usage history, Habits, Tone settings
│       │   ├── domain/                            # Disjoint timeline & daily score logic
│       │   ├── focus/                             # Timer, ambient sound, atomic reward wallet
│       │   ├── limits/                            # LimitService, rule reducers, alerts & UI
│       │   ├── tasks/                             # Recurrence, scheduler, RingService & AlarmActivity
│       │   └── ui/                                # Shell, Design, Home, Analytics, Habits, Planner, Access
│       ├── main/res/                              # Manrope font, adaptive icon, theme & XML configs
│       ├── test/                                  # JVM unit tests (45 passing)
│       └── androidTest/                           # Room migration, navigation, wallet & task tests
├── benchmark/                                     # Macrobenchmark & baseline profile module
├── .github/workflows/android.yml                  # CI workflow (tests, lint, debug & release checks)
└── licenses/Manrope-OFL.txt                       # Bundled font license
```

---

## Tech Stack

| Category | Technology |
| --- | --- |
| **Build System** | Gradle `9.1.0`, Android Gradle Plugin `9.0.1` (built-in Kotlin), JDK `17`, SDK `36` (`minSdk 29`) |
| **UI & Navigation** | Jetpack Compose BOM `2026.02.01`, Material 3, Material Icons Extended `1.7.8`, Navigation Compose `2.9.7`, Core SplashScreen `1.2.0` |
| **State & DI** | Lifecycle Runtime/ViewModel Compose `2.10.0`, Hilt `2.59.2` (KSP `2.3.5`) |
| **Persistence & Background** | Room `2.8.4` (auto-migrations `1 → 2 → 3`), DataStore Preferences `1.2.0`, WorkManager `2.11.1` |
| **Performance & Testing** | ProfileInstaller `1.4.1`, Macrobenchmark `1.4.1`, UI Automator `2.3.0`, JUnit `4.13.2`, Compose UI Test, Room Testing |

---

## Permissions Overview

Every sensitive permission is optional and controlled inside **Settings → Permission centre** with clear explanations before opening Android Settings:

| Permission | Enables | When Left Off |
| --- | --- | --- |
| **Usage access** (`PACKAGE_USAGE_STATS`) | Imports foreground app durations and opening counts for reports | Screen-time reports stop updating |
| **Accessibility service** (`LimitService`) | Detects foreground package switches, times visits, shows alerts, and returns Home | App blocking and app-linked focus pause |
| **Notifications** (`POST_NOTIFICATIONS`) | Task/habit reminders, alarm controls, focus alerts, and daily motivation | Alerts stay paused |
| **Alarms & reminders** (`SCHEDULE_EXACT_ALARM`) | Precise trigger timing on Android 12+ | Ringing alarms pause; reminders may arrive late |
| **Full-screen alarms** (`USE_FULL_SCREEN_INTENT`) | Shows `AlarmActivity` over the lock screen when allowed | Use the alarm notification controls instead |

> **Accessibility disclosure:** ProBoo only reads foreground package names and window-change timestamps to apply your own rules and focus sessions. It does not request window-content retrieval and never reads messages, passwords, typed text, or screenshots.
>
> **Sideloaded installs:** On newer Android versions (including Xiaomi / HyperOS), **Restricted settings** may limit accessibility access for sideloaded APKs. Tasks and unlinked focus timers work without special access.

---

## Getting Started

### Prerequisites
- **Android Studio** supporting AGP `9.0.1`
- **JDK 17**
- **Android SDK Platform 36**, **Build-Tools 36.0.0**, and **Platform-Tools**

### Build & Run in Android Studio
1. Clone this repository:
   ```bash
   git clone https://github.com/bansirajsinh/ProBoo.git
   cd ProBoo
   ```
2. Open the folder in Android Studio and wait for Gradle sync.
3. Select the **`app`** configuration (`debug` variant) and a physical device or emulator running **Android 10 (API 29) or newer**.
4. Click **Run**.

### Command Line Builds

**Windows (PowerShell):**
```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.proboo.app/.MainActivity
```

**macOS / Linux:**
```bash
chmod +x gradlew
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.proboo.app/.MainActivity
```

### Release Signing & CI
- Release builds (`:app:assembleRelease`) enable **R8 minification** and **resource shrinking**, outputting `app/build/outputs/apk/release/app-release-unsigned.apk`. Always keep your private keystore **outside** the repository.
- [GitHub Actions](.github/workflows/android.yml) automatically runs unit tests, Android Lint, `assembleDebugAndroidTest`, `assembleDebug`, APK signature/SHA-256 verification, and checks `:app:assembleRelease` on every push, pull request, or manual dispatch.

---

## Testing

- **JVM Unit Tests:** `45` tests passing (`0` failures) covering timeline interval math, daily score calculation, focus reward math, app limit reducers, reset windows, task scheduling rules, and habit coordination.
- **Instrumented Android Tests:** Room schema migration tests (`v1 → v2 → v3`), Compose five-tab navigation, concurrent reward wallet claims, limit persistence, and task CRUD/integration tests.
- Run connected tests only on a disposable test device or emulator:
  ```bash
  ./gradlew :app:connectedDebugAndroidTest
  ```

---

## Privacy & Data Safety

- All data is stored locally in app-private **Room** (`proboo_database`) and **DataStore** (`preferences`).
- Automatic Android cloud backup and device-to-device transfer are disabled (`allowBackup="false"`).
- Exported CSV reports are plain files written only to locations you explicitly select.
- Use **Settings → Privacy and data → Delete all ProBoo data** to wipe local records, schedules, and preferences.

---

## License & Attribution

- **Font:** [Manrope](licenses/Manrope-OFL.txt) bundled under the SIL Open Font License.
- **Version:** `1.1.0` (`versionCode 2`) — Personal testing build.

<div align="center">

Made with 🩷 by **Bansirajsinh**

</div>
