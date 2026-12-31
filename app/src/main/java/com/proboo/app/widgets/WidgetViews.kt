package com.proboo.app.widgets

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.proboo.app.R
import com.proboo.app.data.Routine
import com.proboo.app.data.NotePreview
import com.proboo.app.data.ToneSettings
import com.proboo.app.domain.date
import com.proboo.app.focus.FocusSession
import com.proboo.app.tasks.TaskStat
import com.proboo.app.ui.ReadingShelf
import com.proboo.app.ui.duration
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

internal data class WidgetData(
    val day: LocalDate = LocalDate.now(),
    val tasks: List<TaskStat> = emptyList(),
    val routine: Routine = Routine(),
    val focus: FocusSession? = null,
    val usage: Long? = null,
    val goal: Long = 240 * 60000L,
    val access: Boolean = false,
    val updated: Long? = null,
    val notes: List<NotePreview> = emptyList(),
    val datedNotes: List<NotePreview> = emptyList()
)

internal fun Context.widgetCommand(command: String, id: Long = 0, stamp: String = ""): PendingIntent {
    val intent = Intent(this, WidgetAction::class.java).apply {
        data = Uri.Builder().scheme("proboo").authority("widget").appendPath(command)
            .appendPath(id.toString()).appendPath(stamp).build()
    }
    return PendingIntent.getBroadcast(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

private fun RemoteViews.text(id: Int, label: String) = setTextViewText(id, label)
private fun RemoteViews.size(id: Int, sp: Int) = setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp.toFloat())
private fun RemoteViews.show(id: Int, shown: Boolean) = setViewVisibility(id, if (shown) View.VISIBLE else View.GONE)
private fun RemoteViews.click(id: Int, name: String, intent: PendingIntent) {
    setContentDescription(id, name)
    setOnClickPendingIntent(id, intent)
}

internal class WidgetViews(private val context: Context, private val data: WidgetData) {
    private val today = data.day
    private val zone = ZoneId.systemDefault()
    private val locale = Locale.getDefault()
    private val short = DateTimeFormatter.ofPattern("MMM d", locale)
    private val noteDays by lazy { data.datedNotes.groupingBy {it.day}.eachCount() }
    private val marks by lazy { taskMarks(data.tasks, zone) }
    private fun view(layout: Int) = RemoteViews(context.packageName, layout)
    private fun time(ms: Long): String {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return ToneSettings.time(context, t.hour * 60 + t.minute)
    }

    fun render(kind: WidgetKind, size: WidgetSize, month: YearMonth = YearMonth.from(today), widgetId: Int = 0): RemoteViews {
        val root = view(R.layout.widget_shell)
        val page = when (kind) {
            WidgetKind.SCREEN -> if (data.access) "analytics" else "access"
            WidgetKind.MONTH -> "tasks/$today"
            else -> kind.route
        }
        root.setOnClickPendingIntent(R.id.widget_root, context.shortcut(page))
        root.text(R.id.widget_head, if (size.showTitle) kind.title else when (kind) {
            WidgetKind.MONTH -> "Calendar"
            WidgetKind.TASKS -> "Tasks"
            WidgetKind.HABITS -> "Habits"
            WidgetKind.FOCUS -> "Focus"
            WidgetKind.QUOTE -> "Daily"
            WidgetKind.AGENDA -> "Agenda"
            WidgetKind.SCREEN -> "Screen"
            WidgetKind.NOTES -> "Notes"
            WidgetKind.SHORTCUTS -> "Shortcuts"
        })
        root.size(R.id.widget_head, if (size.showTitle) 15 else 12)
        root.text(R.id.widget_tool, "↻")
        root.click(R.id.widget_tool, "Refresh ${kind.title}", context.widgetCommand("refresh"))
        root.show(R.id.widget_foot, !size.compact)
        root.removeAllViews(R.id.widget_body)
        when (kind) {
            WidgetKind.NOTES -> notes(root,size)
            WidgetKind.MONTH -> month(root, size, month, widgetId)
            WidgetKind.QUOTE, WidgetKind.FOCUS, WidgetKind.SCREEN -> metric(root, size, kind)
            else -> rows(root, size, kind)
        }
        return root
    }

    private fun notes(root: RemoteViews, size: WidgetSize) {
        val create=context.shortcut("notes/new/$today")
        root.text(R.id.widget_tool,"+")
        root.click(R.id.widget_tool,"Write a note for today",create)
        root.text(R.id.widget_foot,"All notes  ›")
        root.click(R.id.widget_foot,"View all notes",context.shortcut("notes"))
        val shown=data.notes.take(size.rows)
        if (shown.isEmpty()) {
            val line=view(R.layout.widget_line)
            line.text(R.id.line_action,"✎")
            line.text(R.id.line_text,"Write a note")
            line.setOnClickPendingIntent(R.id.line_action,create)
            line.setOnClickPendingIntent(R.id.line_text,create)
            root.addView(R.id.widget_body,line)
        }
        for (note in shown) {
            val line=view(R.layout.widget_line)
            val open=context.shortcut("notes/id/${note.id}")
            line.text(R.id.line_action,if(note.pinned) "★" else "✎")
            line.text(R.id.line_text,note.label)
            line.text(R.id.line_time,note.day?.let {LocalDate.parse(it).format(short)} ?: "")
            line.show(R.id.line_time,size.width>=210)
            line.setOnClickPendingIntent(R.id.line_action,open)
            line.click(R.id.line_text,"Open ${note.label}",open)
            line.setOnClickPendingIntent(R.id.line_time,open)
            root.addView(R.id.widget_body,line)
        }
    }

    private data class Line(val name: String, val detail: String, val order: Long, val done: Boolean,
                            val page: String, val action: PendingIntent)

    private fun rows(root: RemoteViews, size: WidgetSize, kind: WidgetKind) {
        val entries = mutableListOf<Line>()
        val routine = data.routine
        if (kind != WidgetKind.HABITS) for (t in data.tasks) {
            val day = t.due.date(zone)
            if (kind == WidgetKind.AGENDA && day != today) continue
            if (kind == WidgetKind.TASKS && t.completed != null && day != today) continue
            entries += Line(t.title, if (day == today) time(t.due) else day.format(short), t.due,
                t.completed != null, "tasks/$day", context.widgetCommand("task", t.id, t.due.toString()))
        }
        if (kind != WidgetKind.TASKS) for (h in routine.habits) {
            val m = routine.minute(h.id, today)
            if (kind == WidgetKind.AGENDA && m == null) continue
            val at = m?.let { today.atStartOfDay().plusMinutes(it.toLong()).atZone(zone).toInstant().toEpochMilli() }
            entries += Line(h.name, m?.let { ToneSettings.time(context, it) } ?: h.period,
                at ?: Long.MAX_VALUE, routine.checked(h.id, today), "habits",
                context.widgetCommand("habit", h.id, today.toString()))
        }
        entries.sortWith(compareBy({ it.done }, { it.order }))
        val pending = entries.count { !it.done }
        val footer = when (kind) {
            WidgetKind.TASKS -> "$pending pending"
            else -> "${entries.size - pending} of ${entries.size} done"
        }
        root.text(R.id.widget_foot, "$footer  ·  ${today.format(short)}")
        if (kind == WidgetKind.TASKS || kind == WidgetKind.HABITS) {
            val task = kind == WidgetKind.TASKS
            root.text(R.id.widget_tool, "+")
            root.click(R.id.widget_tool, if (task) "Add task" else "Manage habits",
                context.shortcut(if (task) "add" else "habits"))
        }
        if (entries.isEmpty()) {
            val line = view(R.layout.widget_line)
            line.text(R.id.line_action, "+")
            line.text(R.id.line_text, when (kind) {
                WidgetKind.HABITS -> "Choose a habit"
                WidgetKind.TASKS -> "Add a task"
                else -> "Plan today"
            })
            val emptyAction = context.shortcut(when (kind) {
                WidgetKind.HABITS -> "library"
                WidgetKind.TASKS -> "add"
                else -> "tasks/$today"
            })
            line.setOnClickPendingIntent(R.id.line_action, emptyAction)
            line.setOnClickPendingIntent(R.id.line_text, emptyAction)
            root.addView(R.id.widget_body, line)
        }
        for (item in entries.take(size.rows)) {
            val line = view(R.layout.widget_line)
            line.text(R.id.line_action, if (item.done) "✓" else "○")
            line.click(R.id.line_action, if (item.done) "Completed ${item.name}" else "Complete ${item.name}",
                if (item.done) context.shortcut(item.page) else item.action)
            line.text(R.id.line_text, item.name)
            line.setTextColor(R.id.line_text, Color.parseColor(if (item.done) "#BCFFFFFF" else "#FFFFFF"))
            line.click(R.id.line_text, "${item.name}, ${item.detail}", context.shortcut(item.page))
            line.text(R.id.line_time, item.detail)
            line.show(R.id.line_time, size.width >= 216)
            root.addView(R.id.widget_body, line)
        }
    }

    private fun metric(root: RemoteViews, size: WidgetSize, kind: WidgetKind) {
        val tile = view(R.layout.widget_metric)
        val value = R.id.metric_value
        val button = R.id.metric_button
        val clock = R.id.metric_clock
        fun action(label: String, pending: PendingIntent) {
            if (size.height < 132) {
                // Leave the full body for the countdown on short launcher rows.
                root.text(R.id.widget_tool, when (label) {
                    "Pause" -> "Ⅱ"
                    "Review" -> "✓"
                    else -> "▶"
                })
                root.click(R.id.widget_tool, label, pending)
                tile.click(value, label, pending)
                tile.click(clock, label, pending)
            } else {
                tile.show(button, true)
                tile.text(button, label)
                tile.click(button, label, pending)
            }
        }
        val large = when {
            size.compact || !size.showTitle -> 19
            size.expanded -> 36
            else -> 26
        }
        tile.size(value, large)
        when (kind) {
            WidgetKind.SCREEN -> {
                val used = data.usage
                if (!data.access || used == null) {
                    tile.text(value, if (!data.access) "Connect usage access" else "No activity yet")
                    tile.size(value, 16)
                    root.text(R.id.widget_foot, if (!data.access) "Tap to set up" else "Tap ↻ to refresh")
                } else {
                    tile.text(value, duration(used))
                    tile.show(R.id.metric_bar, true)
                    tile.setProgressBar(R.id.metric_bar, 100, (used * 100 / data.goal.coerceAtLeast(1)).coerceIn(0,100).toInt(), false)
                    root.text(R.id.widget_foot, "Goal ${duration(data.goal)}" + (data.updated?.let { "  ·  ${time(it)}" } ?: ""))
                }
            }
            WidgetKind.FOCUS -> {
                val s = data.focus
                root.text(R.id.widget_foot, s?.objective ?: "25 min  ·  Work")
                if (s == null) {
                    tile.text(value, "25:00")
                    action("Start focus", context.widgetCommand("start"))
                } else if (s.status == "REVIEW") {
                    tile.text(value, "Finished")
                    tile.size(value, minOf(18, large))
                    action("Review", context.shortcut("focus"))
                } else {
                    val now = SystemClock.elapsedRealtime()
                    val amount = s.measured(now)
                    val countdown = s.target > 0
                    val ms = if (countdown) (s.target - amount).coerceAtLeast(0) else amount
                    if (s.status == "ACTIVE" && s.since != null) {
                        tile.show(value, false)
                        tile.show(clock, true)
                        tile.size(clock, large)
                        tile.setChronometerCountDown(clock, countdown)
                        tile.setChronometer(clock, if (countdown) now + ms else now - ms, null, true)
                    } else {
                        tile.text(value, "%02d:%02d".format(ms / 60000, ms / 1000 % 60))
                    }
                    val paused = s.status == "PAUSED"
                    root.text(R.id.widget_head, when {
                        paused -> "Paused"
                        s.since == null -> "Waiting"
                        else -> s.kind
                    })
                    action(if (paused) "Resume" else "Pause", context.widgetCommand(if (paused) "resume" else "pause", s.id))
                }
            }
            else -> {
                val quote = ReadingShelf.at(ZonedDateTime.now())
                tile.text(value, quote.display)
                tile.setContentDescription(value, quote.display + " · " + quote.credit)
                tile.setInt(value, "setMaxLines", ((size.height - 58) / 19).coerceAtLeast(2))
                tile.size(value, if (size.expanded && size.width > 220) 19 else if (size.compact) 13 else 15)
                root.text(R.id.widget_foot, quote.credit)
            }
        }
        root.addView(R.id.widget_body, tile)
    }

    private fun month(root: RemoteViews, size: WidgetSize, month: YearMonth, widgetId: Int) {
        val first = WeekFields.of(locale).firstDayOfWeek
        val grid = if (size.month) calendarGrid(month, first.value) else {
            val start = today.minusDays(Math.floorMod(today.dayOfWeek.value - first.value, 7).toLong())
            List(7) { start.plusDays(it.toLong()) }
        }
        val label = if (size.month) month else YearMonth.from(today)
        root.text(R.id.widget_head, label.format(DateTimeFormatter.ofPattern(if (size.showTitle) "MMMM yyyy" else "MMM yy")))
        if (size.month) {
            root.text(R.id.widget_tool, "›")
            root.click(R.id.widget_tool, "Next month", context.widgetCommand("month", widgetId.toLong(), month.plusMonths(1).toString()))
            root.text(R.id.widget_head, "‹   ${label.format(DateTimeFormatter.ofPattern("MMM yyyy"))}")
            root.click(R.id.widget_head, "Previous month", context.widgetCommand("month", widgetId.toLong(), month.minusMonths(1).toString()))
            root.click(R.id.widget_foot, "Return to current month", context.widgetCommand("today", widgetId.toLong()))
        }
        val noteRows = when {
            size.month && size.height >= 414 -> 2
            size.month && size.height >= 318 -> 1
            !size.month && size.height >= 210 -> 1
            else -> 0
        }
        root.text(R.id.widget_foot, if (size.month) "Today  ·  Violet marks notes" else "Violet marks notes")
        val ids = intArrayOf(R.id.week_0,R.id.week_1,R.id.week_2,R.id.week_3,R.id.week_4,R.id.week_5,R.id.week_6)
        for (row in -1 until grid.size / 7) {
            val week = view(R.layout.widget_week)
            for (i in 0..6) {
                val cell = ids[i]
                if (row < 0) {
                    week.text(cell, first.plus(i.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale))
                    week.setTextColor(cell, Color.parseColor("#E1FFFFFF"))
                    week.size(cell, 11)
                    continue
                }
                val date = grid[row * 7 + i]
                val mark = marks[date]
                val noteCount = noteDays[date.toString()] ?: 0
                val outside = size.month && YearMonth.from(date) != month
                val bg = when {
                    date == today -> R.drawable.widget_today
                    noteCount>0 -> R.drawable.widget_note
                    else -> 0
                }
                week.setInt(cell, "setBackgroundResource", bg)
                // Mark a note independently of the day colour, including today and mixed dates.
                val marker = when {
                    noteCount == 0 && mark == null -> 0
                    noteCount == 0 && mark?.pending == 0 -> R.drawable.widget_done
                    noteCount == 0 -> R.drawable.widget_date
                    mark == null -> R.drawable.widget_note_only_mark
                    mark.pending > 0 -> R.drawable.widget_note_task_mark
                    else -> R.drawable.widget_note_complete_mark
                }
                week.setTextViewCompoundDrawables(cell, 0, 0, 0, marker)
                week.text(cell, date.dayOfMonth.toString())
                week.size(cell, if (size.width >= 295) 14 else if (size.width < 180) 10 else 12)
                week.setTextColor(cell, Color.parseColor(when {
                    date == today -> "#101010"
                    outside -> "#A6FFFFFF"
                    mark?.pending == 0 -> "#D6FFFFFF"
                    else -> "#FFFFFF"
                }))
                week.click(cell, "$date, ${mark?.count ?: 0} tasks, $noteCount notes", context.shortcut("tasks/$date"))
            }
            root.addView(R.id.widget_body, week)
        }
        if (noteRows == 0) return
        val dates = grid.filter { date -> (!size.month || YearMonth.from(date) == month) &&
            noteDays.containsKey(date.toString()) }.sortedBy { kotlin.math.abs(it.toEpochDay()-today.toEpochDay()) }
        for (date in dates.take(noteRows)) {
            val key = date.toString()
            val note = data.datedNotes.first { it.day == key }
            val count = noteDays.getValue(key)
            val strip = view(R.layout.widget_note_day)
            val more = if (count > 1) "  +${count-1}" else ""
            strip.text(R.id.note_stamp, date.format(short) + more)
            strip.text(R.id.note_subject, note.label.take(120))
            strip.click(R.id.note_summary, "Open $count notes for $date", context.shortcut("notes/day/$key"))
            root.addView(R.id.widget_body, strip)
        }
    }
}
