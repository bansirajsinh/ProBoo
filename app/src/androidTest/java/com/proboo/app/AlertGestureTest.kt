package com.proboo.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import com.proboo.app.ui.SwipeComplete
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AlertGestureTest {
    @get:Rule val compose = createComposeRule()
    private val track get() = compose.onNodeWithTag("alarm-swipe")

    @Test fun onlyDeliberateReleaseCompletesAndTapOffersConfirmation() {
        var count = 0
        compose.setContent {
            MaterialTheme {
                SwipeComplete("Swipe to complete", "Complete task", true) { count++ }
            }
        }
        track.performTouchInput {
            swipe(Offset(width * .09f, centerY), Offset(width * .42f, centerY), 400)
        }
        compose.waitForIdle()
        track.performTouchInput {
            down(Offset(width * .09f, centerY))
            moveTo(Offset(width * .3f, centerY))
            moveTo(Offset(width * .95f, centerY))
            cancel()
        }
        compose.runOnIdle { assertEquals(0, count) }
        track.performTouchInput {
            swipe(Offset(width * .09f, centerY), Offset(width * .96f, centerY), 500)
        }
        compose.runOnIdle { assertEquals(1, count) }
        // Slow rendering can batch all moves into a single frame.
        track.performTouchInput {
            down(Offset(width * .09f, centerY))
            moveTo(Offset(width * .96f, centerY))
            up()
        }
        compose.runOnIdle { assertEquals(2, count) }
        track.performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(2, count) }
        track.performClick()
        compose.onNodeWithText("Complete task").performClick()
        compose.runOnIdle { assertEquals(3, count) }
    }

    @Test fun disabledTrackAndRightToLeftDragRespectConfirmation() {
        var enabled by mutableStateOf(false)
        var count = 0
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SwipeComplete("Swipe to check in", "Check in", enabled) { count++ }
            }
        }
        track.assertIsNotEnabled().performTouchInput {
            swipe(Offset(width * .91f, centerY), Offset(width * .04f, centerY), 450)
        }
        compose.runOnIdle {
            assertEquals(0, count)
            enabled = true
        }
        track.assertIsEnabled().performTouchInput {
            swipe(Offset(width * .91f, centerY), Offset(width * .04f, centerY), 450)
        }
        compose.runOnIdle { assertEquals(1, count) }
    }
}
