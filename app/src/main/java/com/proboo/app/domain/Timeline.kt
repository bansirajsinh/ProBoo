package com.proboo.app.domain

import java.time.*

enum class Transition { RESUME, PAUSE, OFF, ON, RESET }
data class UsageChange(val time: Long, val type: Transition, val pkg: String = "")
data class Interval(val pkg: String, val start: Long, val end: Long)

/** One foreground owner. Stale pauses cannot close the newly resumed package. */
fun timeline(changes: Sequence<UsageChange>, until: Long): List<Interval> {
    val results = mutableListOf<Interval>()
    var owner = ""
    var start = 0L
    var unlocked = true
    var last = Long.MIN_VALUE
    var canMerge = false
    fun close(time: Long) {
        if (owner.isNotEmpty() && time > start) results.add(Interval(owner, start, time))
        owner = ""
    }
    for ((at, type, pkg) in changes) {
        if (at < last || at > until) continue
        last = at
        when (type) {
            Transition.OFF, Transition.RESET -> {
                close(at)
                unlocked = type == Transition.RESET
                canMerge = false
            }
            Transition.ON -> unlocked = true
            Transition.PAUSE -> if (owner == pkg) {
                close(at)
                canMerge = true
            }
            Transition.RESUME -> if (unlocked && owner != pkg) {
                close(at)
                val prior = results.lastOrNull()
                // Android emits a pause and resume during activity navigation.
                start = if (canMerge && prior?.pkg == pkg && at - prior.end <= 1_000L) {
                    results.removeAt(results.lastIndex).start
                } else at
                canMerge = false
                owner = pkg
            }
        }
    }
    close(until)
    return results
}

fun LocalDate.midnight(zone: ZoneId = ZoneId.systemDefault()): Long =
    atStartOfDay(zone).toInstant().toEpochMilli()

fun Long.date(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

data class Slice(val day: String, val hour: Int, val ms: Long, val opens: Int)
fun Interval.hours(zone: ZoneId): List<Slice> = buildList {
    var pos = start
    while (pos < end) {
        val time = Instant.ofEpochMilli(pos).atZone(zone)
        val next = minOf(end, time.withMinute(0).withSecond(0).withNano(0)
            .plusHours(1).toInstant().toEpochMilli().coerceAtLeast(pos + 1))
        add(Slice(time.toLocalDate().toString(), time.hour, next - pos, if (pos == start) 1 else 0))
        pos = next
    }
}

data class Score(val parts: List<Pair<String, Pair<Int, Double>>>) {
    val total = parts.sumOf { it.second.first }
    val value = if (total == 0) null else kotlin.math.round(
        parts.sumOf { it.second.first * it.second.second } * 100 / total
    ).toInt()
}

fun score(done: Int, planned: Int, work: Long, focusGoal: Long, use: Long?, screenGoal: Long,
          blocks: Int?, streak: Int): Score = Score(buildList {
    if (planned > 0) add("Tasks completed" to (30 to (done.toDouble() / planned).coerceIn(0.0, 1.0)))
    if (focusGoal > 0) add("Focus goal" to (25 to (work.toDouble() / focusGoal).coerceIn(0.0, 1.0)))
    if (use != null && screenGoal > 0) add("Screen budget" to (20 to
        (screenGoal.toDouble() / use.coerceAtLeast(1)).coerceIn(0.0, 1.0)))
    if (blocks != null) add("Limit adherence" to (15 to (1 - blocks / 5.0).coerceIn(0.0, 1.0)))
    add("Consistency" to (10 to (streak / 7.0).coerceIn(0.0, 1.0)))
})

fun streaks(days: Set<LocalDate>, today: LocalDate): Pair<Int, Int> {
    var last: LocalDate? = null
    var run = 0
    var best = 0
    days.filter { it <= today }.sorted().forEach {
        run = if (it.minusDays(1) == last) run + 1 else 1
        best = maxOf(run, best)
        last = it
    }
    return (if (last == today || last == today.minusDays(1)) run else 0) to best
}
