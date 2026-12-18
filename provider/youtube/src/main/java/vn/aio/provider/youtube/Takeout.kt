package vn.aio.provider.youtube

import org.json.JSONArray
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import java.io.File
import java.text.Normalizer
import java.util.zip.ZipInputStream

/**
 * Reads a Google Takeout export of "YouTube và YouTube Music" (the YouTube Data API has no
 * watch-history endpoint, so Takeout is the official way to bring it over). Accepts the whole
 * .zip or a single watch-history file, in English or Vietnamese exports:
 *  - watch history: watch-history.json / .html, "nhật ký xem.html", "lịch sử xem.html"
 *  - YouTube Music library songs: "music library songs.csv"
 *  - subscriptions: subscriptions.csv / "đăng ký.csv"
 * Watch history comes back one item per video, newest first, [Item.count] = times watched;
 * music (YouTube Music plays, library songs, and videos that are plainly songs) as [Kind.SONG].
 */
object Takeout {
    data class Entry(val url: String, val title: String, val channel: String, val channelUrl: String?, val music: Boolean)
    data class Result(val history: List<Item>, val library: List<Item>, val subscriptions: List<Item>)

    private fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC).lowercase()

    fun read(file: File): Result {
        val head = file.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
        if (!(head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte())) return Result(parse(file.readText()), emptyList(), emptyList())
        val entries = ArrayList<Entry>(); val lib = ArrayList<Item>(); val subs = ArrayList<Item>(); val hint = HashSet<String>()
        ZipInputStream(file.inputStream().buffered(), Charsets.UTF_8).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                val n = nfc(e.name); val base = n.substringAfterLast('/')
                when {
                    (base.endsWith(".html") || base.endsWith(".json")) && ("watch-history" in base || "watch history" in base ||
                        "nhật ký xem" in base || "lịch sử xem" in base) -> entries += entries(z.readBytes().toString(Charsets.UTF_8))
                    base.endsWith(".csv") && "music library songs" in base -> lib += librarySongs(z.readBytes().toString(Charsets.UTF_8))
                    base == "subscriptions.csv" || base == "đăng ký.csv" -> subs += subscriptions(z.readBytes().toString(Charsets.UTF_8))
                    // Playlists that are plainly music (imported from Spotify, "nhạc", "chill"…): their videos are songs.
                    base.endsWith(".csv") && ("video trong danh sách phát" in base || base.endsWith("-videos.csv")) &&
                        Regex("spotify|nhạc|music|chill|ballad|lofi|rap|sound|song").containsMatchIn(base) ->
                        csv(z.readBytes().toString(Charsets.UTF_8)).drop(1).mapNotNull { it.firstOrNull()?.trim()?.takeIf { id -> id.length == 11 } }.forEach { hint += it }
                }
            }
        }
        hint += lib.mapNotNull { it.videoId }
        return Result(toItems(entries, hint), lib, subs)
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
    private fun isMusicHeader(h: String) = h.startsWith("YouTube Music") || h == "YouTube Âm nhạc"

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
            out += Entry(url, title, sub?.optString("name").orEmpty(), sub?.optString("url")?.ifBlank { null }, isMusicHeader(o.optString("header")))
        }
        return out
    }

    private val headerRe = Regex("""mdl-typography--title">([^<]*)""")
    private val linkRe = Regex("""<a href="([^"]+)">([^<]*)</a>""")

    /** HTML export: one "outer-cell" per entry; split with indexOf (files can be tens of MB). */
    private fun html(text: String): List<Entry> {
        val out = ArrayList<Entry>()
        val mark = "<div class=\"outer-cell"
        var i = text.indexOf(mark)
        while (i >= 0) {
            val next = text.indexOf(mark, i + mark.length)
            val cell = text.substring(i, if (next < 0) text.length else next)
            i = next
            if (cell.contains("Google Ads") || cell.contains("Quảng cáo")) continue
            val header = headerRe.find(cell)?.groupValues?.get(1)?.trim().orEmpty()
            val links = linkRe.findAll(cell).map { it.groupValues[1].replace("&amp;", "&") to unescape(it.groupValues[2]) }.toList()
            val video = links.firstOrNull { it.first.contains("watch?v=") } ?: continue
            if (video.second.isBlank() || video.second.startsWith("https://")) continue
            val ch = links.firstOrNull { it.first.contains("/channel/") || it.first.contains("/@") }
            out += Entry(video.first, video.second, ch?.second.orEmpty(), ch?.first, isMusicHeader(header))
        }
        return out
    }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&emsp;", " ").trim()

    // ---------- CSV ----------

    internal fun csv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>(); var row = ArrayList<String>(); val f = StringBuilder(); var q = false; var k = 0
        val t = text.removePrefix("\uFEFF")
        while (k < t.length) {
            val c = t[k]
            when {
                q && c == '"' && k + 1 < t.length && t[k + 1] == '"' -> { f.append('"'); k++ }
                c == '"' -> q = !q
                !q && c == ',' -> { row += f.toString(); f.clear() }
                !q && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && k + 1 < t.length && t[k + 1] == '\n') k++
                    row += f.toString(); f.clear(); if (row.any { it.isNotEmpty() }) rows += row; row = ArrayList()
                }
                else -> f.append(c)
            }
            k++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row += f.toString(); if (row.any { it.isNotEmpty() }) rows += row }
        return rows
    }

    /** "music library songs.csv": video id, song, album, artist 1… → songs. */
    internal fun librarySongs(text: String): List<Item> = csv(text).drop(1).mapNotNull { r ->
        val id = r.getOrNull(0)?.trim()?.takeIf { it.length == 11 } ?: return@mapNotNull null
        val title = r.getOrNull(1)?.trim()?.trim('\'', '|', ' ').orEmpty().ifBlank { return@mapNotNull null }
        val artists = r.drop(3).map { it.trim() }.filter { it.isNotEmpty() }
        Item("https://music.youtube.com/watch?v=$id", title, author = artists.take(2).joinToString(", "),
            thumb = "https://i.ytimg.com/vi/$id/hqdefault.jpg", kind = Kind.SONG)
    }

    /** subscriptions: channel id, url, title → channels. */
    internal fun subscriptions(text: String): List<Item> = csv(text).drop(1).mapNotNull { r ->
        val id = r.getOrNull(0)?.trim()?.takeIf { it.startsWith("UC") } ?: return@mapNotNull null
        Item("https://www.youtube.com/channel/$id", r.getOrNull(2)?.trim().orEmpty(), kind = Kind.CHANNEL)
    }

    // ---------- what is music ----------

    /** Unmistakable: these win even when the title also has words like "PC" or "test" (PC is an artist). */
    private val definite = Regex("""(?i)(official\s+(music\s+)?video|official\s+(audio|mv|lyric|visuali[sz]er|track)|\bM/?V\b|lyrics?\b|lyric video|\baudio\b|karaoke|visuali[sz]er|music video|\bft\.|\bfeat\.?\b|\bprod\.?\b|vietsub|pinyin|\(với )""")
    /** Likely music unless the title is plainly something else. */
    private val strong = Regex("""(?i)(live stage|performance|\bremix\b|\bcover\b|lo-?fi|slowed|speed ?up|\bbeat\b|\bost\b|\bacoustic\b|playlist|mixtape|\bEP\b|\balbum\b|\bmashup\b|\bstage\b|extended version|\s[xX]\s)""")
    private val notMusic = Regex("""(?i)(review|vlog|tập\s*\d|\bep\.?\s*\d|trailer|reaction|hướng dẫn|tutorial|gameplay|unbox|podcast|tin tức|\bphim\b|highlight|bóng đá|\bvs\b|livestream|cách |mẹo|kinh nghiệm|giải thích|top \d|#shorts|how to|guide|\bfix\b|build|setting|đánh giá|vụ án|kỳ án|windows|iphone|ipad|android|\bfps\b|\bgame|thầy|môn |bài \d|chương|lớp \d|steam|rtx|hack|cheat|install|ielts|tiếng anh|luyện|\banime\b|\bedit\b)""")
    private val artistDash = Regex("""^\s*[^|\[\]()\-–]{2,32}\s[-–‣]\s[^|]{2,45}""")

    /** A title on its own that is plainly a song (used for videos recorded without a category). */
    fun looksLikeMusic(title: String, channel: String): Boolean =
        channel.endsWith(" - Topic") || channel.contains("VEVO", true) || definite.containsMatchIn(title) ||
            (strong.containsMatchIn(title) && !notMusic.containsMatchIn(title))

    private fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace('đ', 'd').replace('Đ', 'D')
        .lowercase().replace(Regex("\\b(official|music|tv|channel|records?|entertainment)\\b"), "").replace(Regex("[^a-z0-9]"), "")

    internal fun toItems(entries: List<Entry>, musicIds: Set<String> = emptySet()): List<Item> {
        val counts = HashMap<String, Int>()
        val first = LinkedHashMap<String, Entry>()
        for (e in entries) {
            val id = Regex("[?&]v=([A-Za-z0-9_-]{11})").find(e.url)?.groupValues?.get(1) ?: continue
            counts[id] = (counts[id] ?: 0) + 1
            first.putIfAbsent(id, e)
        }
        // Pass 1: clear signals. Pass 2: the channel's other videos and "Artist - Song" titles.
        val base = first.filter { (id, e) -> e.music || id in musicIds || looksLikeMusic(e.title, e.channel) }.keys
        val byChannel = first.entries.groupBy({ it.value.channel }, { it.key })
        val share = byChannel.mapValues { (_, ids) -> ids.count { it in base }.toDouble() / ids.size }
        fun music(id: String, e: Entry): Boolean {
            if (id in base) return true
            if (notMusic.containsMatchIn(e.title)) return false
            val n = byChannel[e.channel]?.size ?: 0; val sh = share[e.channel] ?: 0.0
            if (e.channel.isNotBlank() && n >= 2 && sh >= 0.5) return true
            val m = artistDash.find(e.title) ?: return false
            val sides = e.title.split(Regex("\\s[-–‣]\\s"), 2).map(::fold)
            val ch = fold(e.channel)
            if (ch.length >= 3 && sides.any { it == ch || (it.length >= 3 && (ch.startsWith(it) || it.startsWith(ch))) }) return true
            return m.value.isNotEmpty() && (n <= 2 || sh >= 0.3)
        }
        return first.map { (id, e) ->
            val isMusic = music(id, e)
            Item(
                url = if (isMusic) "https://music.youtube.com/watch?v=$id" else "https://www.youtube.com/watch?v=$id",
                title = e.title, author = e.channel.removeSuffix(" - Topic"), authorUrl = e.channelUrl,
                thumb = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                kind = if (isMusic) Kind.SONG else Kind.VIDEO, count = counts[id]!!.toLong(),
            )
        }
    }
}
