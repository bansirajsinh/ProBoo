package com.proboo.app.widgets

import com.proboo.app.tasks.TaskStat
import com.proboo.app.domain.date
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal enum class WidgetKind(val title: String, val detail: String, val route: String) {
    NOTES("Notes", "Open a pinned or recent note. Tap + to write one for today.", "notes"),
    TASKS("Task checklist", "Check off pending tasks, starting with overdue items.", "tasks"),
    HABITS("Habit tracker", "Check in for today and see your progress.", "habits"),
    SCREEN("Screen time", "Compare today's use with your daily goal. Tap refresh for a new reading.", "analytics"),
    FOCUS("Focus timer", "Start a 25-minute session, pause or resume. Open Focus to review it.", "focus"),
    MONTH("Task calendar", "Violet marks notes. Tap a date to see tasks and notes, or a preview to open that day’s notes.", "tasks"),
    AGENDA("Today's agenda", "See scheduled habits and tasks together in time order.", "calendar"),
    QUOTE("Daily motivation", "A new reading at 8 AM and 8 PM. Tap to browse the library.", "readings"),
    SHORTCUTS("Quick shortcuts", "Open Focus, Daily planner or Tasks.", "home")
}

internal data class WidgetSize(val width: Int, val height: Int) {
    val compact get() = height < 152
    val expanded get() = height >= 224
    val rows get() = ((height - 80) / 48).coerceIn(1, 10)
    val month get() = width >= 204 && height >= 260
    val showTitle get() = width >= 180
}

internal fun calendarGrid(month: YearMonth, firstWeekday: Int): List<LocalDate> {
    val start = month.atDay(1)
    val before = Math.floorMod(start.dayOfWeek.value - firstWeekday, 7)
    val cells = ((before + month.lengthOfMonth() + 6) / 7) * 7
    return List(cells) { start.plusDays((it - before).toLong()) }
}

internal data class DayMark(val count: Int, val pending: Int)
internal fun taskMarks(tasks: List<TaskStat>, zone: ZoneId = ZoneId.systemDefault()) =
    tasks.groupBy { it.due.date(zone) }.mapValues { (_, items) ->
        DayMark(items.size, items.count { it.completed == null })
    }

internal fun widgetDay(value: String?): LocalDate? {
    if (value == null || !value.startsWith("tasks/")) return null
    return runCatching { LocalDate.parse(value.removePrefix("tasks/")) }.getOrNull()
        ?.takeIf { it.year in 1..9999 }
}

internal fun dayActionAllowed(day: String?, today: LocalDate) = day == today.toString()
