package com.proboo.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import java.io.File

class NavigationTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun matching(text:String)=hasText(text) or hasContentDescription(text)
    private fun waitFor(label:String) = ui.waitUntil(30000) {
        ui.onAllNodes(matching(label)).fetchSemanticsNodes().isNotEmpty()
    }
    private fun tap(label:String) {
        waitFor(label)
        ui.onAllNodes(matching(label) and hasClickAction()).onFirst().performClick()
        ui.waitForIdle()
    }
    private fun goBack() {
        ui.runOnUiThread {ui.activity.onBackPressedDispatcher.onBackPressed()}
        ui.waitForIdle()
    }
    private fun snapshot(name:String) {
        ui.waitForIdle()
        val bitmap=ui.onRoot().captureToImage().asAndroidBitmap()
        File(ui.activity.getExternalFilesDir(null),"$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))
        }
    }
    @Test fun navigateWithoutSpecialAccess() {
        ui.waitUntil(30000) {
            ui.onAllNodes(matching("Skip setup") or matching("Home")).fetchSemanticsNodes().isNotEmpty()
        }
        if(ui.onAllNodes(hasText("Skip setup")).fetchSemanticsNodes().isNotEmpty()) {
            snapshot("Welcome")
            tap("Skip setup")
        }
        waitFor("Screen time")
        snapshot("Home")
        for(label in listOf("App limits","Focus","Tasks","Analytics","Home")) {
            tap(label)
            ui.waitForIdle()
            snapshot(label.replace(" ",""))
        }
        tap("Daily planner")
        waitFor("Tomorrow")
        snapshot("Planner")
        tap("Manage")
        waitFor("Today's routine")
        snapshot("Habits")
        goBack()
        goBack()
        tap("Settings")
        tap("Edit profile")
        waitFor("Your profile")
        snapshot("Profile")
        goBack()
        tap("Permission centre")
        waitFor("App limits")
        snapshot("Access")
        ui.runOnUiThread {ui.activity.onBackPressedDispatcher.onBackPressed()}
        waitFor("Your space")
        tap("Light")
        ui.waitUntil(15000) {ui.onAllNodes(hasText("Light") and isSelected()).fetchSemanticsNodes().isNotEmpty()}
        ui.mainClock.advanceTimeBy(500)
        snapshot("SettingsLight")
        goBack()
        waitFor("Screen time")
        snapshot("HomeLight")
        tap("Settings")
        tap("Dark")
        ui.waitUntil(15000) {ui.onAllNodes(hasText("Dark") and isSelected()).fetchSemanticsNodes().isNotEmpty()}
    }
}
