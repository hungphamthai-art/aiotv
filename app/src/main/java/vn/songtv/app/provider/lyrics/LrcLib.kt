package vn.songtv.app.provider.lyrics

import vn.aio.core.designsystem.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.LyricLine
import vn.aio.core.provider.Capability
import vn.aio.core.provider.MediaProvider
import vn.songtv.app.net.Net
import java.net.URLEncoder

/** Lyrics-only provider: LRCLib (synced when available). Owns no items. */
class LrcLibProvider : MediaProvider {
    override val id = "lrclib"
    override val name = "LRCLib"
    override val capabilities = setOf(Capability.LYRICS)
    override fun handles(item: Item) = false
    override suspend fun lyrics(item: Item): List<LyricLine>? = Lyrics.find(item)
}

/** Lyrics from LRCLib (synced when available). */
object Lyrics {
    /** Thread-safe cache; an empty list marks "looked up, nothing found". */
    private val cache = java.util.concurrent.ConcurrentHashMap<String, List<LyricLine>>()

    fun cleanTitle(t: String): String = t
        .replace(Regex("(?i)\\s*[\\(\\[](official|lyric|lyrics|audio|video|mv|m/v|visualizer|hd|4k|live|karaoke|music video|official music video|official video|official audio)[^\\)\\]]*[\\)\\]]"), "")
        .replace(Regex("(?i)\\s*\\|.*$"), "")
        .replace(Regex("(?i)\\s+(ft\\.|feat\\.).*$"), "")
        .trim()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    suspend fun find(item: Item): List<LyricLine>? = withContext(Dispatchers.IO) {
        cache[item.key]?.let { return@withContext it.ifEmpty { null } }
        var title = cleanTitle(item.title)
        var artist = item.author
        // "Artist - Title" style video names
        if (item.kind == Kind.VIDEO && title.contains(" - ")) {
            artist = title.substringBefore(" - ").trim(); title = title.substringAfter(" - ").trim()
        }
        val result = runCatching {
            val dur = if (item.duration > 0) "&duration=${item.duration}" else ""
            val exact = Net.getText("https://lrclib.net/api/get?track_name=${enc(title)}&artist_name=${enc(artist)}$dur")
                ?.let { JSONObject(it) }
            val obj = exact?.takeIf { it.optString("syncedLyrics").isNotBlank() || it.optString("plainLyrics").isNotBlank() }
                ?: Net.getText("https://lrclib.net/api/search?q=${enc("$artist $title")}")?.let { txt ->
                    val a = JSONArray(txt)
                    val all = List(a.length()) { a.getJSONObject(it) }
                    all.firstOrNull { it.optString("syncedLyrics").isNotBlank() &&
                        (item.duration <= 0 || kotlin.math.abs(it.optDouble("duration", 0.0) - item.duration) < 6) }
                        ?: all.firstOrNull { it.optString("syncedLyrics").isNotBlank() }
                        ?: all.firstOrNull()
                }
            obj?.let { parse(it.optString("syncedLyrics"), it.optString("plainLyrics")) }
        }.getOrNull()
        cache[item.key] = result ?: emptyList()
        result
    }

    internal fun parse(synced: String, plain: String): List<LyricLine>? {
        val re = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")
        if (synced.isNotBlank() && synced != "null") {
            val lines = synced.lines().flatMap { line ->
                val tags = re.findAll(line).toList()
                val text = line.replace(re, "").trim()
                tags.map { m ->
                    val (mm, ss, frac) = m.destructured
                    val ms = mm.toLong() * 60000 + ss.toLong() * 1000 +
                        (frac.padEnd(3, '0').take(3).toLongOrNull() ?: 0)
                    LyricLine(ms, text)
                }
            }.sortedBy { it.timeMs }
            if (lines.isNotEmpty()) return lines
        }
        if (plain.isNotBlank() && plain != "null") return plain.lines().map { LyricLine(-1, it) }
        return null
    }
}
