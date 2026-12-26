package com.proboo.app.limits

import org.junit.Assert.assertEquals
import org.junit.Test

class LimitAccessTest {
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
