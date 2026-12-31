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
        ui.onNodeWithText("Widgets").assertDoesNotExist()
        ui.onNodeWithText("Reading library").assertDoesNotExist()
        ui.onNode(matching("Notes") and hasClickAction()).assertIsDisplayed()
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
        tap("Choose date")
        waitFor("Next month")
        tap("Next month")
        tap("Previous month")
        tap("Cancel")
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
        tap("Notes")
        waitFor("Search notes")
        tap("New note")
        waitFor("Note title")
        ui.onAllNodes(hasSetTextAction() and hasText("Note title")).onFirst().performTextInput("Study plan")
        ui.onAllNodes(hasSetTextAction() and hasText("Note text")).onFirst().performTextInput("Prepare questions")
        tap("Pin note")
        tap("Add a date")
        tap("Apply")
        tap("Done")
        waitFor("Study plan")
        snapshot("Notes")
        tap("Pinned")
        waitFor("Study plan")
        tap("All notes")
        ui.onAllNodes(hasSetTextAction() and hasText("Search notes")).onFirst().performTextInput("questions")
        waitFor("Study plan")
        tap("Clear search")
        waitFor("Home")
        ui.onNodeWithContentDescription("Create task reminder").performScrollTo().assertIsDisplayed().performClick()
        waitFor("New task")
        ui.onNode(hasSetTextAction() and hasText("Study plan")).assertExists()
        ui.onNode(hasSetTextAction() and hasText("Prepare questions")).assertExists()
        tap("Cancel")
        tap("Move to Trash")
        tap("Trash")
        tap("Restore")
        tap("All notes")
        waitFor("Study plan")
        goBack()
        waitFor("Screen time")
        tap("Tasks")
        tap("Calendar")
        waitFor("Next month")
        snapshot("TaskCalendar")
        tap("Next month")
        tap("Previous month")
        tap("Home")
        waitFor("Screen time")
        tap("Settings")
        tap("Home screen widgets")
        waitFor("A little ProBoo on Home")
        snapshot("WidgetGallery")
        goBack()
        waitFor("Your space")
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
        ui.runOnUiThread {
            val activity = ui.activity
            activity.startActivity(Intent(activity,MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("route","tasks/2028-02-29"))
        }
        waitFor("February 2028")
        ui.runOnUiThread {
            val activity=ui.activity
            activity.startActivity(Intent(activity,MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("route","readings"))
        }
        waitFor("Quotes only")
        tap("Quotes only")
        waitFor("28 readings")
        ui.onNodeWithText("Read source").assertDoesNotExist()
        snapshot("Readings")
    }
}
