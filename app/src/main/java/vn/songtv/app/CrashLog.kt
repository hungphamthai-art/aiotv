package vn.songtv.app

import vn.aio.core.designsystem.*
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Records crashes and start-up failures to a file, so a crash that happens before any screen
 * appears can be shown on the next launch (many TV boxes hide the system crash dialog).
 */
object CrashLog {
    private lateinit var file: File
    val startupErrors = mutableListOf<String>()

    fun install(ctx: Context) {
        file = File(ctx.filesDir, "last_crash.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { file.writeText(header() + "Thread: ${t.name}\n" + trace(e)) }
            previous?.uncaughtException(t, e)
        }
    }

    /** Runs a non-essential start-up step; a failure is recorded instead of killing the app. */
    fun step(name: String, block: () -> Unit) {
        try { block() } catch (e: Throwable) { startupErrors += "$name: ${trace(e).take(1500)}" }
    }

    /** The crash from the previous run, if any (shown once, then deleted). */
    fun takeLast(): String? {
        if (!::file.isInitialized || !file.exists()) return null
        val txt = runCatching { file.readText() }.getOrNull()
        file.delete()
        return txt
    }

    private fun header() = "NEXORA ${BuildConfig.VERSION_NAME} • ${Build.MANUFACTURER} ${Build.MODEL} • " +
        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n"

    private fun trace(e: Throwable) = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()
}
