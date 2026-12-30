package com.proboo.app.limits

import org.junit.Assert.*
import org.junit.Test

class VisitBannersTest {
    private val rule = AppLimit("com.instagram.android", enabled = true, freeHours = true)
    private val gate = VisitBanners()

    @Test fun repeatedForegroundReadsAndReelsAreOneFreeHoursVisit() {
        var count = 0
        repeat(180) { i ->
            val tick = 10_000L * i
            gate.foreground(rule.pkg, tick)
            gate.foreground(null, tick + 250L)
            gate.foreground("com.android.systemui", tick + 600L)
            gate.foreground(rule.pkg, tick + 1_300L)
            if (gate.first(rule.copy(), BannerKind.FREE)) count++
        }
        assertEquals(1, count)
    }

    @Test fun briefLauncherFrameDoesNotRearmNotice() {
        assertTrue(gate.first(rule, BannerKind.TIMED))
        gate.foreground("launcher", 10)
        gate.foreground(rule.pkg, 760)
        assertFalse(gate.first(rule, BannerKind.TIMED))
    }

    @Test fun independentReopeningAndChangedLimitEachHaveOneNotice() {
        assertTrue(gate.first(rule, BannerKind.FREE))
        gate.foreground("launcher", 1000)
        gate.foreground(rule.pkg, 4000)
        assertTrue(gate.first(rule, BannerKind.FREE))
        assertFalse(gate.first(rule, BannerKind.FREE))
        val later = rule.copy(end = 1310)
        assertTrue(gate.first(later, BannerKind.FREE))
        assertFalse(gate.first(later, BannerKind.FREE))
        assertTrue(gate.first(later, BannerKind.TIMED))
        assertTrue(gate.first(later, BannerKind.REWARD))
        assertFalse(gate.first(later, BannerKind.REWARD))
    }

    @Test fun permissionPanelCannotCreateAVisit() {
        assertTrue(gate.first(rule, BannerKind.NUDGE))
        gate.foreground("com.google.android.permissioncontroller", 1)
        gate.foreground(rule.pkg, 18_000)
        assertFalse(gate.first(rule, BannerKind.NUDGE))
        gate.end()
        assertTrue(gate.first(rule, BannerKind.NUDGE))
    }

    @Test fun crossingAndWarningNeverProduceStackedBanners() {
        assertEquals(ProgressBanner.WARNING, progressBanner(true, true))
        assertEquals(ProgressBanner.WARNING, progressBanner(false, true))
        assertEquals(ProgressBanner.INTERVAL, progressBanner(true, false))
        assertEquals(ProgressBanner.NONE, progressBanner(false, false))
    }

    @Test fun fourSettingsAreIndependentAndDoNotDisableBlocking() {
        assertEquals(setOf("open", "free", "interval", "warning"), AlertOption.entries.map { it.key }.toSet())
        assertTrue(LimitNotice.BLOCK.fullScreen)
    }
}
