package com.proboo.app

import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.proboo.app.ui.ProSnackbarHost
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SnackbarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun briefMessageClearsAndQueuedUndoWorks() {
        val host = SnackbarHostState()
        var result: SnackbarResult? = null
        compose.setContent {
            // Use the default timeout independent of the emulator's reading preferences.
            CompositionLocalProvider(LocalAccessibilityManager provides null) {
                MaterialTheme { ProSnackbarHost(host) }
            }
            LaunchedEffect(host) {
                host.showSnackbar("Alarm saved in Tasks")
                result = host.showSnackbar("Task deleted", "Undo", duration = SnackbarDuration.Long)
            }
        }
        compose.onNodeWithText("Alarm saved in Tasks").assertExists()
        compose.mainClock.advanceTimeBy(4_500L)
        compose.onNodeWithText("Alarm saved in Tasks").assertDoesNotExist()
        compose.onNodeWithText("Undo").performClick()
        compose.runOnIdle { assertEquals(SnackbarResult.ActionPerformed, result) }
        compose.onNodeWithText("Task deleted").assertDoesNotExist()
    }
}
