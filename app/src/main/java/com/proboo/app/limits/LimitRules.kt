package com.proboo.app.limits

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
    COMBINED("Combined", "Stop at the first limit reached. Each visit starts a fresh timer."),
    SESSION("Session", "Limit visits and minutes per visit. Leaving early still uses one opening."),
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
    val focusBlock: Boolean = false
) : java.io.Serializable {
    fun nudgeOnly() = !enabled && category in setOf("Distracting", "Social Media", "Entertainment")
    fun counts() = mode in listOf(Mode.COMBINED, Mode.STRICT, Mode.SESSION)
    fun timed() = counts() || mode == Mode.DURATION
    fun totals() = mode == Mode.DURATION || mode == Mode.COMBINED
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
        if (window || mode == Mode.SCHEDULE) {
            candidates += edge(date, start, now.zone)
            candidates += edge(date, end, now.zone)
            now.zone.rules.nextTransition(now.toInstant())?.instant?.atZone(now.zone)?.let { candidates += it }
        }
        return candidates.filter { it > now }.minOrNull() ?: now.plusHours(1)
    }

    fun outside(now: ZonedDateTime): Boolean {
        val minute = now.hour * 60 + now.minute
        val inside = if (start < end) minute in start until end else minute >= start || minute < end
        return if (mode == Mode.SCHEDULE) inside else window && !inside
    }

    fun guard(now: ZonedDateTime, focusing: Boolean): String? = when {
        category == "Essential" -> null
        focusing && (focusBlock || (enabled && mode == Mode.FOCUS)) -> "Focus is active"
        enabled && restrictedDay(now) && outside(now) -> "Outside allowed hours"
        else -> null
    }

    // Totals exclude the active visit. Re-evaluation must never count it against itself.
    fun quota(today: Totals): String? = when {
        (mode == Mode.STRICT || strict) && today.locked -> "Locked until reset"
        counts() && today.opens >= openings -> "All $openings openings used"
        totals() && today.used >= daily * 60_000L -> "Daily time used"
        else -> null
    }

    fun allowance(today: Totals, bonus: Boolean): Long {
        if (bonus) return 300_000L
        val visit = if (counts()) minutes * 60_000L else Long.MAX_VALUE
        val day = if (totals()) (daily * 60_000L - today.used).coerceAtLeast(0) else Long.MAX_VALUE
        return minOf(visit, day)
    }

    fun cooldownLeft(today: Totals, now: Long) =
        if (today.last == 0L) 0L else (today.last + cooldown * 60_000L - now).coerceIn(0, cooldown * 60_000L)
}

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
    val locked: Boolean = false
) {
    fun measured(elapsed: Long) = maxOf(duration, elapsed - elapsedStart).coerceIn(0, budget)
    fun finished(rule: AppLimit, wall: Long, elapsed: Long): AppSession {
        val spent = measured(elapsed)
        return copy(duration = spent, ended = wall,
            locked = !bonus && (rule.mode == Mode.STRICT || rule.strict) && spent >= budget)
    }
}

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

    /** Home may succeed without a launcher transition. Clear the old identity immediately
     * so the very next opening can never inherit a permanent rejection exemption. */
    fun returnedHome(pkg: String, id: Long): Boolean {
        if (!owns(pkg, id)) return false
        return enter(null)
    }
}

internal data class Observation(val pkg: String?, val at: Long)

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
