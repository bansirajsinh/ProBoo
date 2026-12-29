package com.proboo.app.limits

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class Mode(val title: String, val explanation: String) {
    COMBINED("Combined", "Use timed openings up to your daily minute cap. The earlier limit wins."),
    SESSION("Session", "Set the number and length of openings. Leaving early still uses one opening."),
    STRICT("Strict daily lock", "One visit reaching its timer locks the app until reset. No reward passes."),
    DURATION("Daily time", "Allow unlimited visits until the total time runs out."),
    SCHEDULE("Schedule", "Block during the chosen hours on selected days. Equal times mean all day."),
    FOCUS("Focus only", "Keep this app off limits during an active focus session.")
}

@Entity(tableName = "app_limits")
data class AppLimit(
    @PrimaryKey val pkg: String,
    val category: String = "Neutral",
    val enabled: Boolean = false,
    val mode: Mode = Mode.COMBINED,
    val openings: Int = 8,
    val minutes: Int = 5,
    val daily: Int = 40,
    val cooldown: Int = 0,
    val warning: Int = 30,
    val reset: Int = 0,
    val weekdays: Int = 127,
    val window: Boolean = false,
    val start: Int = 540,
    val end: Int = 1020,
    val rewards: Boolean = true,
    val strict: Boolean = false,
    val focusBlock: Boolean = false,
    @ColumnInfo(defaultValue = "1") val continuous: Boolean = true,
    @ColumnInfo(defaultValue = "0") val freeHours: Boolean = false
) : java.io.Serializable {
    fun blockAllDay() = if (category.equals("Essential", ignoreCase = true)) this
        else copy(enabled = true, mode = Mode.SCHEDULE, weekdays = 127,
            start = 0, end = 0, window = false, freeHours = false, rewards = false, strict = false)
    fun nudgeOnly() = !enabled && category in setOf("Distracting", "Social Media", "Entertainment")
    fun counts() = mode in listOf(Mode.COMBINED, Mode.STRICT, Mode.SESSION)
    fun timed() = counts() || mode == Mode.DURATION
    fun totals() = mode == Mode.DURATION || mode == Mode.COMBINED
    fun canContinue() = (mode == Mode.COMBINED || mode == Mode.SESSION) && !strict && cooldown == 0
    fun continues() = continuous && canContinue()
    val openingMs get() = minutes * 60_000L
    fun bonusAllowed() = rewards && !strict && mode != Mode.STRICT
    fun restrictedDay(now: ZonedDateTime) = weekdays and (1 shl (now.dayOfWeek.value - 1)) != 0
    fun bucket(now: ZonedDateTime): String = (if (now < edge(now.toLocalDate(), reset, now.zone))
        now.toLocalDate().minusDays(1) else now.toLocalDate()).toString()

    fun nextReset(now: ZonedDateTime) = edge(LocalDate.parse(bucket(now)).plusDays(1), reset, now.zone)

    private fun edge(date: LocalDate, min: Int, zone: ZoneId) =
        date.atTime(LocalTime.ofSecondOfDay(min * 60L)).atZone(zone)

    fun nextBoundary(now: ZonedDateTime): ZonedDateTime {
        val date = now.toLocalDate()
        val candidates = mutableListOf(nextReset(now), date.plusDays(1).atStartOfDay(now.zone))
        if (window || freeHours || mode == Mode.SCHEDULE) {
            candidates += edge(date, start, now.zone)
            candidates += edge(date, end, now.zone)
            now.zone.rules.nextTransition(now.toInstant())?.instant?.atZone(now.zone)?.let { candidates += it }
        }
        return candidates.filter { it > now }.minOrNull() ?: now.plusHours(1)
    }

    private fun inHours(now: ZonedDateTime): Boolean {
        val minute = now.hour * 60 + now.minute
        return if (start < end) minute in start until end else minute >= start || minute < end
    }

    // "Only allow" restricts the hours outside the window. "Free hours" exempts
    // the inside from timing. Either setting can be used without the other.
    fun outside(now: ZonedDateTime) = if (mode == Mode.SCHEDULE) inHours(now) else timed() && window && !inHours(now)
    fun freeNow(now: ZonedDateTime) =
        enabled && timed() && freeHours && restrictedDay(now) && inHours(now)

    fun meters(now: ZonedDateTime) = enabled && timed() && restrictedDay(now) &&
        !outside(now) && !freeNow(now)

    // The deadline callback may be late. Do not bill the part after free time
    // began, even if Android did not send another foreground change.
    internal fun beforeFreeTime(now: ZonedDateTime, elapsed: Long): Long {
        if (!freeNow(now)) return elapsed
        val began = if (now.hour * 60 + now.minute < start || start == end)
            now.toLocalDate().atStartOfDay(now.zone) else edge(now.toLocalDate(), start, now.zone)
        return elapsed - (now.ms() - began.ms()).coerceAtLeast(0L)
    }

    fun guard(now: ZonedDateTime, focusing: Boolean): String? = when {
        category == "Essential" -> null
        focusing && (focusBlock || (enabled && mode == Mode.FOCUS)) -> "Focus is active"
        enabled && restrictedDay(now) && outside(now) ->
            if (mode == Mode.SCHEDULE) "Scheduled block" else "Outside allowed hours"
        else -> null
    }

    // Admission uses settled totals. A live visit keeps its original budget even
    // when its reserved opening makes the next visit ineligible.
    fun quota(today: Totals): String? = when {
        (mode == Mode.STRICT || strict) && today.locked -> "Locked until reset"
        counts() && today.opens >= openings -> "All $openings openings used"
        totals() && today.used >= daily * 60_000L -> "Daily time used"
        else -> null
    }

    fun allowance(today: Totals, bonus: Boolean): Long {
        if (bonus) return 300_000L
        val visit = when {
            continues() -> (openings - today.opens).coerceAtLeast(0) * openingMs
            counts() -> openingMs
            else -> Long.MAX_VALUE
        }
        val day = if (totals()) (daily * 60_000L - today.used).coerceAtLeast(0) else Long.MAX_VALUE
        return minOf(visit, day)
    }

    fun cooldownLeft(today: Totals, now: Long) =
        if (today.last == 0L) 0L else (today.last + cooldown * 60_000L - now).coerceIn(0, cooldown * 60_000L)

    /** Same wording and reset-day ledger for the card, progress and last check.
     * The unused part of the current opening is only available before leaving. */
    internal fun balance(today: Totals): LimitBalance {
        val reason = quota(today)
        val next = if (reason == null) allowance(today, false) else 0L
        val count = if (counts()) "${today.opens}/$openings openings used" else "${span(today.used)} used"
        val nextLabel = if (mode == Mode.DURATION) "${span(next)} left" else "Next visit ${span(next)}"
        return LimitBalance(reason, next, "$count · $nextLabel")
    }

    internal fun progressFraction(stats: Totals): Float {
        if (quota(stats) != null) return 1f
        val byCount = if (counts()) stats.opens.toFloat() / openings else 0f
        val byTime = if (totals()) stats.used.toFloat() / (daily * 60_000L) else 0f
        return maxOf(byCount, byTime).coerceIn(0f, 1f)
    }
}

