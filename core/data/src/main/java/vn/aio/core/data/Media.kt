package vn.aio.core.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeout
import vn.aio.core.model.ChannelData
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.LyricLine
import vn.aio.core.model.Paged
import vn.aio.core.model.PlaylistData
import vn.aio.core.model.Row
import vn.aio.core.model.TitleDetails
import vn.aio.core.provider.AppError
import vn.aio.core.provider.Capability
import vn.aio.core.provider.MediaProvider
import vn.aio.core.provider.SearchScope
import vn.aio.core.provider.Section

/**
 * The single data entry point for the UI ("unified repository"). Screens ask for a section, a
 * search, details or a collection; this object fans out to the registered providers, isolates
 * their failures, merges rows in a fixed editorial order and adds the local rows (continue
 * watching, my list). UI code never talks to a provider directly.
 */
object Media {
    private val providers = MutableStateFlow<List<MediaProvider>>(emptyList())

    /** Errors from the last section load, per provider id (Diagnostics + error states). */
    val lastErrors = MutableStateFlow<Map<String, AppError>>(emptyMap())

    var providerTimeoutMs = 20_000L

    fun register(vararg p: MediaProvider) {
        providers.value = (providers.value.filter { old -> p.none { it.id == old.id } } + p)
    }

    fun all(): List<MediaProvider> = providers.value
    fun provider(id: String) = providers.value.firstOrNull { it.id == id }

    /** The provider that owns [item]. */
    fun owner(item: Item): MediaProvider =
        providers.value.firstOrNull { it.handles(item) } ?: throw AppError.Unsupported("Nguồn của nội dung này")

    /** Editorial order per section (Netflix-style Home). Unknown row ids keep their order after these. */
    internal val order: Map<Section, List<String>> = mapOf(
        Section.HOME to listOf(
            LOCAL_CONTINUE, FOR_YOU_BECAUSE, "$FOR_YOU_GENRE:0", "cinemeta:movie:popular", "$FOR_YOU_GENRE:1", "cinemeta:series:popular", "youtube:for-you",
            "cinemeta:movie:new", "cinemeta:movie:action", "cinemeta:series:anime", "cinemeta:movie:top-rated",
            "youtube:subscriptions", "ytmusic:trending", LOCAL_MY_LIST,
        ),
        Section.YOUTUBE to listOf(LOCAL_CONTINUE),
    )

    /**
     * Rows for a section from every provider that has some. A failing or slow provider is skipped
     * (its error is kept in [lastErrors]); only when nothing at all comes back is an error thrown.
     */
    suspend fun section(section: Section, page: Int = 0): List<Row> = coroutineScope {
        Library.ready.await()
        val personal = if (section == Section.HOME && page == 0)
            async { runCatching { withTimeout(providerTimeoutMs) { forYouTitles() } }.getOrDefault(emptyList()) } else null
        val results = providers.value.map { p ->
            async {
                p.id to runCatching { withTimeout(providerTimeoutMs) { p.rows(section, page) } }
            }
        }.awaitAll()
        val errs = results.mapNotNull { (id, r) -> r.exceptionOrNull()?.let { id to AppError.from(it) } }.toMap()
        if (page == 0) lastErrors.value = errs else lastErrors.value = lastErrors.value + errs
        val rows = results.flatMap { it.second.getOrDefault(emptyList()) } + (if (page == 0) localRows(section) else emptyList()) +
            (personal?.await() ?: emptyList())
        val merged = arrange(section, rows.filter { it.items.isNotEmpty() })
        if (merged.isEmpty() && page == 0) errs.values.firstOrNull()?.let { throw it }
        merged
    }

    /** Most extra pages a screen asks for after page 0. */
    const val MAX_PAGES = 4

    internal fun arrange(section: Section, rows: List<Row>): List<Row> {
        val o = order[section] ?: return rows
        val known = o.mapNotNull { id -> rows.firstOrNull { it.id == id } }
        return known + rows.filter { r -> o.none { it == r.id } }
    }

    private fun localRows(section: Section): List<Row> = when (section) {
        Section.HOME -> listOfNotNull(
            Row("Tiếp tục xem", Library.continueWatching().map { it.first }.filter { it.isTitle }, id = LOCAL_CONTINUE, source = "local"),
            Row("Danh sách của tôi", Library.watchlist.value.filter { it.isTitle }, id = LOCAL_MY_LIST, source = "local"),
        )
        Section.MOVIES -> listOf(Row("Danh sách của tôi", Library.watchlist.value.filter { it.kind == Kind.MOVIE }, id = LOCAL_MY_LIST, source = "local"))
        Section.SERIES -> listOf(Row("Danh sách của tôi", Library.watchlist.value.filter { it.kind == Kind.SERIES }, id = LOCAL_MY_LIST, source = "local"))
        else -> emptyList()
    }

    // ---------------- search ----------------

