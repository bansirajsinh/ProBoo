package com.proboo.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val APP = "com.proboo.app"

private fun MacrobenchmarkScope.selectTab(name: String) {
    val match = device.findObjects(By.text(name)) + device.findObjects(By.desc(name))
    val tab = match.maxByOrNull { it.visibleBounds.bottom }
        ?: error("Could not locate $name in ProBoo navigation.")
    tab.click()
    device.waitForIdle()
}

private fun MacrobenchmarkScope.dashboard() {
    startActivityAndWait()
    device.waitForIdle()
    device.findObject(By.text("Skip setup"))?.let {
        it.click()
        device.waitForIdle()
    }
    selectTab("Home")
}

private fun MacrobenchmarkScope.scrollDashboard() {
    val x = device.displayWidth / 2
    val y = device.displayHeight
    repeat(2) {
        check(device.swipe(x, y * 3 / 4, x, y / 4, 32))
        device.waitForIdle()
    }
    repeat(2) {
        check(device.swipe(x, y / 4, x, y * 3 / 4, 32))
        device.waitForIdle()
    }
}

@RunWith(AndroidJUnit4::class)
class ProBooBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test fun coldStartupWithoutCompilation() = startup(CompilationMode.None())
    @Test fun coldStartupWithDefaultCompilation() = startup(CompilationMode.DEFAULT)

    private fun startup(mode: CompilationMode) = rule.measureRepeated(
        packageName = APP,
        metrics = listOf(StartupTimingMetric()),
        iterations = 10,
        startupMode = StartupMode.COLD,
        compilationMode = mode,
        setupBlock = {
            if (iteration == 0) dashboard()
            pressHome()
        }
    ) {
        startActivityAndWait()
        check(device.wait(Until.hasObject(By.pkg(APP)), 5_000))
    }

    @Test fun dashboardFrameTiming() = rule.measureRepeated(
        packageName = APP,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        setupBlock = { dashboard() }
    ) {
        scrollDashboard()
    }
}

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class ProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test fun startupAndTabs() = rule.collect(packageName = APP) {
        pressHome()
        dashboard()
        scrollDashboard()
        listOf("App limits", "Focus", "Tasks", "Analytics", "Home").forEach { selectTab(it) }
    }
}