internal data class LimitBalance(val reason: String?, val next: Long, val text: String)

@Entity(
    tableName = "app_sessions",
    foreignKeys = [ForeignKey(entity = AppLimit::class, parentColumns = ["pkg"], childColumns = ["pkg"],
        onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["pkg", "bucket"]), Index("ended")]
)
data class AppSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pkg: String,
    val bucket: String,
    val started: Long,
    val elapsedStart: Long,
    val boot: Int,
    val budget: Long,
    val bonus: Boolean,
    val duration: Long = 0,
    val ended: Long? = null,
    val locked: Boolean = false,
    @ColumnInfo(defaultValue = "1") val chargedOpenings: Int = 1
) {
    fun measured(elapsed: Long) = maxOf(duration, elapsed - elapsedStart).coerceIn(0, budget)

    // One monotonic anchor covers the entire uninterrupted visit. A late tick can
    // cross several openings, but never extends the end or starts an extra one.
    fun progress(rule: AppLimit, elapsed: Long): VisitProgress {
        val spent = measured(elapsed)
        val remaining = budget - spent
        val rolling = !bonus && rule.continues()
        val index = if (rolling) (spent.coerceAtMost((budget - 1).coerceAtLeast(0)) / rule.openingMs).toInt() else 0
        val charged = maxOf(chargedOpenings, index + 1)
        val next = if (rolling) minOf(remaining, charged * rule.openingMs - spent) else remaining
        return VisitProgress(spent, remaining, charged, next, remaining > 0 && charged > chargedOpenings)
    }

    fun finished(rule: AppLimit, wall: Long, elapsed: Long): AppSession {
        val spent = measured(if (rule.freeHours) rule.beforeFreeTime(local(wall), elapsed) else elapsed)
        // Leaving exactly on a boundary does not start another opening.
        val charged = if (bonus || !rule.continues()) 1 else
            ((spent - 1).coerceAtLeast(0) / rule.openingMs).toInt() + 1
        return copy(duration = spent, ended = wall, chargedOpenings = maxOf(chargedOpenings, charged),
            locked = !bonus && (rule.mode == Mode.STRICT || rule.strict) && spent >= budget)
    }
}

