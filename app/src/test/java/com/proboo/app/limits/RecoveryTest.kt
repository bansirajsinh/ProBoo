package com.proboo.app.limits

import org.junit.Assert.*
import org.junit.Test

class RecoveryTest {
    @Test fun interruptedDeadlineRechecksEvenDuringLastThirtySecondsAndAfterExpiry() {
        assertEquals(5_000L, interruptionDelay(25_000))
        assertEquals(450L, interruptionDelay(450))
        assertEquals(2_000L, interruptionDelay(0))
        assertTrue(transientSystemEvent("com.android.systemui", "VolumeDialogImpl"))
        assertTrue(transientSystemEvent("android", "android.widget.Toast"))
        assertFalse(transientSystemEvent("com.android.systemui", "NotificationShade"))
        assertFalse(transientSystemEvent("com.android.permissioncontroller", "VolumeDialog"))
    }
    @Test fun aBlockAndItsPreviewStartFullScreenWithoutALauncherCallback() {
        assertTrue(LimitNotice.BLOCK.fullScreen)
        assertEquals(12_000L, LimitNotice.BLOCK.lifetime)
        assertTrue(LimitNotice.PREVIEW.fullScreen)
        assertFalse(LimitNotice.VISIT.fullScreen)
    }

    @Test fun aSilentSubscriptionIsRenewedWithoutWaitingForAnotherApp() {
        assertFalse(subscriptionStale(59_999L))
        assertTrue(subscriptionStale(60_000L))
        assertTrue(subscriptionStale(900_000L))
    }

    @Test fun reconnectHistoryCannotReviveAnAppFromBeforeLock() {
        val recent = ForegroundEvidence(null, 100L, false)
        recent.resumed("news", 150L)
        recent.locked(200L)
        recent.interacted("news", 210L)
        recent.resumed("news", 180L)
        assertEquals(Observation(null, 200L), recent.latest)
        recent.resumed("launcher", 300L)
        recent.locked(270L)
        assertEquals(Observation("launcher", 300L), recent.latest)
    }

    @Test fun aHomeRetryRequiresANewerObservationOfTheBlockedPackage() {
        assertFalse(needsHomeRetry("video", 100, null))
        assertFalse(needsHomeRetry("video", 100, Observation("video", 100)))
        assertFalse(needsHomeRetry("video", 100, Observation(null, 110)))
        assertFalse(needsHomeRetry("video", 100, Observation("settings", 110)))
        assertTrue(needsHomeRetry("video", 100, Observation("video", 110)))
    }

    @Test fun aDayLongBlockWorksAtEveryHalfHourEveryDayAndExemptsEssentials() {
        val start = java.time.ZonedDateTime.parse("2026-12-21T00:00:00+05:30[Asia/Kolkata]")
        val original = AppLimit("video", category = "Distracting", weekdays = 1)
        val blocked = original.blockAllDay()
        assertFalse(blocked.nudgeOnly())
        assertFalse(blocked.bonusAllowed())
        repeat(7 * 48) { assertNotNull(blocked.guard(start.plusMinutes(it * 30L), false)) }
        assertNull(original.copy(category = "Essential").blockAllDay().guard(start, true))
    }

    @Test fun longGapsStillRecheckAndAQuietCheckDoesNotReplaceAnotherQuery() {
        assertEquals(2_500L, recoveryInterval(0))
        assertEquals(5_000L, recoveryInterval(60_000L))
        assertEquals(8_000L, recoveryInterval(7_200_000L))
        assertTrue(shouldReconcile(true, true, 2_000L, false))
        assertFalse(shouldReconcile(true, true, 2_000L, true))
    }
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
