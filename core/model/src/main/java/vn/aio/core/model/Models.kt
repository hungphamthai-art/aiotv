package vn.aio.core.model

import androidx.compose.runtime.Immutable
import org.json.JSONObject

/**
 * AIO TV shared data model. Every provider (YouTube, YouTube Music, Cinemeta/Stremio, later
 * Jellyfin, Subsonic, radio, local files) maps its own data into these types, so the UI and the
 * local library never depend on a provider's SDK.
 */
enum class Kind { VIDEO, SONG, PLAYLIST, ALBUM, CHANNEL, ARTIST, MOVIE, SERIES }

@Immutable
data class Item(
    /** Provider-specific locator. YouTube: a youtube.com URL. Cinemeta: "cinemeta:movie:tt123". */
    val url: String,
    val title: String,
    val author: String = "",
    val authorUrl: String? = null,
    val thumb: String? = null,
    val duration: Long = -1,
    val kind: Kind = Kind.VIDEO,
    val views: Long = -1,
    val uploaded: String? = null,
    val isLive: Boolean = false,
    val count: Long = -1,
    // Movies & series
    val backdrop: String? = null,
    val logo: String? = null,
    val description: String? = null,
    val year: String? = null,
    val rating: String? = null,
    val genres: String? = null,
    val runtime: String? = null,
    val trailerYt: String? = null,
) {
    val isTitle get() = kind == Kind.MOVIE || kind == Kind.SERIES
    val isStream get() = kind == Kind.VIDEO || kind == Kind.SONG
    val isMusic get() = kind == Kind.SONG || kind == Kind.ALBUM || kind == Kind.ARTIST
    val videoId: String?
        get() = Regex("[?&]v=([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)
            ?: Regex("youtu\\.be/([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)
            ?: Regex("/(?:shorts|live|embed)/([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)

    /** Identity used for de-duplication, progress and favourites (music and normal links of one video match). */
    val key: String get() = videoId ?: url

    fun toJson(): JSONObject = JSONObject().apply {
        put("url", url); put("title", title); put("author", author)
        put("authorUrl", authorUrl ?: ""); put("thumb", thumb ?: ""); put("duration", duration)
        put("kind", kind.name); put("views", views); put("uploaded", uploaded ?: "")
        put("live", isLive); put("count", count)
        put("backdrop", backdrop ?: ""); put("logo", logo ?: ""); put("desc", description ?: "")
        put("year", year ?: ""); put("rating", rating ?: ""); put("genres", genres ?: "")
        put("runtime", runtime ?: ""); put("trailer", trailerYt ?: "")
    }

    companion object {
        /** Reads every format written since Sóng 1.0.0 (missing fields fall back to defaults). */
        fun fromJson(o: JSONObject) = Item(
            url = o.getString("url"),
            title = o.optString("title"),
            author = o.optString("author"),
            authorUrl = o.optString("authorUrl").ifEmpty { null },
            thumb = o.optString("thumb").ifEmpty { null },
            duration = o.optLong("duration", -1),
            kind = runCatching { Kind.valueOf(o.optString("kind")) }.getOrDefault(Kind.VIDEO),
            views = o.optLong("views", -1),
            uploaded = o.optString("uploaded").ifEmpty { null },
            isLive = o.optBoolean("live"),
            count = o.optLong("count", -1),
            backdrop = o.optString("backdrop").ifEmpty { null },
            logo = o.optString("logo").ifEmpty { null },
            description = o.optString("desc").ifEmpty { null },
            year = o.optString("year").ifEmpty { null },
            rating = o.optString("rating").ifEmpty { null },
            genres = o.optString("genres").ifEmpty { null },
            runtime = o.optString("runtime").ifEmpty { null },
            trailerYt = o.optString("trailer").ifEmpty { null },
        )

        fun cleanArtist(s: String) = s.removeSuffix(" - Topic").trim()
    }
}

/** A horizontal row. [id] is stable ("cinemeta:movie:top") so the repository can order rows from many providers. */
@Immutable
data class Row(
    val title: String,
    val items: List<Item>,
    val big: Boolean = false,
    val id: String = title,
    val source: String = "",
)

/** A list of items plus a way to load more. */
class Paged(val items: List<Item>, val more: (suspend () -> Paged)?)

data class ChannelData(
    val item: Item,
    val banner: String?,
    val description: String,
    val videos: Paged,
    val playlists: List<Item>,
)

data class PlaylistData(val item: Item, val items: Paged)

data class Episode(
    val season: Int, val episode: Int, val title: String,
    val overview: String?, val thumb: String?, val released: String?,
)

/** Full information for a movie or series. */
data class TitleDetails(
    val item: Item, val cast: List<String>, val director: List<String>,
    val episodes: List<Episode>, val trailers: List<String>,
)

/** A lyric line; [words] = (start ms, word) when the source times each word (enhanced LRC). */
data class LyricLine(val timeMs: Long, val text: String, val words: List<Pair<Long, String>>? = null)

/**
 * A browse query for the "Khám phá" grid: type (MOVIE/SERIES), sort ("top", "year", "imdbRating"),
 * optional genre and, for sort = "year", the year.
 */
data class CatalogQuery(val kind: Kind, val sort: String = "top", val genre: String? = null, val year: String? = null)

/** One comment (YouTube); [likes] is the text the site shows ("1,2 N"). */
data class Comment(
    val author: String, val avatar: String?, val text: String, val likes: String, val date: String?,
    val pinned: Boolean = false, val hearted: Boolean = false, val replies: Int = 0,
)

class CommentPage(val items: List<Comment>, val more: (suspend () -> CommentPage)?)

/** An external subtitle file offered with a stream. */
data class SubtitleRef(val url: String, val lang: String, val label: String = lang)

/**
 * One playable source for an item (P4 universal player): a direct HTTP(S) URL (progressive, HLS,
 * DASH) with optional request headers and subtitles. [unsupported] explains why an option cannot
 * be played here (e.g. a torrent), so the UI can show it honestly instead of failing.
 */
data class StreamOption(
    val url: String,
    val title: String,
    val description: String? = null,
    val source: String = "",
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<SubtitleRef> = emptyList(),
    val unsupported: String? = null,
)

/** Watch progress for one item: position, duration, last update (ms). */
data class Progress(val pos: Long, val dur: Long, val at: Long) {
    val fraction get() = if (dur > 0) pos.toFloat() / dur else 0f
    val resumable get() = pos > 30_000 && fraction in 0.03f..0.95f
}

fun formatDuration(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatCount(n: Long): String = when {
    n < 0 -> ""
    n >= 1_000_000_000 -> "%.1f tỷ".format(n / 1e9).replace(".0 ", " ")
    n >= 1_000_000 -> "%.1f Tr".format(n / 1e6).replace(".0 ", " ")
    n >= 1_000 -> "%.0f N".format(n / 1e3)
    else -> n.toString()
}

/**
 * Upload time as people read it: "3 giờ trước", "2 tuần trước". ISO dates from the YouTube API /
 * Takeout ("2026-12-17T09:09:13+00:00") are converted; text that already reads well is kept.
 */
fun uploadedLabel(raw: String?, now: Long = System.currentTimeMillis()): String? {
    if (raw.isNullOrBlank()) return null
    val ms = runCatching { java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.Instant.parse(raw).toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.LocalDate.parse(raw.take(10)).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
            ?.takeIf { raw.length <= 10 || raw[10] == 'T' }
        ?: return englishAgo(raw) ?: raw
    val sec = ((now - ms) / 1000).coerceAtLeast(0)
    return when {
        sec < 60 -> "vừa xong"
        sec < 3600 -> "${sec / 60} phút trước"
        sec < 86_400 -> "${sec / 3600} giờ trước"
        sec < 7 * 86_400 -> "${sec / 86_400} ngày trước"
        sec < 30 * 86_400 -> "${sec / (7 * 86_400)} tuần trước"
        sec < 365 * 86_400 -> "${sec / (30 * 86_400)} tháng trước"
        else -> "${sec / (365 * 86_400)} năm trước"
    }
}

private val agoRx = Regex("""(\d+)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?|days?|weeks?|wks?|months?|mos?|years?|yrs?)\s*ago""", RegexOption.IGNORE_CASE)

/** "7 yr ago", "2 weeks ago", "Streamed 3 days ago" (YouTube's English text) → "7 năm trước"… */
private fun englishAgo(raw: String): String? {
    val m = agoRx.find(raw) ?: return null
    val n = m.groupValues[1]
    val u = m.groupValues[2].lowercase()
    val vi = when {
        u.startsWith("sec") -> "giây"; u.startsWith("min") -> "phút"; u.startsWith("h") -> "giờ"; u.startsWith("d") -> "ngày"
        u.startsWith("w") -> "tuần"; u.startsWith("mo") -> "tháng"; u.startsWith("y") -> "năm"; else -> return null
    }
    val live = raw.contains("stream", ignoreCase = true)
    return (if (live) "Phát trực tiếp " else "") + "$n $vi trước"
}

fun Item.subtitle(): String = buildList {
    if (author.isNotBlank()) add(author)
    if (isLive) add("● TRỰC TIẾP")
    else {
        if (views > 0 && kind == Kind.VIDEO) add("${formatCount(views)} lượt xem")
        if (kind == Kind.VIDEO) uploadedLabel(uploaded)?.let { add(it) }
    }
    if ((kind == Kind.PLAYLIST || kind == Kind.ALBUM) && count > 0) add("$count bài")
    if ((kind == Kind.CHANNEL || kind == Kind.ARTIST) && count > 0) add("${formatCount(count)} người đăng ký")
    if (isTitle) {
        year?.let { add(it) }
        genres?.let { add(GenreVi.list(it)) }
        runtime?.let { add(it) }
    }
}.joinToString(" • ")