data class VisitProgress(
    val spent: Long, val remaining: Long, val charged: Int, val nextBoundary: Long, val crossed: Boolean
)

@Entity(tableName = "blocked_attempts", indices = [Index("at"), Index("pkg")])
data class BlockedAttempt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val pkg: String, val at: Long, val reason: String
)

data class Totals(
    val pkg: String = "",
    val bucket: String = "",
    val opens: Int = 0,
    val used: Long = 0,
    val locked: Boolean = false,
    val last: Long = 0
)

internal fun local(wall: Long) = Instant.ofEpochMilli(wall).atZone(ZoneId.systemDefault())
internal fun ZonedDateTime.ms() = toInstant().toEpochMilli()

/** Input reducer. A second visit to A after A → B → A receives its own serial, so an
 * asynchronous decision for the first A can never send the second A Home. */
internal class Windows {
    var top: String? = null
        private set
    var serial = 0L
        private set
    var interrupted = false
        private set

    fun enter(pkg: String?): Boolean {
        if (top == pkg && !interrupted) return false
        top = pkg
        interrupted = false
        serial++
        return true
    }

    fun interrupt(): Boolean {
        if (interrupted || top == null) return false
        interrupted = true
        serial++
        return true
    }

    fun owns(pkg: String, id: Long) = !interrupted && top == pkg && serial == id

    // Some apps finish the launch activity before the replacement window is
    // attached. Ignore only a direct return from the launcher to that same app.
    fun briefLauncherReturn(previous: String, launcherSerial: Long, gap: Long) =
        gap in 0..750L && owns(previous, launcherSerial + 1)

    /** Home may succeed without a launcher transition. Clear the old identity immediately
     * so the very next opening can never inherit a permanent rejection exemption. */
    fun returnedHome(pkg: String, id: Long): Boolean {
        if (!owns(pkg, id)) return false
        return enter(null)
    }
}

internal data class Observation(val pkg: String?, val at: Long)

internal fun needsHomeRetry(blocked: String, requestedAt: Long, evidence: Observation?) =
    evidence != null && evidence.pkg == blocked && evidence.at > requestedAt

/** Only newer switch evidence may supersede a window. A pause of the old app often
 * arrives after the next activity has resumed, especially in multi-window mode. */
internal class ForegroundEvidence(
    private val previous: String?,
    private val since: Long,
    private val allowReturn: Boolean
) {
    var latest: Observation? = null
        private set
    private var current = previous

    fun locked(at: Long) {
        if (at <= since || at < (latest?.at ?: 0L)) return
        latest = Observation(null, at)
        current = null
    }

    fun resumed(pkg: String, at: Long) {
        if (pkg.isBlank() || at <= since || at < (latest?.at ?: 0L)) return
        latest = Observation(pkg, at)
        current = pkg
    }

    fun paused(pkg: String, at: Long) {
        if (pkg != current || at <= since || at < (latest?.at ?: 0L)) return
        latest = Observation(null, at)
        current = null
    }

    fun interacted(pkg: String, at: Long) {
        // A user interaction alone cannot be used to open another application.
        if (allowReturn && pkg == previous && current == pkg && latest == null) resumed(pkg, at)
    }
}
