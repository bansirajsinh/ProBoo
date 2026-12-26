package com.proboo.app.limits

import org.junit.Assert.*
import org.junit.Test

class RecoveryTest {
    @Test fun samePackageFollowingHomeWithoutLauncherEventIsANewVisit() {
        val windows = Windows()
        windows.enter("video")
        val old = windows.serial
        assertTrue(windows.returnedHome("video", old))
        assertNull(windows.top)
        assertTrue(windows.enter("video"))
        assertFalse(windows.owns("video", old))
        assertFalse(windows.returnedHome("video", old))
        assertEquals("video", windows.top)
    }

    @Test fun homeResultCannotReplaceSettingsOrTransientDialog() {
        val windows = Windows()
        windows.enter("video")
        val old = windows.serial
        windows.interrupt()
        assertFalse(windows.returnedHome("video", old))
        windows.enter("settings")
        assertFalse(windows.returnedHome("video", old))
        assertEquals("settings", windows.top)
    }

    @Test fun oldHistoryCannotReplaceANewerWindow() {
        val evidence = ForegroundEvidence("settings", 500L, false)
        evidence.resumed("news", 450L)
        evidence.resumed("video", 500L)
        assertNull(evidence.latest)
    }

    @Test fun latePauseOfPreviousActivityDoesNotDismissTheNewApp() {
        val evidence = ForegroundEvidence("launcher", 500L, false)
        evidence.resumed("video", 600L)
        evidence.paused("launcher", 615L)
        assertEquals(Observation("video", 600L), evidence.latest)
        evidence.paused("video", 700L)
        assertEquals(Observation(null, 700L), evidence.latest)
    }

    @Test fun interactionCanOnlyReconfirmTheSameAppFollowingAShade() {
        val dialog = ForegroundEvidence("video", 100L, false)
        dialog.interacted("video", 120L)
        assertNull(dialog.latest)
        val shade = ForegroundEvidence("video", 100L, true)
        shade.interacted("news", 120L)
        assertNull(shade.latest)
        shade.interacted("video", 130L)
        assertEquals(Observation("video", 130L), shade.latest)
    }

    @Test fun noInteractionAfterAPauseCanStartAVisitByItself() {
        val evidence = ForegroundEvidence("video", 100L, true)
        evidence.paused("video", 200L)
        evidence.interacted("video", 210L)
        assertEquals(Observation(null, 200L), evidence.latest)
        evidence.resumed("video", 250L)
        assertEquals(Observation("video", 250L), evidence.latest)
    }

    @Test fun nudgesNeverActivateRegularQuotaAndEssentialStaysExcluded() {
        val r = AppLimit("social", category = "Distracting")
        assertTrue(r.nudgeOnly())
        assertFalse(r.enabled)
        assertFalse(r.copy(enabled = true).nudgeOnly())
        assertFalse(r.copy(category = "Essential").nudgeOnly())
        assertFalse(r.copy(category = "Productive").nudgeOnly())
        assertFalse(r.copy(category = "Neutral").nudgeOnly())
    }
}
