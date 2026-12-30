package com.proboo.app.limits

import android.content.ComponentName
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.telecom.TelecomManager
import android.util.LruCache
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.withTransaction
import com.proboo.app.data.ProDatabase
import com.proboo.app.data.usageGranted
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import com.proboo.app.data.windowEvents
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext

private const val TOTALS = """
    SELECT pkg,bucket,
        SUM(CASE WHEN bonus=0 THEN chargedOpenings ELSE 0 END) AS opens,
        SUM(CASE WHEN bonus=0 THEN duration ELSE 0 END) AS used,
        MAX(locked) AS locked, COALESCE(MAX(ended),0) AS `last`
    FROM app_sessions
"""
@Dao
interface LimitDao {
    @Query("SELECT * FROM app_limits") fun all(): Flow<List<AppLimit>>
    @Query("SELECT * FROM app_limits WHERE pkg = :pkg") suspend fun rule(pkg: String): AppLimit?
    @Query("SELECT * FROM blocked_attempts ORDER BY `at` DESC") fun blocks(): Flow<List<BlockedAttempt>>
    @Query(TOTALS + " WHERE bucket >= :since GROUP BY pkg,bucket")
    fun recent(since: String): Flow<List<Totals>>
    @Query(TOTALS + " WHERE pkg = :pkg AND bucket = :day GROUP BY pkg,bucket")
    suspend fun total(pkg: String, day: String): Totals?
    @Query("SELECT * FROM app_sessions WHERE ended IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun live(): AppSession?
    @Upsert suspend fun save(rule: AppLimit)
    @Insert suspend fun open(row: AppSession): Long
    @Update suspend fun update(row: AppSession)
    @Insert suspend fun blocked(row: BlockedAttempt)
}

data class InstalledApp(val pkg: String, val label: String)

// A launcher app can ship an optional keyboard. Only enabled input methods can
// actually be selected. If Android won't report them, protect every known IME.
internal fun protectedInputPackages(
    selected: String?,
    enabled: Set<String>?,
    installed: () -> Set<String>
): Set<String> = buildSet {
    selected?.takeIf(String::isNotBlank)?.let { add(it) }
    addAll(if (enabled.isNullOrEmpty()) installed() else enabled)
}

@Singleton
class LimitRepository @Inject constructor(
    internal val db: ProDatabase,
    @param:ApplicationContext private val context: Context
) {
    internal val dao get() = db.limits()
    private val available = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps = available.asStateFlow()
    val rules = dao.all()
    val blocks = dao.blocks()
    private val usageAvailable = MutableStateFlow(false)
    val hasUsageAccess = usageAvailable.asStateFlow()
    private val icons = LruCache<String, ImageBitmap>(24)
    private val inventoryLock = Mutex()
    private var loadedAt: Long? = null
    fun trimIcons() = icons.evictAll()
    internal val clock = flow {
        while (true) {
            emit(ZonedDateTime.now())
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val totals = clock.map { it.toLocalDate() }.distinctUntilChanged()
        .flatMapLatest { dao.recent(it.minusDays(1).toString()) }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val usage = clock.map { it.toLocalDate() }.distinctUntilChanged()
        .flatMapLatest { db.usage().forDay(it.toString()) }

    val passEligible: Flow<Set<String>> = combine(rules, totals, clock, apps) { rs, all, now, installed ->
        val packages = installed.map { it.pkg }.toSet()
        rs.filter { r ->
            r.pkg in packages && r.category != "Essential" && r.meters(now) && r.bonusAllowed() &&
                all.any { it.pkg == r.pkg && it.bucket == r.bucket(now) &&
                    r.quota(it) != null && r.cooldownLeft(it, now.ms()) == 0L }
        }.map { it.pkg }.toSet()
    }

    internal suspend fun save(rule: AppLimit) = db.withTransaction {
        require(rule.category.isNotBlank() && rule.openings in 1..999 && rule.minutes in 1..1440 &&
            rule.daily in 1..1440 && rule.cooldown in 0..1440 && rule.warning in 0..3600 &&
            rule.start in 0..1439 && rule.end in 0..1439 && rule.reset in 0..1439 &&
            rule.weekdays in 1..127)
        dao.save(if (rule.category.trim().equals("Essential", ignoreCase = true))
            rule.copy(category = "Essential", enabled = false, focusBlock = false) else rule)
        LimitMilestone.clear(context, rule.pkg)
        LimitService.lastCheck.value = null
    }

    suspend fun categorize(pkg: String, category: String) = db.withTransaction {
        save((dao.rule(pkg) ?: AppLimit(pkg)).copy(category = category.trim()))
    }

    suspend fun setFocusBlock(pkg: String, on: Boolean) = db.withTransaction {
        val r = dao.rule(pkg) ?: AppLimit(pkg)
        save(r.copy(focusBlock = on, enabled = r.enabled && (on || r.mode != Mode.FOCUS)))
    }

    private val pm get() = context.packageManager

    @Suppress("DEPRECATION")
    private fun resolve(intent: Intent) = if (Build.VERSION.SDK_INT >= 33) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else pm.queryIntentActivities(intent, 0)

    private fun protectedApps(): Set<String> = buildSet {
        add(context.packageName)
        add("android")
        listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),
            Intent(Settings.ACTION_SETTINGS),
            Intent("android.intent.action.MANAGE_PERMISSIONS")
        ).forEach { intent -> resolve(intent).mapTo(this) { it.activityInfo.packageName } }
        // Some vendor builds deny reading one of these settings. Scoped intent queries
        // still identify dialers and IMEs independently of their current default role.
        runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }
            .getOrNull()?.let { add(it) }
        addAll(keyboards())
    }

