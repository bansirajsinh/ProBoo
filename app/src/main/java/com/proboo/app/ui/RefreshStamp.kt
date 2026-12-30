package com.proboo.app.ui

import java.time.LocalDate
import java.time.ZoneId

/** Only coalesce rapid resumes. Alarm, time and package broadcasts remain independent. */
internal data class RefreshStamp(
    val elapsed: Long, val wall: Long, val date: LocalDate, val zone: ZoneId, val access: Access
) {
    fun needsRestore(previous: RefreshStamp?): Boolean {
        if (previous == null || date != previous.date || zone != previous.zone || access != previous.access) return true
        val gap = elapsed - previous.elapsed
        return gap !in 0L until 30_000L || kotlin.math.abs(wall - previous.wall - gap) > 1_000L
    }
}
