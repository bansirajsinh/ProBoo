package com.proboo.app.limits

import org.junit.Assert.*
import org.junit.Test

class WindowsTest {
    @Test fun briefLauncherFrameCannotChargeAnOpeningButOtherTransitionsDo() {
        val w = Windows()
        w.enter("video")
        w.enter("launcher")
        val frame = w.serial
        assertFalse(w.briefLauncherReturn("video", frame, 80))
        w.enter("video")
        assertTrue(w.briefLauncherReturn("video", frame, 647))
        assertFalse(w.briefLauncherReturn("video", frame, 751))
        w.enter("other")
        w.enter("video")
        assertFalse(w.briefLauncherReturn("video", frame, 680))
        w.enter("launcher")
        val next = w.serial
        w.enter(null)
        w.enter("video")
        assertFalse(w.briefLauncherReturn("video", next, 30))
    }
    @Test fun duplicateActivitiesDoNotOpenAnotherVisit() {
        val windows = Windows()
        assertTrue(windows.enter("social"))
        val visit = windows.serial
        repeat(40) { assertFalse(windows.enter("social")) }
        assertTrue(windows.owns("social", visit))
    }

    @Test fun rapidReturnInvalidatesLateHomeActions() {
        val windows = Windows()
        windows.enter("social")
        val first = windows.serial
        windows.enter("notes")
        windows.enter("social")
        assertFalse(windows.owns("social", first))
        assertTrue(windows.owns("social", windows.serial))
    }

    @Test fun permissionAndLockInvalidateDecisions() {
        val windows = Windows()
        windows.enter("social")
        val visit = windows.serial
        assertTrue(windows.interrupt())
        assertFalse(windows.interrupt())
        assertFalse(windows.owns("social", visit))
        assertEquals("social", windows.top)
        windows.enter("social")
        assertFalse(windows.interrupted)
        windows.enter(null)
        assertNull(windows.top)
        assertFalse(windows.owns("social", windows.serial))
    }
}