    private fun keyboard() = runCatching {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.let(ComponentName::unflattenFromString)?.packageName
    }.getOrNull()

    @Suppress("DEPRECATION")
    internal fun keyboards(): Set<String> {
        val manager = context.getSystemService(InputMethodManager::class.java)
        val enabled = runCatching {
            manager?.enabledInputMethodList?.mapTo(mutableSetOf()) { it.packageName }
        }.getOrNull()
        return protectedInputPackages(keyboard(), enabled) {
            buildSet {
                runCatching { manager?.inputMethodList }.getOrNull()?.mapTo(this) { it.packageName }
                runCatching { pm.queryIntentServices(Intent("android.view.InputMethod"), 0) }
                    .getOrNull()?.mapTo(this) { it.serviceInfo.packageName }
            }
        }
    }

    private fun safeName(pkg: String) = listOf(
        "permissioncontroller", "packageinstaller", "systemui", ".settings", ".dialer",
        ".emergency", ".telecom", ".phone", ".incallui", ".contacts", ".sos", ".launcher",
        ".keyguard", ".securitycenter", ".safetyhub", ".safetycenter", ".personalsafety",
        ".cellbroadcast", ".emergencyinfo", "setupwizard", ".inputmethod"
    ).none { pkg.contains(it, ignoreCase = true) }

    private fun launcherApps() = resolve(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))

    suspend fun refresh(force: Boolean = false) = withContext(Dispatchers.IO) {
        usageAvailable.value = runCatching { context.usageGranted() }.getOrDefault(false)
        inventoryLock.withLock {
            val tick = android.os.SystemClock.elapsedRealtime()
            if (!force && loadedAt?.let { tick - it in 0L until 30_000L } == true) return@withLock
            refreshInventory()
            loadedAt = tick
        }
    }

    private suspend fun refreshInventory() {
        val job = kotlinx.coroutines.currentCoroutineContext()
        val excluded = protectedApps()
        available.value = launcherApps().asSequence()
            .filter { it.activityInfo.enabled && it.activityInfo.exported &&
                it.activityInfo.applicationInfo.uid >= android.os.Process.FIRST_APPLICATION_UID }
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName !in excluded && safeName(it.activityInfo.packageName) }
            .map {
                job.ensureActive()
                val pkg = it.activityInfo.packageName
                InstalledApp(pkg, runCatching { it.loadLabel(pm).toString() }.getOrDefault(pkg))
            }.sortedBy { it.label.lowercase() }.toList()
        if (icons.size() > 0) {
            val installed = available.value.mapTo(hashSetOf()) { it.pkg }
            icons.snapshot().keys.filterNot(installed::contains).forEach { icons.remove(it) }
        }
    }

    // Re-check protected roles at every admission and immediately before the Home action.
    internal suspend fun canRestrict(pkg: String) = withContext(Dispatchers.IO) {
        runCatching {
            if (!safeName(pkg) || pkg in protectedApps()) return@runCatching false
            // Use the same visibility query as the app picker. Some launch aliases are
            // absent from an intent narrowed with setPackage on vendor Android builds.
            launcherApps().any { it.activityInfo.packageName == pkg && it.activityInfo.enabled &&
                it.activityInfo.exported &&
                it.activityInfo.applicationInfo.uid >= android.os.Process.FIRST_APPLICATION_UID }
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    internal suspend fun evidence(previous: String?, since: Long, allowReturn: Boolean,
        recoveringVisit: Boolean = false) =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!context.usageGranted()) return@runCatching null
                val now = System.currentTimeMillis()
                val start = maxOf(now - (if (recoveringVisit) 86_400_000L else 65_000L), since)
                if (start >= now) return@runCatching null
                val stream = context.getSystemService(UsageStatsManager::class.java)
                    ?.windowEvents(start, now, history = false, allowReturn = allowReturn) ?: return@runCatching null
                val latest = ForegroundEvidence(previous, since, allowReturn)
                val event = UsageEvents.Event()
                while (stream.hasNextEvent() && stream.getNextEvent(event)) {
                    if (event.eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE ||
                        event.eventType == UsageEvents.Event.KEYGUARD_SHOWN) {
                        latest.locked(event.timeStamp)
                        continue
                    }
                    val pkg = event.packageName ?: continue
                    when (event.eventType) {
                        UsageEvents.Event.ACTIVITY_RESUMED -> latest.resumed(pkg, event.timeStamp)
                        UsageEvents.Event.ACTIVITY_PAUSED -> latest.paused(pkg, event.timeStamp)
                        UsageEvents.Event.USER_INTERACTION -> latest.interacted(pkg, event.timeStamp)
                    }
                }
                latest.latest
            }.getOrNull()
        }

    suspend fun icon(pkg: String): ImageBitmap? = icons.get(pkg) ?: withContext(Dispatchers.IO) {
        runCatching { pm.getApplicationIcon(pkg).toBitmap(108,108).asImageBitmap() }
            .getOrNull()?.also { icons.put(pkg, it) }
    }

    internal suspend fun label(pkg: String) = withContext(Dispatchers.IO) {
        apps.value.firstOrNull { it.pkg == pkg }?.label ?: runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }
}
