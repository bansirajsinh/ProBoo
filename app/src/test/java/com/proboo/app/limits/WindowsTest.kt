package com.proboo.app.limits

import org.junit.Assert.*
import org.junit.Test

class WindowsTest {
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
