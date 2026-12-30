package com.proboo.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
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
        // A singleTop shortcut can briefly pause the Activity between frames.
        // Keep polling for the requested label during that window.
        ui.onAllNodes(matching(label)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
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
    private fun checkBrand() {
        val context = ui.activity
        val launcher = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val layers = mutableListOf(launcher, requireNotNull(context.getDrawable(R.drawable.ic_notification)))
        if (Build.VERSION.SDK_INT >= 33) layers.add(requireNotNull(launcher.monochrome))
        val sheet = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        layers.forEachIndexed { index, drawable ->
            val left = if (index == 0) 0 else 256 + (index - 1) * 128
            val size = if (index == 0) 256 else 128
            drawable.setBounds(left, 0, left + size, size)
            drawable.draw(canvas)
            check((left until left + size).any { x ->
                (0 until size).any { y -> sheet.getPixel(x, y) ushr 24 != 0 }
            }) { "Invisible brand asset $index" }
        }
        File(context.getExternalFilesDir(null), "Brand.png").outputStream().use {
            check(sheet.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
    @Test fun navigateWithoutSpecialAccess() {
        checkBrand()
        ui.waitUntil(30000) {
            ui.onAllNodes(matching("Skip setup") or matching("Home")).fetchSemanticsNodes().isNotEmpty()
        }
        if(ui.onAllNodes(hasText("Skip setup")).fetchSemanticsNodes().isNotEmpty()) {
            snapshot("Welcome")
            tap("Skip setup")
        }
        waitFor("Screen time")
        snapshot("Home")
        ui.onNodeWithText("Routine library").assertIsDisplayed()
        tap("Routine library")
        waitFor("Work from home")
        goBack()
        waitFor("Screen time")
        // Leave Tasks through an external shortcut while its library is open.
        // The next Tasks tap must return to the task filters, not the library.
        tap("Tasks")
        tap("Routine library")
        waitFor("Work from home")
        ui.runOnUiThread {
            val activity = ui.activity
            activity.startActivity(Intent(activity, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("route", "home"))
        }
        waitFor("Screen time")
        tap("Tasks")
        waitFor("Tomorrow")
        ui.onNodeWithText("Tomorrow").assertIsDisplayed()
        tap("Home")
        waitFor("Screen time")
        for(label in listOf("App limits","Focus","Tasks","Analytics","Home")) {
            tap(label)
            ui.waitForIdle()
            snapshot(label.replace(" ",""))
            if (label == "App limits") {
                tap("Alert settings")
                waitFor("App limit alerts")
                ui.onNodeWithText("App limit alerts").assertIsDisplayed()
                val control = ui.onNodeWithText("Free hours")
                val original = control.fetchSemanticsNode().config[
                    androidx.compose.ui.semantics.SemanticsProperties.ToggleableState]
                control.performScrollTo().performClick()
                tap("Done")
                tap("Alert settings")
                waitFor("App limit alerts")
                check(original != control.fetchSemanticsNode().config[
                    androidx.compose.ui.semantics.SemanticsProperties.ToggleableState])
                control.performScrollTo().performClick()
                tap("Done")
            }
        }
        tap("Daily planner")
        waitFor("Tomorrow")
        snapshot("Planner")
        tap("Previous day")
        waitFor("Today")
        tap("Next day")
        waitFor("Tomorrow")
        if (ui.onAllNodes(hasText("Routine library")).fetchSemanticsNodes().isNotEmpty()) {
            tap("Routine library")
            waitFor("Work from home")
            goBack()
            waitFor("Tomorrow")
            ui.onAllNodes(hasContentDescription("Plan at ", substring = true) and hasClickAction())
                .onFirst().performClick()
            waitFor("New habit")
            tap("Close")
        }
        tap("Manage")
        waitFor("Today's routine")
        snapshot("Habits")
        tap("Routine library")
        waitFor("Work from home")
        snapshot("Library")
        tap("Add habit · Wake up at a consistent time")
        waitFor("New habit")
        ui.onNode(hasSetTextAction() and hasText("Wake up at a consistent time")).assertExists()
        ui.onNode(hasSetTextAction() and hasText("Open the curtains", substring = true)).assertExists()
        tap("Cancel")
        tap("Tasks")
        tap("Add task · Wake up at a consistent time")
        waitFor("New task")
        ui.onNode(hasSetTextAction() and hasText("Wake up at a consistent time")).assertExists()
        ui.onNode(hasSetTextAction() and hasText("Open the curtains", substring = true)).assertExists()
        tap("Cancel")
        goBack()
        goBack()
        goBack()
        tap("Settings")
        tap("App limits troubleshooting")
        waitFor("1. Background process limit → Standard limit")
        tap("App limits troubleshooting")
        tap("Edit profile")
        waitFor("Your profile")
        snapshot("Profile")
        goBack()
        tap("Permission centre")
        waitFor("App limits")
        snapshot("Access")
        tap("App limits troubleshooting")
        waitFor("3. Wait for debugger → Off")
        tap("App limits troubleshooting")
        ui.runOnUiThread {ui.activity.onBackPressedDispatcher.onBackPressed()}
        waitFor("Your space")
        ui.onNodeWithText("Light").assertDoesNotExist()
        ui.onNodeWithText("System").assertDoesNotExist()
        ui.onNodeWithText("Appearance").assertDoesNotExist()
        snapshot("SettingsDark")
        goBack()
        waitFor("Screen time")
        snapshot("HomeDark")
    }
}