    suspend fun search(query: String, scope: SearchScope): List<Row> = coroutineScope {
        providers.value.filter { Capability.SEARCH in it.capabilities }
            .map { p -> async { runCatching { p.search(query, scope) }.getOrDefault(emptyList()) } }
            .awaitAll().flatten().filter { it.items.isNotEmpty() }
    }

    /** Endless video search from the first provider that pages for [scope]. */
    suspend fun searchPaged(query: String, scope: SearchScope = SearchScope.VIDEOS): Paged {
        var last: Throwable? = null
        for (p in providers.value.filter { Capability.SEARCH in it.capabilities }) {
            try { p.searchPaged(query, scope)?.let { return it } } catch (e: Throwable) { last = e }
        }
        throw last?.let { AppError.from(it) } ?: AppError.Unsupported("Tìm kiếm")
    }

    suspend fun suggestions(query: String): List<String> =
        providers.value.firstOrNull { Capability.SUGGESTIONS in it.capabilities }
            ?.let { runCatching { it.suggestions(query) }.getOrNull() } ?: emptyList()

    // ---------------- item-level ----------------

    /** Grid page from the first provider that can browse (Cinemeta). */
    suspend fun catalogPage(q: vn.aio.core.model.CatalogQuery, skip: Int): List<Item> =
        providers.value.firstOrNull { it.genres(q.kind).isNotEmpty() }?.let { call { it.catalogPage(q, skip) } } ?: emptyList()

    fun genres(kind: Kind): List<Pair<String, String>> = providers.value.firstNotNullOfOrNull { p -> p.genres(kind).ifEmpty { null } } ?: emptyList()

    suspend fun details(item: Item): TitleDetails = call { owner(item).details(item) }
    suspend fun comments(item: Item): vn.aio.core.model.CommentPage? = call { owner(item).comments(item) }
    suspend fun playlist(item: Item): PlaylistData = call { owner(item).playlist(item) }
    suspend fun channel(item: Item): ChannelData = call { owner(item).channel(item) }

    suspend fun lyrics(item: Item): List<LyricLine>? =
        providers.value.filter { Capability.LYRICS in it.capabilities }.firstNotNullOfOrNull {
            runCatching { it.lyrics(item) }.getOrNull()
        }

    /** Every provider's streams for [item], playable ones first (P4/P6). */
    suspend fun streams(item: Item): List<vn.aio.core.model.StreamOption> = coroutineScope {
        providers.value.filter { Capability.PLAYBACK in it.capabilities }
            .map { p -> async { runCatching { withTimeout(providerTimeoutMs) { p.streams(item) } }.getOrDefault(emptyList()) } }
            .awaitAll().flatten().sortedBy { it.unsupported != null }
    }

    /**
     * Fills in what a title from a watch history lacks (description, backdrop, logo, genres,
     * rating, trailer) from its metadata provider; keeps its own url and title (episode). The
     * richer copy is saved back to the library, so it is fetched only once.
     */
    private val enriched = java.util.concurrent.ConcurrentHashMap<String, Item>()
    suspend fun enrich(item: Item): Item {
        if (!item.isTitle || (item.description != null && item.backdrop != null)) return item
        enriched[item.key]?.let { return it }
        val d = runCatching { details(item) }.getOrNull() ?: return item
        val ep = Regex(""":(\d+):(\d+)$""").find(item.url)?.let { m -> d.episodes.firstOrNull { it.season == m.groupValues[1].toInt() && it.episode == m.groupValues[2].toInt() } }
        val full = item.copy(
            thumb = item.thumb ?: d.item.thumb, backdrop = item.backdrop ?: d.item.backdrop, logo = item.logo ?: d.item.logo,
            description = item.description ?: ep?.overview ?: d.item.description, year = item.year ?: d.item.year,
            rating = item.rating ?: d.item.rating, genres = item.genres ?: d.item.genres, runtime = item.runtime ?: d.item.runtime,
            trailerYt = item.trailerYt ?: d.item.trailerYt ?: d.trailers.firstOrNull(),
        )
        enriched[item.key] = full
        Library.refresh(full)
        return full
    }

    /** External subtitles from every provider that offers them, de-duplicated by URL. */
    suspend fun subtitles(item: Item): List<vn.aio.core.model.SubtitleRef> = coroutineScope {
        providers.value.filter { Capability.SUBTITLES in it.capabilities }
            .map { p -> async { runCatching { withTimeout(8_000) { p.subtitles(item) } }.getOrDefault(emptyList()) } }
            .awaitAll().flatten().distinctBy { it.url }
    }

    private suspend fun <T> call(block: suspend () -> T): T =
        try { block() } catch (e: Throwable) { throw AppError.from(e) }

    const val LOCAL_CONTINUE = "local:continue"
    const val FOR_YOU_BECAUSE = "local:foryou:because"
    const val FOR_YOU_GENRE = "local:foryou:genre"

