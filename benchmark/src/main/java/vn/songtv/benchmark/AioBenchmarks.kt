package vn.songtv.benchmark

import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-device measurements for each phase gate (run on the TV box with
 * `./gradlew :benchmark:connectedBenchmarkAndroidTest`). Results: frame time P50/P90/P95/P99,
 * cold start time. Never run on an emulator for reported numbers.
 */
@RunWith(AndroidJUnit4::class)
class AioBenchmarks {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val pkg = "vn.songtv.app"

    @Test
    fun coldStart() = rule.measureRepeated(
        packageName = pkg,
        metrics = listOf(StartupTimingMetric()),
        iterations = 10,
        startupMode = StartupMode.COLD,
    ) {
        pressHome()
        startActivityAndWait()
    }

    @Test
    fun scrollHomeWithRemote() = rule.measureRepeated(
        packageName = pkg,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            waitForHome()
        },
    ) {
        // Simulates a viewer browsing Home with the D-pad: across rows, then down through rows.
        repeat(10) { device.pressDPadRight(); Thread.sleep(120) }
        repeat(5) {
            device.pressDPadDown(); Thread.sleep(200)
            repeat(6) { device.pressDPadRight(); Thread.sleep(120) }
        }
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.waitForHome() {
        // Splash (1.7 s) + first network load of Home.
        Thread.sleep(6000)
        device.waitForIdle()
    }
}
