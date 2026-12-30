package com.proboo.app.limits

import android.content.Intent
import android.app.usage.UsageEvents
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import com.proboo.app.data.windowEvents
import android.provider.Settings
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.HabitEntry
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Default run only checks eligibility. Pass -e limitSweep prepare on a
 * disposable emulator to save all-day rules and -e limitSweep report to
 * export block counts. The fixture changes only the emulator test database. */
class InstalledRulesTest {
    @Test fun installedAppsAndProtectedRolesAgree() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = EntryPointAccessors.fromApplication(ctx, HabitEntry::class.java).database()
        val repo = LimitRepository(db, ctx)
        repo.refresh()
        val apps = repo.apps.value
        assertEquals(apps.size, apps.distinctBy { it.pkg }.size)
        val pm = ctx.packageManager
        val input = ctx.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        val enabled = requireNotNull(input).enabledInputMethodList.map { it.packageName }.toSet()
        val selected = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.let(android.content.ComponentName::unflattenFromString)?.packageName
        val protectedKeyboards = repo.keyboards()
        assertTrue(protectedKeyboards.containsAll(enabled))
        if (enabled.isNotEmpty()) assertEquals(enabled + listOfNotNull(selected), protectedKeyboards)
        val essentials = listOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            Intent(Settings.ACTION_SETTINGS), Intent(Intent.ACTION_DIAL)).flatMap {
            pm.queryIntentActivities(it, 0).map { r -> r.activityInfo.packageName }
        } + protectedKeyboards + ctx.packageName + "com.google.android.apps.safetyhub"
        for (p in essentials.distinct()) {
            assertFalse(p, apps.any { it.pkg == p })
            assertFalse(p, repo.canRestrict(p))
        }
        val mode = InstrumentationRegistry.getArguments().getString("limitSweep")
        if (mode != null) {
            check(Build.MODEL.contains("sdk",true) && Build.FINGERPRINT.contains("generic") ||
                Build.MODEL.startsWith("sdk_gphone") && Build.DEVICE.startsWith("emu"))
            if (mode == "filters" && Build.VERSION.SDK_INT >= 35) {
                val manager = requireNotNull(ctx.getSystemService(UsageStatsManager::class.java))
                val end = System.currentTimeMillis() - 5_000
                val start = end - 600_000
                fun read(stream: UsageEvents?) = buildList {
                    val events = requireNotNull(stream)
                    val e = Event()
                    while (events.hasNextEvent() && events.getNextEvent(e)) {
                        add(Triple(e.eventType, e.timeStamp, e.packageName))
                    }
                }
                val raw = read(manager.queryEvents(start, end))
                assertTrue(raw.isNotEmpty())
                val required = setOf(Event.ACTIVITY_RESUMED, Event.ACTIVITY_PAUSED,
                    Event.KEYGUARD_SHOWN, Event.SCREEN_NON_INTERACTIVE)
                val history = required + setOf(Event.KEYGUARD_HIDDEN, Event.SCREEN_INTERACTIVE,
                    Event.DEVICE_STARTUP, Event.DEVICE_SHUTDOWN)
                fun checkFilter(expected: Set<Int>, dashboard: Boolean, shade: Boolean): Int {
                    val filtered = read(manager.windowEvents(start, end, dashboard, shade))
                    assertEquals(raw.filter { it.first in expected }, filtered)
                    return filtered.size
                }
                val monitor = checkFilter(required, false, false)
                val shade = checkFilter(required + Event.USER_INTERACTION, false, true)
                val usage = checkFilter(history, true, false)
                android.util.Log.i("ProBooFilterTest",
                    "All=${raw.size} monitor=$monitor shade=$shade history=$usage")
                return@runBlocking
            }
            val counts = repo.blocks.first().groupingBy { it.pkg }.eachCount()
            val log = apps.map { app ->
                assertTrue(app.pkg, repo.canRestrict(app.pkg))
                if (mode == "prepare") repo.save(AppLimit(app.pkg, category = "Distracting",
                    enabled = true, mode = Mode.SCHEDULE, start = 0, end = 0))
                if (mode == "matrix") {
                    // Preserve earlier trials on the disposable guest. Add three fresh
                    // openings to the player, leaving the original usage in the ledger.
                    val r = AppLimit(app.pkg, enabled = true, minutes = 1, warning = 10, rewards = false)
                    val day = r.bucket(java.time.ZonedDateTime.now())
                    val used = repo.dao.total(app.pkg, day) ?: Totals()
                    when (app.pkg) {
                        "com.proboo.playbacktrial" -> repo.save(r.copy(openings = used.opens + 3,
                            daily = ((used.used + 59_999L) / 60_000L).toInt() + 3))
                        "com.google.android.deskclock" -> repo.save(r.copy(mode = Mode.SESSION,
                            openings = used.opens + 2, cooldown = 1))
                        "com.android.chrome" -> repo.save(r.copy(mode = Mode.STRICT, openings = 3))
                        "com.google.android.calendar" -> {
                            repo.save(r.copy(mode = Mode.DURATION, daily = 1))
                            if (used.opens == 0) {
                                val now = System.currentTimeMillis()
                                repo.dao.open(AppSession(pkg = app.pkg, bucket = day, started = now - 45_000,
                                    elapsedStart = 0, boot = 0, budget = 60_000, bonus = false,
                                    duration = 45_000, ended = now))
                            }
                        }
                        "com.google.android.apps.maps" -> repo.save(r.blockAllDay())
                        "com.google.android.apps.photos" -> repo.save(r.copy(mode = Mode.FOCUS, focusBlock = true))
                        "com.google.android.gm" -> repo.save(r.copy(enabled = false, category = "Distracting"))
                        "com.google.android.youtube" -> repo.save(r.copy(openings = 5, minutes = 5, daily = 25))
                    }
                }
                if (mode == "alerts") {
                    when (app.pkg) {
                        "com.android.chrome" -> repo.save(AppLimit(app.pkg, enabled = true,
                            freeHours = true, window = true, start = 0, end = 0))
                        "com.google.android.deskclock" -> repo.save(AppLimit(app.pkg, enabled = true,
                            openings = 2, minutes = 1, daily = 2, warning = 10, rewards = false))
                        "com.google.android.youtube" -> repo.save(AppLimit(app.pkg).blockAllDay())
                    }
                }
                if (mode == "video" && app.pkg == "com.google.android.youtube") {
                    repo.save(AppLimit(app.pkg, category = "Entertainment", enabled = true,
                        openings = 5, minutes = 5, daily = 25, rewards = false))
                }
                if (mode == "video" && app.pkg in setOf("com.google.android.deskclock", "com.proboo.playbacktrial")) {
                    repo.save(AppLimit(app.pkg, enabled = true,
                        openings = 2, minutes = 1, daily = 2, warning = 10, rewards = false))
                }
                if (mode == "sample") {
                    val rule = AppLimit(app.pkg, category = "Distracting", enabled = true)
                    when (app.pkg) {
                        "com.android.chrome", "com.google.android.youtube" -> repo.save(rule.blockAllDay())
                        "com.google.android.deskclock" -> {
                            // A new trial adds one minute and one opening without clearing
                            // any earlier sessions from a previous install on the test AVD.
                            val bucket = rule.bucket(java.time.ZonedDateTime.now())
                            val recorded = repo.dao.total(app.pkg, bucket) ?: Totals()
                            val available = (recorded.used + 59_999L) / 60_000L + 1
                            repo.save(rule.copy(openings = recorded.opens + 1, minutes = 1,
                                daily = available.toInt(), rewards = false))
                        }
                    }
                }
                listOf(app.pkg, app.label, counts[app.pkg] ?: 0).joinToString("|")
            }
            File(ctx.getExternalFilesDir(null), "sweep.txt").writeText(log.joinToString("\n"))
        }
        Unit
    }
}
