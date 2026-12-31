package com.proboo.app.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room.InvalidationTracker
import com.proboo.app.ProBoo
import com.proboo.app.data.*
import com.proboo.app.ui.settings
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntry : HabitEntry {
    fun history(): History
}

internal val WidgetKind.provider: Class<out AppWidgetProvider> get() = when (this) {
    WidgetKind.NOTES -> NoteWidget::class.java
    WidgetKind.TASKS -> TaskWidget::class.java
    WidgetKind.HABITS -> HabitWidget::class.java
    WidgetKind.FOCUS -> FocusWidget::class.java
    WidgetKind.SCREEN -> ScreenWidget::class.java
    WidgetKind.MONTH -> MonthWidget::class.java
    WidgetKind.AGENDA -> AgendaWidget::class.java
    WidgetKind.QUOTE -> QuoteWidget::class.java
    WidgetKind.SHORTCUTS -> ProBooWidget::class.java
}

abstract class GlassProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetUpdates.receive(context, goAsync(), ids, readUsage = this is ScreenWidget)
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        WidgetUpdates.receive(context, goAsync(), intArrayOf(id))
    }
    override fun onDeleted(context: Context, ids: IntArray) {
        val editor = context.getSharedPreferences("widget_months", Context.MODE_PRIVATE).edit()
        ids.forEach { editor.remove(it.toString()) }
        editor.apply()
        WidgetUpdates.attach(context.applicationContext)
    }
}
class NoteWidget : GlassProvider()
class TaskWidget : GlassProvider()
class HabitWidget : GlassProvider()
class FocusWidget : GlassProvider()
class ScreenWidget : GlassProvider()
class MonthWidget : GlassProvider()
class AgendaWidget : GlassProvider()
class QuoteWidget : GlassProvider()

class WidgetAction : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val parts = intent.data?.pathSegments ?: return
        WidgetUpdates.receive(context, goAsync(), null, parts, parts.firstOrNull() == "refresh")
    }
}

internal object WidgetUpdates {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Mutex()
    @Volatile private var listener: InvalidationTracker.Observer? = null
    private var queued: Job? = null
    private fun entry(c: Context) = EntryPointAccessors.fromApplication(c, WidgetEntry::class.java)
    private fun installed(c: Context): Map<WidgetKind, IntArray> {
        val host = AppWidgetManager.getInstance(c)
        return WidgetKind.entries.filter { it != WidgetKind.SHORTCUTS }
            .associateWith { host.getAppWidgetIds(ComponentName(c, it.provider)) }
            .filterValues { it.isNotEmpty() }
    }

    fun attach(context: Context) {
        val c = context.applicationContext
        scope.launch { runCatching { gate.withLock { observe(c, installed(c).isNotEmpty()) } } }
    }

    private fun observe(c: Context, enabled: Boolean) {
        if (!enabled) {
            listener?.let { entry(c).database().invalidationTracker.removeObserver(it) }
            listener = null
        } else if (listener == null) {
            val watcher = object : InvalidationTracker.Observer("notes", "task_occurrences", "checkins", "habits",
                "habit_plans", "habit_alerts", "focus_sessions", "SyncMark") {
                override fun onInvalidated(tables: Set<String>) { notifyChanged(c) }
            }
            entry(c).database().invalidationTracker.addObserver(watcher)
            listener = watcher
        }
    }

    @Synchronized fun notifyChanged(context: Context) {
        if (listener == null || queued?.isActive == true) return
        val c = context.applicationContext
        queued = scope.launch {
            delay(350)
            synchronized(this@WidgetUpdates) { queued = null }
            runCatching { update(c) }.onFailure { android.util.Log.w("ProBoo", "Widget refresh failed", it) }
        }
    }

    fun receive(context: Context, result: BroadcastReceiver.PendingResult?, ids: IntArray?,
                action: List<String> = emptyList(), readUsage: Boolean = false) {
        val c = context.applicationContext
        scope.launch {
            try {
                update(c, ids, action, readUsage)
            } catch (e: Exception) {
                android.util.Log.w("ProBoo", "Widget update unavailable", e)
            } finally { result?.finish() }
        }
    }

