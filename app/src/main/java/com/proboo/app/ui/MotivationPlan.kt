package com.proboo.app.ui

import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

/** The same line appears in today's dashboard and its optional notification. */
internal object MotivationPlan {
    internal val lines = listOf(
        "Before you unlock your phone, name the one thing you came to do.",
        "A limit is a promise to your future self. Keep the next one.",
        "Put your phone out of reach and finish one small task.",
        "Take a breath before the next swipe. You can stop right here.",
        "Choose the last thing you’ll read before you open the feed.",
        "Protect ten minutes for the work you keep postponing.",
        "When a timer ends, stand up before deciding what comes next.",
        "Leave your next break empty. Let your eyes rest for a minute.",
        "Give the first five minutes of a hard task your full attention.",
        "Put the phone face down for one conversation today.",
        "Missed your goal yesterday? Start again with the next unlock.",
        "A shorter visit still counts. Close the app when you have what you need.",
        "Choose one screen-free moment you want to remember today.",
        "Close the feed. Write down the next step while it’s still clear.",
        "Give your evening a finish line. Choose when the phone goes away.",
        "Open your task list before opening a social app.",
        "Make the easy choice useful. Leave your book where your phone usually sits.",
        "One deliberate pause is enough to change the next hour.",
        "Protect the start of your day. Do one thing before checking the feed.",
        "Decide what a good break looks like before you take it.",
        "Keep one tab open and one task in front of you.",
        "Finish the paragraph before you check the notification.",
        "When you feel the urge to scroll, take a short walk first.",
        "Set a stopping point before pressing play.",
        "End the session when the work is done. The remaining time is yours."
    )

    fun quote(day: LocalDate) = ReadingShelf.at(day.atTime(8,0).atZone(java.time.ZoneId.systemDefault())).display

    /** Years of full 24-hour days, assuming an unchanging daily average for 60 years. */
    fun years(totalMs: Long, days: Int): Double? {
        if (totalMs <= 0 || days <= 0) return null
        return 60.0 * (totalMs.toDouble() / days / 86_400_000.0).coerceAtMost(1.0)
    }
}

// Older builds removed the window key on opt-out. A pre-existing empty
// preferences file therefore means "off". Only new preferences default on.
internal fun initialMotivation(saved: String?, existing: Boolean): ReminderWindow? =
    if (saved == null && !existing) ReminderWindow.MORNING
    else ReminderWindow.entries.firstOrNull { it.name == saved }

internal enum class ReminderWindow(val title: String, val from: Int, val until: Int) {
    MORNING("Morning", 8, 12),
    AFTERNOON("Afternoon", 12, 17),
    EVENING("Evening", 17, 21);

    fun includes(now: ZonedDateTime) = now.hour >= from && now.hour < until

    fun delay(now: ZonedDateTime): Long {
        if (includes(now)) return 0L
        val next = if (now.hour < from) now.toLocalDate() else now.toLocalDate().plusDays(1)
        return Duration.between(now, next.atTime(from, 0).atZone(now.zone)).toMillis().coerceAtLeast(0)
    }
}
