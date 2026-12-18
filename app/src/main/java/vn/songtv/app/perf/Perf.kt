package vn.songtv.app.perf

import vn.aio.core.designsystem.*
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.view.Window
import androidx.metrics.performance.JankStats

/**
 * Real frame measurements from JankStats (P0). Nothing here is estimated: every number comes from
 * frames the system actually rendered. Shown on the Diagnostics screen and logged to logcat (tag AIOPerf).
 */
object Perf {
    private const val CAP = 4000
    private val durations = LongArray(CAP)
    private var count = 0
    private var next = 0
    private var total = 0L
    private var janky = 0L
    private var jankStats: JankStats? = null

    data class Stats(
        val frames: Long, val jankPercent: Double,
        val p50Ms: Double, val p95Ms: Double, val p99Ms: Double,
    )

    fun track(window: Window) {
        jankStats?.isTrackingEnabled = false
        jankStats = JankStats.createAndTrack(window) { f ->
            record(f.frameDurationUiNanos, f.isJank)
        }
    }

    @Synchronized
    private fun record(ns: Long, isJank: Boolean) {
        durations[next] = ns
        next = (next + 1) % CAP
        if (count < CAP) count++
        total++
        if (isJank) janky++
    }

    @Synchronized
    fun reset() { count = 0; next = 0; total = 0; janky = 0 }

    @Synchronized
    fun snapshot(): Stats {
        if (count == 0) return Stats(0, 0.0, 0.0, 0.0, 0.0)
        val sorted = durations.copyOf(count).also { it.sort() }
        fun pct(p: Double) = sorted[((count - 1) * p).toInt()] / 1_000_000.0
        return Stats(total, janky * 100.0 / total, pct(0.50), pct(0.95), pct(0.99))
    }

    /** What the display hardware can do right now. */
    fun displayInfo(window: Window): String {
        val d = window.decorView.display ?: return "Không đọc được thông tin màn hình"
        val cur = d.mode
        val modes = d.supportedModes
            .map { "${it.physicalWidth}×${it.physicalHeight}@${"%.2f".format(it.refreshRate)}" }
            .distinct().joinToString(", ")
        return "Đang dùng ${cur.physicalWidth}×${cur.physicalHeight} @ ${"%.2f".format(d.refreshRate)} Hz. " +
            "Các chế độ màn hình hỗ trợ: $modes"
    }

    fun deviceInfo(ctx: Context): String {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) • " +
            "RAM ${"%.1f".format(mi.totalMem / 1e9)} GB" + if (am.isLowRamDevice) " (low-RAM)" else ""
    }

    fun appMemoryMb(): Double {
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()) / 1_048_576.0
    }
}