    internal suspend fun perform(c: Context, action: List<String>, today: LocalDate) {
        val app = entry(c)
        val db = app.database()
        val id = action.getOrNull(1)?.toLongOrNull() ?: return
        val stamp = action.getOrNull(2)
        val focus = (c.applicationContext as ProBoo).focus
        when (action.firstOrNull()) {
            "task" -> app.tasks().setDone(id, true, widgetDue = stamp?.toLongOrNull() ?: return)
            "habit" -> if (dayActionAllowed(stamp, today) && db.habits().exists(id)) {
                HabitCoordinator(db, app.tasks()).mark(id, today, true)
            }
            "start" -> if (db.focus().open() == null) focus.start("Work",25,"Focus",null,null,"",true)
            "pause", "resume" -> focus.pause(id, action.first() == "pause")
            "month", "today" -> {
                val prefs = c.getSharedPreferences("widget_months", Context.MODE_PRIVATE).edit()
                if (action.first() == "today") prefs.remove(id.toString())
                else prefs.putString(id.toString(), YearMonth.parse(stamp ?: return).toString())
                prefs.apply()
            }
        }
    }

    internal suspend fun update(c: Context, ids: IntArray? = null, action: List<String> = emptyList(),
                               readUsage: Boolean = false) = gate.withLock {
        val all = installed(c)
        observe(c, all.isNotEmpty())
        if (all.isEmpty()) return@withLock
        val active = all.mapValues { (_, widgets) -> widgets.filter { ids == null || it in ids } }
            .filterValues { it.isNotEmpty() }
        if (active.isEmpty()) return@withLock
        if (WidgetKind.QUOTE in active && ids != null) com.proboo.app.ui.ReadingAlarm.arm(c)
        val app = entry(c)
        val db = app.database()
        val today = LocalDate.now()
        if (action.isNotEmpty()) perform(c, action, today)
        val screen = WidgetKind.SCREEN in active
        val access = screen && c.usageGranted()
        if (access && readUsage) withTimeoutOrNull(4500) { app.history().refresh(reuseRecent = true) }
        val snapshot = WidgetData(
            day = today,
            notes = if (WidgetKind.NOTES in active) db.notes().latest() else emptyList(),
            datedNotes = if (WidgetKind.MONTH in active) db.notes().calendar().first() else emptyList(),
            tasks = if (active.keys.any { it == WidgetKind.MONTH || it == WidgetKind.AGENDA || it == WidgetKind.TASKS })
                db.tasks().stats().first() else emptyList(),
            routine = if (WidgetKind.HABITS in active || WidgetKind.AGENDA in active)
                db.habits().routine().first() else Routine(),
            focus = if (WidgetKind.FOCUS in active) db.focus().open() else null,
            access = access,
            usage = if (access) db.usage().forDay(today.toString()).first().takeIf { it.isNotEmpty() }?.sumOf { it.ms } else null,
            goal = if (screen) (c.settings.data.first()[intPreferencesKey("goal")] ?: 240) * 60000L else 0L,
            updated = if (access) db.usage().mark()?.updated else null
        )
        val views = WidgetViews(c, snapshot)
        val host = AppWidgetManager.getInstance(c)
        val months = c.getSharedPreferences("widget_months", Context.MODE_PRIVATE)
        for ((kind, widgets) in active) for (id in widgets) {
            val month = months.getString(id.toString(), null)?.let { YearMonth.parse(it) } ?: YearMonth.from(today)
            val options = host.getAppWidgetOptions(id)
            fun build(size: WidgetSize) = views.render(kind, size, month, id)
            runCatching {
                host.updateAppWidget(id, responsive(options, ::build))
            }.onFailure { android.util.Log.w("ProBoo", "Could not draw $kind", it) }
        }
    }

    @Suppress("DEPRECATION")
    internal fun responsive(options: Bundle, render: (WidgetSize) -> RemoteViews): RemoteViews {
        if (Build.VERSION.SDK_INT >= 31) {
            val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                .orEmpty().filter { it.width > 0 && it.height > 0 }.distinct()
            if (sizes.size in 1..4) return RemoteViews(sizes.associateWith {
                render(WidgetSize(it.width.toInt(), it.height.toInt()))
            })
        }
        val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 200)
        val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 140)
        val wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
        val tall = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
        val portrait = render(WidgetSize(w, tall))
        return if (w == wide && h == tall) portrait else RemoteViews(render(WidgetSize(wide,h)), portrait)
    }
}
