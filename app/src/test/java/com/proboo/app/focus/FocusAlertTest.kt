package com.proboo.app.focus

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusAlertTest {
    private val finished = FocusSession(
        id = 12, started = 10L, status = "REVIEW", kind = "Work", objective = "Revision",
        target = 60_000L, elapsed = 60_000L, boot = 1, blockMinutes = 25, awardMinutes = 5
    )

    @Test fun completedWorkAndBreakTimersCanOpenTheAlert() {
        assertTrue(finished.readyForAlarm(12))
        assertTrue(finished.copy(kind = "Break").readyForAlarm(12))
    }

    @Test fun anOldNotificationCannotFinishAnotherSession() {
        assertFalse(finished.readyForAlarm(11))
        assertFalse(finished.copy(finished = 75_000L).readyForAlarm(12))
        assertFalse(finished.copy(status = "DONE").readyForAlarm(12))
    }

    @Test fun partialPausedAndUntimedSessionsNeverTriggerCompletion() {
        assertFalse(finished.copy(elapsed = 59_999L).readyForAlarm(12))
        assertFalse(finished.copy(status = "PAUSED").readyForAlarm(12))
        assertFalse(finished.copy(status = "ACTIVE").readyForAlarm(12))
        assertFalse(finished.copy(kind = "Stopwatch", target = 0).readyForAlarm(12))
    }
}
