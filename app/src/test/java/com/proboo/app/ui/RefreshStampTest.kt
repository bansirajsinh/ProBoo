package com.proboo.app.ui

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class RefreshStampTest {
    private val stamp = RefreshStamp(100L, 500L, LocalDate.of(2026, 12, 31),
        ZoneId.of("Asia/Kolkata"), Access(true, true, true, true))

    @Test fun rapidReturnsShareOneSuccessfulRestore() {
        assertTrue(stamp.needsRestore(null))
        for (i in 1L..29L) assertFalse(stamp.copy(elapsed = 100L + i * 1000, wall = 500L + i * 1000).needsRestore(stamp))
        assertTrue(stamp.copy(elapsed = 30100L, wall = 30500L).needsRestore(stamp))
    }

    @Test fun permissionOrClockChangesSkipTheCooldown() {
        assertTrue(stamp.copy(access = stamp.access.copy(alarms = false)).needsRestore(stamp))
        assertTrue(stamp.copy(access = stamp.access.copy(alerts = false)).needsRestore(stamp))
        assertTrue(stamp.copy(date = stamp.date.plusDays(1)).needsRestore(stamp))
        assertTrue(stamp.copy(zone = ZoneId.of("UTC")).needsRestore(stamp))
        assertTrue(stamp.copy(wall = 2500L).needsRestore(stamp))
        assertTrue(stamp.copy(elapsed = 0L).needsRestore(stamp))
    }
}
