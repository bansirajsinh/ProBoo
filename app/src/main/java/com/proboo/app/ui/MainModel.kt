package com.proboo.app.ui

import android.app.*
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.*
import com.proboo.app.data.*
import com.proboo.app.domain.*
import com.proboo.app.focus.*
import com.proboo.app.limits.*
import com.proboo.app.tasks.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.*
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val Context.settings by preferencesDataStore("preferences")
data class Profile(val name: String = "", val goal: Int = 240, val focus: Int = 60,
                   val ready: Boolean = false,
                   val role:String="",val place:String="",val mission:String="")
data class Access(val usage: Boolean, val alerts: Boolean, val alarms: Boolean, val full: Boolean)
fun Context.permissions(): Access {
    val notifications = getSystemService(NotificationManager::class.java)
    return Access(usageGranted(), notifications.areNotificationsEnabled(),
        Build.VERSION.SDK_INT < 31 || getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
        Build.VERSION.SDK_INT < 34 || notifications.canUseFullScreenIntent())
}

data class Facts(
    val usage: List<DailyUsage>,
    val sessions: List<FocusSession>,
    val tasks: List<TaskStat>,
    val rules: List<AppLimit>,
    val blocks: List<BlockedAttempt>
) {
    val category = rules.associate { it.pkg to it.category }
    val byDay = usage.groupBy { LocalDate.parse(it.day) }
    val work = sessions.filter { it.kind != "Break" && it.status == "DONE" }
    val activity = (tasks.mapNotNull { it.completed?.date() } + work.map { (it.finished ?: it.started).date() }).toSet()
    fun scoreFor(day: LocalDate, profile: Profile, tracking: Boolean): Score {
        val planned = tasks.filter { it.due.date() == day }
        return score(planned.count { it.completed != null }, planned.size,
            work.filter { (it.finished ?: it.started).date() == day }.sumOf { it.elapsed }, profile.focus * 60000L,
            byDay[day]?.sumOf { it.ms }, profile.goal * 60000L,
            if (tracking && rules.any { it.enabled }) blocks.count { it.at.date() == day } else null,
            streaks(activity, day).first)
    }
}

@HiltViewModel
class MainModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    val history: History,
    val tasks: TaskRepository,
    val limits: LimitRepository,
    val focus: FocusRepository,
    val database: ProDatabase
) : ViewModel() {
    val message = MutableStateFlow<String?>(null)
    val access = MutableStateFlow(context.permissions())
    val profile = context.settings.data.map {
        Profile(it[stringPreferencesKey("name")].orEmpty(), it[intPreferencesKey("goal")] ?: 240,
            it[intPreferencesKey("focus")] ?: 60,
            it[booleanPreferencesKey("ready")] ?: false,
            it[stringPreferencesKey("role")].orEmpty(),it[stringPreferencesKey("place")].orEmpty(),
            it[stringPreferencesKey("mission")].orEmpty())
    }.catch { message.value = "Could not read preferences. Check storage and restart."; emit(Profile()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val facts = combine(history.daily, focus.sessions, tasks.stats, limits.rules, limits.blocks, ::Facts)
        .flowOn(Dispatchers.Default).catch {
            message.value = "History unavailable. Check free space and reopen ProBoo."
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val today = limits.clock.map { it.toLocalDate() }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LocalDate.now())

    private suspend fun attempt(action: suspend () -> Unit): Boolean = try {
        action()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        message.value = "Couldn't finish. Check access and storage, then try again."
        false
    }

    fun runAction(action: suspend () -> Unit) = viewModelScope.launch { attempt(action) }
    fun save(p: Profile,confirmation:String?=null) = runAction {
        context.settings.edit {
            it[stringPreferencesKey("name")] = p.name.trim()
            it[stringPreferencesKey("role")] = p.role
            it[stringPreferencesKey("place")] = p.place
            it[stringPreferencesKey("mission")] = p.mission
            it[intPreferencesKey("goal")] = p.goal.coerceIn(1,1440)
            it[intPreferencesKey("focus")] = p.focus.coerceIn(1,1440)
            it.remove(stringPreferencesKey("theme"))
            it[booleanPreferencesKey("ready")] = p.ready
        }
        message.value=confirmation
    }

    private val maintenance = Mutex()
    private var previous: RefreshStamp? = null
    private var dashboard: Job? = null

    fun refresh() {
        val current = context.permissions()
        access.value = current
        // Restore reminders independently of the visible screen. Avoid overlapping
        // reschedules on rapid app switches, but always handle access or clock changes.
        runAction {
            maintenance.withLock {
                val zone = ZoneId.systemDefault()
                val stamp = RefreshStamp(android.os.SystemClock.elapsedRealtime(), System.currentTimeMillis(),
                    LocalDate.now(zone), zone, current)
                if (!stamp.needsRestore(previous)) return@withLock
                val quotes = attempt { DailyMotivation.ensureDefault(context) }
                val alarms = attempt { tasks.restore() }
                val habits = attempt { HabitCoordinator(database, tasks).refresh() }
                if (quotes && alarms && habits) previous = stamp
            }
        }
        // Let the cached dashboard appear first. Inventory and analytics are
        // optional while hidden and should not compete with the next foreground app.
        dashboard?.cancel()
        dashboard = viewModelScope.launch {
            delay(350L)
            attempt { limits.refresh() }
            if (current.usage) attempt { history.refresh(reuseRecent = true) }
        }
    }

    fun pauseDashboard() {
        dashboard?.cancel()
        dashboard = null
        limits.trimIcons()
    }

    fun erase() = runAction {
        tasks.cancelAll()
        focus.cancelAll()
        if (!context.getSystemService(ActivityManager::class.java).clearApplicationUserData()) {
            message.value = "Open Android app info, then Storage and Clear storage."
        }
    }

    fun export(uri: Uri, rows: List<DailyUsage>) = runAction {
        withContext(Dispatchers.IO) {
            checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use { writer ->
                writer.write("date,package,foreground_ms,openings,longest_session_ms\n")
                rows.forEach { writer.write(listOf(it.day,it.pkg,it.ms,it.opens,it.longest).joinToString(",")+"\n") }
            }
        }
        message.value = "Saved ${rows.size} app and day records"
    }
}
