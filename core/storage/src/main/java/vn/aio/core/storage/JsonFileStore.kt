package vn.aio.core.storage

import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Small, crash-safe file store for the local library (history, favourites, watchlist, progress…).
 *
 * - Writes go to `name.tmp`, are fsync'ed, the previous good file is kept as `name.bak`, then the
 *   tmp file is renamed over the original. A power cut mid-write leaves either the old or the new file.
 * - [read] falls back to `name.bak` when the main file is missing or unreadable by [parse].
 * - All writes run in order on one background thread ([writeAsync]); [flush] waits for them.
 */
class JsonFileStore(val dir: File, private val executor: ExecutorService = defaultExecutor()) {
    init { dir.mkdirs() }

    fun file(name: String) = File(dir, name)

    /** Reads and parses [name]; on failure tries the backup; returns null when neither is usable. */
    fun <T> read(name: String, parse: (String) -> T): T? {
        for (f in listOf(file(name), file("$name.bak"))) {
            if (!f.isFile) continue
            val v = runCatching { parse(f.readText()) }.getOrNull()
            if (v != null) return v
        }
        return null
    }

    fun exists(name: String) = file(name).isFile

    /** Synchronous crash-safe write (use from background threads and migrations). */
    @Synchronized
    fun write(name: String, text: String) {
        val target = file(name)
        val tmp = file("$name.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (target.isFile) {
            val bak = file("$name.bak")
            bak.delete()
            if (!target.renameTo(bak)) target.copyTo(bak, overwrite = true)
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true); tmp.delete()
        }
    }

    fun writeAsync(name: String, text: String) {
        executor.execute { runCatching { write(name, text) } }
    }

    /** Waits until queued writes are on disk (tests, app shutdown). */
    fun flush(timeoutMs: Long = 5_000) {
        val done = java.util.concurrent.CountDownLatch(1)
        executor.execute { done.countDown() }
        done.await(timeoutMs, TimeUnit.MILLISECONDS)
    }

    companion object {
        fun defaultExecutor(): ExecutorService =
            Executors.newSingleThreadExecutor { r -> Thread(r, "aio-store-writer").apply { isDaemon = true } }
    }
}
