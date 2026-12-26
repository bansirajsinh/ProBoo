package com.proboo.app.limits

import android.content.Intent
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
        val essentials = listOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            Intent(Settings.ACTION_SETTINGS), Intent(Intent.ACTION_DIAL)).flatMap {
            pm.queryIntentActivities(it, 0).map { r -> r.activityInfo.packageName }
        } + repo.keyboards() + ctx.packageName + "com.google.android.apps.safetyhub"
        for (p in essentials.distinct()) {
            assertFalse(p, apps.any { it.pkg == p })
            assertFalse(p, repo.canRestrict(p))
        }
        val mode = InstrumentationRegistry.getArguments().getString("limitSweep")
        if (mode != null) {
            check(Build.MODEL.contains("sdk",true) && Build.FINGERPRINT.contains("generic") ||
                Build.MODEL.startsWith("sdk_gphone") && Build.DEVICE.startsWith("emu"))
            val counts = repo.blocks.first().groupingBy { it.pkg }.eachCount()
            val log = apps.map { app ->
                assertTrue(app.pkg, repo.canRestrict(app.pkg))
                if (mode == "prepare") repo.save(AppLimit(app.pkg, category = "Distracting",
                    enabled = true, mode = Mode.SCHEDULE, start = 0, end = 0))
                listOf(app.pkg, app.label, counts[app.pkg] ?: 0).joinToString("|")
            }
            File(ctx.getExternalFilesDir(null), "sweep.txt").writeText(log.joinToString("\n"))
        }
        Unit
    }
}
