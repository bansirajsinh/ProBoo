package com.proboo.app.limits

import org.junit.Assert.assertEquals
import org.junit.Test

class LimitAccessTest {
    @Test fun optionalDisabledKeyboardDoesNotHideAnOrdinaryApp() {
        val protected = protectedInputPackages("keyboard", setOf("keyboard")) {
            error("No installed keyboard scan needed when Android reports enabled input methods")
        }
        assertEquals(false, "com.snapchat.android" in protected)
        assertEquals(setOf("keyboard"), protected)
    }

    @Test fun currentAndEnabledKeyboardsRemainProtectedDuringASwitch() {
        val enabled = setOf("keyboard", "com.snapchat.android")
        assertEquals(enabled + "changing", protectedInputPackages("changing", enabled) { emptySet() })
    }

    @Test fun unavailableOrEmptyEnabledListKeepsTheConservativeFallback() {
        val installed = setOf("keyboard", "optional")
        assertEquals(installed, protectedInputPackages(null, null) { installed })
        assertEquals(installed + "current", protectedInputPackages("current", emptySet()) { installed })
    }

    @Test fun recoverySkipsLockedBusyAndUnconfiguredPhones() {
        assertEquals(false, shouldReconcile(true,false,60_000,false))
        assertEquals(false, shouldReconcile(false,true,60_000,false))
        assertEquals(false, shouldReconcile(true,true,60_000,true))
        assertEquals(false, shouldReconcile(true,true,1_000,false))
        assertEquals(true, shouldReconcile(true,true,20_000,false))
    }

    @Test fun onlyAnEnabledButDisconnectedServiceNeedsANotice() {
        assertEquals(false, needsReconnectNotice(false,true,false))
        assertEquals(false, needsReconnectNotice(true,false,false))
        assertEquals(false, needsReconnectNotice(true,null,false))
        assertEquals(false, needsReconnectNotice(true,true,true))
        assertEquals(true, needsReconnectNotice(true,true,false))
    }
    @Test fun onlyLiveConnectionCountsAsReady() {
        assertEquals(LimitAccess.DISCONNECTED, limitAccess(false,true,true))
        assertEquals(LimitAccess.DISABLED, limitAccess(false,false,true))
        assertEquals(LimitAccess.READY, limitAccess(true,null,null))
    }

    @Test fun inaccessibleSwitchDoesNotMasqueradeAsADisabledSwitch() {
        assertEquals(LimitAccess.MISSING, limitAccess(false,false,false))
        assertEquals(LimitAccess.UNKNOWN, limitAccess(false,null,true))
    }
}
