package vn.aio.provider.youtube

import org.json.JSONArray
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Reads the YouTube watch history from a Google Takeout export ("Lịch sử xem" of YouTube and
 * YouTube Music): watch-history.json, watch-history.html, or the whole Takeout .zip.
 * The YouTube Data API has no watch-history endpoint, so Takeout is the official way to bring it over.
 *
 * Result: one item per video, newest first, with [Item.count] = how many times it was watched.
 * Plays from YouTube Music, and videos that are clearly music, come back as songs.
 */
object Takeout {
    data class Entry(val url: String, val title: String, val channel: String, val channelUrl: String?, val music: Boolean)

    fun read(file: File): List<Item> {
        val head = file.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
        return if (head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) readZip(file.inputStream()) else parse(file.readText())
    }

    private fun readZip(input: InputStream): List<Item> {
        ZipInputStream(input.buffered()).use { z ->
            val found = ArrayList<Entry>()
            while (true) {
                val e = z.nextEntry ?: break
                val n = e.name.lowercase()
                if (!e.isDirectory && (n.endsWith("watch-history.json") || n.endsWith("watch-history.html") ||
                        n.endsWith("lịch sử xem.json") || n.endsWith("lịch sử xem.html"))) {
                    found += entries(z.readBytes().toString(Charsets.UTF_8))
                }
            }
            return toItems(found)
        }
    }

    fun parse(text: String): List<Item> = toItems(entries(text))

    internal fun entries(text: String): List<Entry> =
        if (text.trimStart().startsWith("[")) json(text) else html(text)

    private val prefixes = listOf("Watched ", "Đã xem ", "Listened to ", "Đã nghe ")

    private fun cleanTitle(t: String): String {
        var s = t
        for (p in prefixes) if (s.startsWith(p)) { s = s.removePrefix(p); break }
        return s.trim()
    }

    private fun json(text: String): List<Entry> {
        val a = JSONArray(text)
        val out = ArrayList<Entry>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val url = o.optString("titleUrl").ifBlank { null } ?: continue
            if (!url.contains("watch?v=")) continue
            // Ads watched are listed too ("From Google Ads"): not the viewer's choice.
            val details = o.optJSONArray("details")
            if (details != null && (0 until details.length()).any { details.optJSONObject(it)?.optString("name")?.contains("Ads", true) == true }) continue
            val title = cleanTitle(o.optString("title"))
            if (title.isBlank() || title.startsWith("https://")) continue // removed video
            val sub = o.optJSONArray("subtitles")?.optJSONObject(0)
            out += Entry(url, title, sub?.optString("name").orEmpty(), sub?.optString("url")?.ifBlank { null }, o.optString("header") == "YouTube Music")
        }
        return out
    }

    private val cellRe = Regex("""<div class="outer-cell[\s\S]*?(?=<div class="outer-cell|\z)""")
    private val headerRe = Regex("""mdl-typography--title">([^<]*)""")
    private val linkRe = Regex("""<a href="([^"]+)">([^<]*)</a>""")

    private fun html(text: String): List<Entry> = cellRe.findAll(text).mapNotNull { m ->
        val cell = m.value
        if (cell.contains("Google Ads") || cell.contains("Quảng cáo trên Google")) return@mapNotNull null
        val header = headerRe.find(cell)?.groupValues?.get(1)?.trim().orEmpty()
        val links = linkRe.findAll(cell).map { it.groupValues[1].replace("&amp;", "&") to unescape(it.groupValues[2]) }.toList()
        val video = links.firstOrNull { it.first.contains("watch?v=") } ?: return@mapNotNull null
        if (video.second.isBlank() || video.second.startsWith("https://")) return@mapNotNull null
        val ch = links.firstOrNull { it.first.contains("/channel/") || it.first.contains("/@") }
        Entry(video.first, video.second, ch?.second.orEmpty(), ch?.first, header == "YouTube Music")
    }.toList()

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").trim()

    private val musicTitle = Regex("""(?i)(official\s+(music\s+)?video|official\s+audio|\bM/?V\b|lyrics?\b|lyric video|\baudio\b|karaoke|visualizer|music video|live stage|performance video|\bremix\b|\(cover\)|\bcover\b)""")

    /** A play counts as music when it came from YouTube Music or the video is plainly a song. */
    fun looksLikeMusic(title: String, channel: String): Boolean =
        channel.endsWith(" - Topic") || channel.contains("VEVO", true) || musicTitle.containsMatchIn(title)

    internal fun toItems(entries: List<Entry>): List<Item> {
        val counts = HashMap<String, Int>()
        val first = LinkedHashMap<String, Entry>()
        for (e in entries) {
            val id = Regex("[?&]v=([A-Za-z0-9_-]{11})").find(e.url)?.groupValues?.get(1) ?: continue
            counts[id] = (counts[id] ?: 0) + 1
            first.putIfAbsent(id, e)
        }
        return first.map { (id, e) ->
            val music = e.music || looksLikeMusic(e.title, e.channel)
            Item(
                url = if (music) "https://music.youtube.com/watch?v=$id" else "https://www.youtube.com/watch?v=$id",
                title = e.title, author = e.channel.removeSuffix(" - Topic"), authorUrl = e.channelUrl,
                thumb = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                kind = if (music) Kind.SONG else Kind.VIDEO, count = counts[id]!!.toLong(),
            )
        }
    }
}
