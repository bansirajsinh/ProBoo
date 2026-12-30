package com.proboo.app.ui

import org.junit.Assert.*
import org.junit.Test

class MotivationDefaultTest {
    @Test fun unconfiguredInstallationStartsWithMorningQuotes() {
        assertEquals(ReminderWindow.MORNING, initialMotivation(null, false))
    }
    @Test fun oldAndNewOptOutSurviveInitialization() {
        assertNull(initialMotivation(null, true))
        assertNull(initialMotivation("OFF", true))
        assertNull(initialMotivation("unknown", true))
    }
    @Test fun savedWindowWinsAfterAnUpdate() {
        for (choice in ReminderWindow.entries)
            assertEquals(choice, initialMotivation(choice.name, true))
    }
}
