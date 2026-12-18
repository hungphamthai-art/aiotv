package vn.aio.provider.cinemeta

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import vn.aio.core.model.Episode
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Row
import vn.aio.core.model.TitleDetails
import vn.aio.core.provider.AppError
import vn.aio.core.provider.Capability
import vn.aio.core.provider.MediaProvider
import vn.aio.core.provider.SearchScope
import vn.aio.core.provider.Section
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Movie & series metadata from Cinemeta, Stremio's public metadata add-on: real titles, posters,
 * backdrops, logos, ratings, cast, seasons/episodes and trailers. Metadata only — it serves no
 * video streams; those come from Stremio add-ons the user installs (phase P6).
 */
class CinemetaProvider(
    private val client: OkHttpClient,
    private val base: String = "https://v3-cinemeta.strem.io",
    private val year: () -> String = { java.time.Year.now().value.toString() },
) : MediaProvider {
    override val id = "cinemeta"
    override val name = "Cinemeta"
    override val capabilities = setOf(Capability.CATALOG, Capability.SEARCH, Capability.METADATA)

    override fun handles(item: Item) = item.url.startsWith("cinemeta:")

    private data class Spec(val id: String, val title: String, val type: String, val catalog: String, val genre: String? = null)

    private val movieGenres = listOf(
        "Action" to "Hành động", "Comedy" to "Hài", "Drama" to "Chính kịch", "Thriller" to "Giật gân",
        "Horror" to "Kinh dị", "Sci-Fi" to "Khoa học viễn tưởng", "Romance" to "Tình cảm", "Adventure" to "Phiêu lưu",
        "Crime" to "Hình sự", "Fantasy" to "Giả tưởng", "Mystery" to "Bí ẩn", "Family" to "Gia đình",
        "Animation" to "Hoạt hình", "History" to "Lịch sử", "War" to "Chiến tranh", "Biography" to "Tiểu sử",
        "Sport" to "Thể thao", "Documentary" to "Tài liệu", "Western" to "Viễn Tây",
    )
    private val seriesGenres = listOf(
        "Drama" to "Chính kịch", "Crime" to "Hình sự", "Comedy" to "Hài", "Action" to "Hành động",
        "Thriller" to "Giật gân", "Sci-Fi" to "Khoa học viễn tưởng", "Mystery" to "Bí ẩn", "Fantasy" to "Giả tưởng",
        "Adventure" to "Phiêu lưu", "Romance" to "Tình cảm", "Horror" to "Kinh dị", "Family" to "Gia đình",
        "History" to "Lịch sử", "War" to "Chiến tranh", "Documentary" to "Tài liệu", "Reality-TV" to "Truyền hình thực tế",
        "Talk-Show" to "Talk show", "Game-Show" to "Game show", "Sport" to "Thể thao",
    )

    /** Rows per section and page. Page 0 = what shows first; later pages load while browsing. */
    private fun specs(section: Section, page: Int): List<Spec> {
        val y = year().toInt()
        val pages: List<List<Spec>> = when (section) {
            Section.HOME -> listOf(
                listOf(
                    Spec("movie:popular", "Phổ biến hiện nay", "movie", "top"),
                    Spec("series:popular", "Phim bộ nổi bật", "series", "top"),
                    Spec("movie:new", "Phim mới cập nhật", "movie", "year", "$y"),
                    Spec("movie:action", "Phim hành động", "movie", "top", "Action"),
                    Spec("series:anime", "Anime & hoạt hình", "series", "top", "Animation"),
                    Spec("movie:top-rated", "Đánh giá cao nhất", "movie", "imdbRating"),
                ),
                listOf(
                    Spec("series:new", "Phim bộ mới $y", "series", "year", "$y"),
                    Spec("movie:comedy", "Phim hài", "movie", "top", "Comedy"),
                    Spec("movie:horror", "Phim kinh dị", "movie", "top", "Horror"),
                    Spec("movie:scifi", "Khoa học viễn tưởng", "movie", "top", "Sci-Fi"),
                    Spec("series:crime", "Phim bộ hình sự", "series", "top", "Crime"),
                    Spec("movie:romance", "Phim tình cảm", "movie", "top", "Romance"),
                    Spec("movie:family", "Xem cùng gia đình", "movie", "top", "Family"),
                    Spec("series:top-rated", "Phim bộ đánh giá cao", "series", "imdbRating"),
                    Spec("movie:documentary", "Phim tài liệu", "movie", "top", "Documentary"),
                ),
            )
            Section.MOVIES -> listOf(
                listOf(
                    Spec("movie:popular", "Phim lẻ phổ biến", "movie", "top"),
                    Spec("movie:new", "Phim lẻ mới $y", "movie", "year", "$y"),
                    Spec("movie:top-rated", "Đánh giá cao nhất", "movie", "imdbRating"),
                ) + movieGenres.take(5).map { (g, vi) -> Spec("movie:g:$g", vi, "movie", "top", g) },
                movieGenres.drop(5).take(7).map { (g, vi) -> Spec("movie:g:$g", vi, "movie", "top", g) } +
                    listOf(Spec("movie:y1", "Phim năm ${y - 1}", "movie", "year", "${y - 1}")),
                movieGenres.drop(12).map { (g, vi) -> Spec("movie:g:$g", vi, "movie", "top", g) } +
                    (2..5).map { Spec("movie:y$it", "Phim năm ${y - it}", "movie", "year", "${y - it}") },
            )
            Section.SERIES -> listOf(
                listOf(
                    Spec("series:popular", "Phim bộ phổ biến", "series", "top"),
                    Spec("series:new", "Phim bộ mới $y", "series", "year", "$y"),
                    Spec("series:top-rated", "Đánh giá cao nhất", "series", "imdbRating"),
                ) + seriesGenres.take(5).map { (g, vi) -> Spec("series:g:$g", vi, "series", "top", g) },
                seriesGenres.drop(5).take(7).map { (g, vi) -> Spec("series:g:$g", vi, "series", "top", g) } +
                    listOf(Spec("series:y1", "Phim bộ năm ${y - 1}", "series", "year", "${y - 1}")),
                seriesGenres.drop(12).map { (g, vi) -> Spec("series:g:$g", vi, "series", "top", g) } +
                    (2..4).map { Spec("series:y$it", "Phim bộ năm ${y - it}", "series", "year", "${y - it}") },
            )
            Section.ANIME -> listOf(
                listOf(
                    Spec("series:anime", "Anime & hoạt hình bộ", "series", "top", "Animation"),
                    Spec("movie:animation", "Phim hoạt hình", "movie", "top", "Animation"),
                    Spec("series:anime-top", "Hoạt hình bộ đánh giá cao", "series", "imdbRating", "Animation"),
                    Spec("movie:animation-top", "Phim hoạt hình đánh giá cao", "movie", "imdbRating", "Animation"),
                    Spec("movie:family", "Phim gia đình", "movie", "top", "Family"),
                ),
            )
            else -> emptyList()
        }
        return pages.getOrNull(page) ?: emptyList()
    }

    private val gate = kotlinx.coroutines.sync.Semaphore(6)

    override suspend fun rows(section: Section, page: Int): List<Row> = coroutineScope {
        val specs = specs(section, page)
        val results = specs.map { s ->
            async {
                runCatching {
                    gate.acquire()
                    try { Row(s.title, catalog(s.type, s.catalog, s.genre), id = "cinemeta:${s.id}", source = id) } finally { gate.release() }
                }
            }
        }.awaitAll()
        // Every catalog failing = the service is unreachable: report it instead of an empty screen.
        if (specs.isNotEmpty() && results.all { it.isFailure }) throw AppError.from(results.first().exceptionOrNull()!!)
        results.mapNotNull { it.getOrNull() }.filter { it.items.isNotEmpty() }
    }

    override suspend fun search(query: String, scope: SearchScope): List<Row> {
        if (scope != SearchScope.TITLES) return emptyList()
        return coroutineScope {
            val q = enc(query)
            val m = async { runCatching { list("$base/catalog/movie/top/search=$q.json") }.getOrDefault(emptyList()) }
            val s = async { runCatching { list("$base/catalog/series/top/search=$q.json") }.getOrDefault(emptyList()) }
            listOf(Row("Phim", m.await(), id = "cinemeta:search:movie", source = id),
                Row("Series", s.await(), id = "cinemeta:search:series", source = id)).filter { it.items.isNotEmpty() }
        }
    }

    override suspend fun details(item: Item): TitleDetails {
        val (type, full) = parse(item.url)
        val imdb = full.substringBefore(':') // episode urls carry ":season:episode"
        val m = JSONObject(get("$base/meta/$type/$imdb.json")).optJSONObject("meta") ?: throw AppError.NotFound("Phim")
        return parseMeta(m, item)
    }

    // ---------------- HTTP + cache ----------------

    private val cache = ConcurrentHashMap<String, Pair<Long, List<Item>>>()

    override fun genres(kind: Kind) = when (kind) { Kind.MOVIE -> movieGenres; Kind.SERIES -> seriesGenres; else -> emptyList() }

    override suspend fun catalogPage(q: vn.aio.core.model.CatalogQuery, skip: Int): List<Item> {
        val type = if (q.kind == Kind.SERIES) "series" else "movie"
        val genre = if (q.sort == "year") q.year else q.genre
        return catalog(type, q.sort, genre, skip)
    }

    suspend fun catalog(type: String, catalog: String = "top", genre: String? = null, skip: Int = 0): List<Item> {
        val extras = listOfNotNull(genre?.let { "genre=${enc(it)}" }, if (skip > 0) "skip=$skip" else null).joinToString("&")
        val url = if (extras.isEmpty()) "$base/catalog/$type/$catalog.json" else "$base/catalog/$type/$catalog/$extras.json"
        cache[url]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000 }?.let { return it.second }
        return list(url).also { cache[url] = System.currentTimeMillis() to it }
    }

    private suspend fun list(url: String): List<Item> = parseCatalog(get(url))

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).header("User-Agent", "AIO-TV").build()).execute().use { r ->
                if (r.code == 404) throw AppError.NotFound()
                if (!r.isSuccessful) throw AppError.Unavailable("Cinemeta trả lỗi ${r.code}. Thử lại sau.")
                r.body.string()
            }
        } catch (e: AppError) { throw e } catch (e: Exception) { throw AppError.from(e) }
    }

    companion object {
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        /** "cinemeta:movie:tt123" → ("movie", "tt123") */
        fun parse(url: String): Pair<String, String> {
            val p = url.removePrefix("cinemeta:").split(":")
            return p[0] to p.drop(1).joinToString(":")
        }

        fun parseCatalog(json: String): List<Item> {
            val arr = JSONObject(json).optJSONArray("metas") ?: JSONArray()
            return List(arr.length()) { arr.optJSONObject(it) }.mapNotNull { it?.let(::toItem) }
        }

        fun parseMeta(m: JSONObject, fallback: Item): TitleDetails {
            val base = toItem(m) ?: fallback
            val eps = m.optJSONArray("videos")?.let { a ->
                List(a.length()) { a.getJSONObject(it) }.mapNotNull { v ->
                    val se = v.optInt("season", -1); val ep = v.optInt("episode", v.optInt("number", -1))
                    if (se <= 0 || ep <= 0) null else Episode(
                        se, ep, v.optString("name").ifEmpty { v.optString("title").ifEmpty { "Tập $ep" } },
                        v.optString("overview").ifEmpty { v.optString("description") }.ifEmpty { null },
                        v.optString("thumbnail").ifEmpty { null }, v.optString("released").take(10).ifEmpty { null },
                    )
                }.sortedWith(compareBy({ it.season }, { it.episode }))
            } ?: emptyList()
            return TitleDetails(
                item = base,
                cast = strings(m.optJSONArray("cast")).take(8),
                director = strings(m.optJSONArray("director")).take(3),
                episodes = eps,
                trailers = trailerIds(m),
            )
        }

        private fun strings(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { a.optString(it) }.filter { it.isNotBlank() }

        private fun trailerIds(m: JSONObject): List<String> {
            val out = mutableListOf<String>()
            m.optJSONArray("trailerStreams")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optString("ytId")?.takeIf { it.isNotBlank() }?.let(out::add) }
            m.optJSONArray("trailers")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optString("source")?.takeIf { it.length == 11 }?.let(out::add) }
            return out.distinct()
        }

        fun toItem(o: JSONObject): Item? {
            val id = o.optString("imdb_id").ifEmpty { o.optString("id") }
            val name = o.optString("name")
            if (id.isBlank() || name.isBlank()) return null
            val type = o.optString("type").ifEmpty { "movie" }
            val genres = strings(o.optJSONArray("genres")).ifEmpty { strings(o.optJSONArray("genre")) }
            return Item(
                url = "cinemeta:$type:$id",
                title = name,
                thumb = o.optString("poster").ifEmpty { null },
                kind = if (type == "series") Kind.SERIES else Kind.MOVIE,
                backdrop = o.optString("background").ifEmpty { null },
                logo = o.optString("logo").ifEmpty { null },
                description = o.optString("description").ifEmpty { null },
                year = o.optString("releaseInfo").ifEmpty { o.optString("year") }.ifEmpty { null },
                rating = o.optString("imdbRating").ifEmpty { null },
                genres = genres.take(2).joinToString(", ").ifEmpty { null },
                runtime = o.optString("runtime").ifEmpty { null },
                trailerYt = trailerIds(o).firstOrNull(),
            )
        }
    }
}
