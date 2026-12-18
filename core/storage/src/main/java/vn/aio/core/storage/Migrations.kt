package vn.aio.core.storage

import java.io.File

/** One schema step: transforms the data in [JsonFileStore.dir] from [from] to [from] + 1. */
class Migration(val from: Int, val description: String, val run: (JsonFileStore) -> Unit)

/**
 * Versioned, reversible data migration.
 *
 * The schema version lives in `schema.json`. Data written by Sóng 1.0.0 – AIO TV 1.2.0 has no such
 * file and counts as version 1. Before migrating, every data file is copied to `backup-v<old>/`.
 * If any step throws, the directory is restored from that copy and the version stays unchanged,
 * so the app keeps working on the old data (rollback). The backup of the last successful
 * migration is kept until the next one.
 */
class Migrator(private val store: JsonFileStore, private val target: Int, private val steps: List<Migration>) {

    data class Result(val from: Int, val to: Int, val applied: List<String>, val error: Throwable? = null) {
        val rolledBack get() = error != null
    }

    fun currentVersion(): Int =
        store.read(SCHEMA) { org.json.JSONObject(it).getInt("version") } ?: if (hasData()) 1 else 0

    private fun hasData() = store.dir.listFiles()?.any { it.isFile && it.name.endsWith(".json") } == true

    fun migrate(): Result {
        val start = currentVersion()
        if (start == 0) { setVersion(target); return Result(0, target, emptyList()) } // fresh install
        if (start >= target) return Result(start, start, emptyList())
        val backup = File(store.dir, "backup-v$start")
        snapshot(backup)
        val applied = mutableListOf<String>()
        var v = start
        return try {
            while (v < target) {
                val step = steps.firstOrNull { it.from == v } ?: error("Thiếu bước migration từ v$v")
                step.run(store)
                applied += "v$v→v${v + 1}: ${step.description}"
                v++
                setVersion(v)
            }
            // keep only this latest backup
            store.dir.listFiles { f -> f.isDirectory && f.name.startsWith("backup-v") && f != backup }
                ?.forEach { it.deleteRecursively() }
            Result(start, v, applied)
        } catch (e: Throwable) {
            restore(backup)
            Result(start, start, applied, e)
        }
    }

    private fun setVersion(v: Int) = store.write(SCHEMA, """{"version":$v}""")

    private fun dataFiles() = store.dir.listFiles { f -> f.isFile && !f.name.endsWith(".tmp") }?.toList() ?: emptyList()

    private fun snapshot(to: File) {
        to.deleteRecursively(); to.mkdirs()
        dataFiles().forEach { it.copyTo(File(to, it.name), overwrite = true) }
    }

    private fun restore(from: File) {
        dataFiles().forEach { it.delete() }
        from.listFiles()?.forEach { it.copyTo(File(store.dir, it.name), overwrite = true) }
    }

    companion object { const val SCHEMA = "schema.json" }
}