    /**
     * Film suggestions from what was watched (here and synced from Stremio): the viewer's favourite
     * genres (recent titles count more) become rows of top titles in those genres, and the newest
     * title gets "Vì bạn đã xem …" (same kind, ranked by shared genres). Watched titles are left out.
     */
    suspend fun forYouTitles(): List<Row> = coroutineScope {
        val watched = Library.history.value.filter { it.isTitle }.distinctBy { titleKey(it) }.take(24)
        if (watched.isEmpty()) return@coroutineScope emptyList()
        val rich = watched.take(10).map { async { runCatching { enrich(it) }.getOrDefault(it) } }.awaitAll() + watched.drop(10)
        val ratings = Library.ratings.value
        val disliked = ratings.filterValues { it < 0 }.keys
        val seen = Library.history.value.filter { it.isTitle }.map { titleKey(it) }.toSet() + disliked
        val score = HashMap<String, Double>()
        // Liked titles count double, disliked ones push their genres down.
        rich.forEachIndexed { i, t ->
            val w = when (ratings[t.key]) { 1 -> 2.0; -1 -> -1.0; else -> 1.0 }
            genresOf(t).forEach { g -> score[g] = (score[g] ?: 0.0) + w / (1 + i * 0.15) }
        }
        val kindOf = rich.groupingBy { it.kind }.eachCount()
        val mainKind = if ((kindOf[Kind.SERIES] ?: 0) > (kindOf[Kind.MOVIE] ?: 0)) Kind.SERIES else Kind.MOVIE
        val topGenres = score.entries.sortedByDescending { it.value }.map { it.key }.take(2)
        val rows = ArrayList<Row>()
        val genreRows = topGenres.mapIndexed { i, g ->
            async {
                val kind = if (i == 0) mainKind else if (mainKind == Kind.MOVIE) Kind.SERIES else Kind.MOVIE
                val list = runCatching { catalogPage(vn.aio.core.model.CatalogQuery(kind, "top", g), 0) }.getOrDefault(emptyList())
                    .filter { titleKey(it) !in seen }
                val label = genres(kind).firstOrNull { it.first == g }?.second ?: g
                Row("${if (kind == Kind.SERIES) "Phim bộ" else "Phim"} $label bạn có thể thích", list, id = "$FOR_YOU_GENRE:$i", source = "local")
            }
        }
        val last = rich.firstOrNull { genresOf(it).isNotEmpty() }
        val because = last?.let { t ->
            async {
                val g = genresOf(t)
                val pool = runCatching { catalogPage(vn.aio.core.model.CatalogQuery(t.kind, "top", g.first()), 0) }.getOrDefault(emptyList()) +
                    (g.getOrNull(1)?.let { runCatching { catalogPage(vn.aio.core.model.CatalogQuery(t.kind, "top", it), 0) }.getOrNull() } ?: emptyList())
                val ranked = pool.filter { titleKey(it) !in seen }.distinctBy { titleKey(it) }
                    .sortedByDescending { c -> genresOf(c).count { it in g } }
                Row("Vì bạn đã xem \"${t.title.substringBefore(" - ").take(40)}\"", ranked.take(30), id = FOR_YOU_BECAUSE, source = "local")
            }
        }
        because?.await()?.let { rows += it }
        rows += genreRows.awaitAll()
        rows.filter { it.items.size >= 5 }
    }

    /**
     * "Phim tương tự": titles of the same kind sharing the most genres with [item] (Cinemeta top
     * lists of its first two genres), best first; the title itself, watched and disliked ones left out.
     */
    suspend fun similar(item: Item): List<Item> = coroutineScope {
        val g = genresOf(enrich(item))
        if (g.isEmpty()) return@coroutineScope emptyList()
        val kind = if (item.kind == Kind.SERIES) Kind.SERIES else Kind.MOVIE
        val pools = g.take(2).map { x -> async { runCatching { catalogPage(vn.aio.core.model.CatalogQuery(kind, "top", x), 0) }.getOrDefault(emptyList()) } }.awaitAll()
        val skip = (Library.history.value.filter { it.isTitle }.map { titleKey(it) } + Library.ratings.value.filterValues { it < 0 }.keys + titleKey(item)).toSet()
        pools.flatten().distinctBy { titleKey(it) }.filter { titleKey(it) !in skip }
            .sortedByDescending { c -> genresOf(c).count { it in g } }.take(24)
    }

    /** A title's identity without the episode part (series: "cinemeta:series:tt1:2:5" → the series). */
    private fun titleKey(i: Item) = Regex("""^(cinemeta:\w+:[^:]+)""").find(i.url)?.groupValues?.get(1) ?: i.key
    private fun genresOf(i: Item) = i.genres?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
    const val LOCAL_MY_LIST = "local:my-list"
    const val LOCAL_HISTORY = "local:history"
}
