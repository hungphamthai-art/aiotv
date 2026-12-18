package vn.aio.provider.youtube

import vn.aio.core.data.Library
import vn.aio.core.model.ChannelData
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Paged
import vn.aio.core.model.PlaylistData
import vn.aio.core.model.Row

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.feed.FeedInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory as Q
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.net.URLEncoder

/**
 * YouTube / YouTube Music access through NewPipe Extractor (GPL-3.0). Used only by the YouTube
 * providers and by the player; UI code reaches it through `Media`.
 */
object YouTubeApi {
    private val yt get() = ServiceList.YouTube
    private val streamCache = LruCache<String, Pair<Long, StreamInfo>>(40)

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    // ---------- kiosks / home ----------
    suspend fun kiosk(id: String, music: Boolean = false): List<Item> = io {
        val ex = yt.kioskList.getExtractorById(id, null)
        ex.fetchPage()
        ex.initialPage.items.mapNotNull { Item.from(it, music) }
    }

    suspend fun videoHome(includeLive: Boolean = true): List<Row> = coroutineScope {
        Library.ready.await()
        val subs = async { runCatching { subscriptionFeed(20) }.getOrDefault(emptyList()) }
        val specs = listOf(
            "Thịnh hành âm nhạc" to "trending_music",
            "Trò chơi" to "trending_gaming",
            "Phim & chương trình" to "trending_movies_and_shows",
            "Podcast" to "trending_podcasts_episodes",
        ).let { if (includeLive) listOf("Đang phát trực tiếp" to "live") + it else it }
        val kiosks = specs.map { (title, id) ->
            async { Row(title, runCatching { kiosk(id) }.getOrDefault(emptyList())) }
        }
        val rows = mutableListOf<Row>()
        subs.await().takeIf { it.isNotEmpty() }?.let { rows += Row("Mới từ kênh bạn đăng ký", it, id = "youtube:subscriptions", source = "youtube") }
        // From the Google account's own watch history (Takeout import), not plays inside the app.
        Library.googleHistory.value.filter { it.kind == Kind.VIDEO }.take(30).takeIf { it.isNotEmpty() }
            ?.let { rows += Row("Xem lại từ YouTube", it, id = "youtube:again", source = "youtube") }
        rows += kiosks.awaitAll().filter { it.items.isNotEmpty() }
        rows
    }

    /** A channel as a card (name, avatar, subscribers) — one page load, no tabs. */
    suspend fun channelItem(url: String): Item? = io {
        runCatching {
            val info = ChannelInfo.getInfo(yt, url)
            Item(url = url, title = info.name, thumb = Item.bestImage(info.avatars, 240), kind = Kind.CHANNEL, count = info.subscriberCount)
        }.getOrNull()
    }

    /** "Những kênh bạn xem nhiều nhất": channels with the most videos in the Google watch history. */
    suspend fun topChannels(max: Int = 12): List<Item> = coroutineScope {
        Library.ready.await()
        val known = Library.channels.value.associateBy { it.url }
        val top = Library.googleHistory.value.filter { it.kind == Kind.VIDEO && !it.authorUrl.isNullOrBlank() }
            .groupingBy { it.authorUrl!! }.eachCount().entries.sortedByDescending { it.value }.take(max).map { it.key }
        val gate = kotlinx.coroutines.sync.Semaphore(4)
        top.map { u ->
            async {
                known[u]?.takeIf { !it.thumb.isNullOrBlank() && it.count > 0 }
                    ?: gate.let { g -> g.acquire(); try { channelItem(u) } finally { g.release() } }
                    ?: known[u]
            }
        }.awaitAll().filterNotNull()
    }

    /** "Nghe lại": songs played most (Google history), then the saved music library. */
    fun listenAgain(max: Int = 30): List<Item> {
        val songs = Library.googleHistory.value.filter { it.kind == Kind.SONG }
        return (songs.sortedByDescending { it.count }.take(max) + songs.take(max) + Library.googleMusicLibrary.value)
            .distinctBy { it.key }.take(max)
    }

    /** Videos YouTube lists next to [url] ("up next"), streams only. */
    suspend fun related(url: String): List<Item> = stream(url).relatedItems.mapNotNull { Item.from(it) }.filter { it.isStream }

    /**
     * Personal video rows from the viewer's own signals: videos liked on their Google account and
     * videos watched here. "Dành cho bạn" blends what YouTube lists next to several of them;
     * then one "because you liked / watched" row for the newest of each.
     */
    /** "Làm mới" on the YouTube home: each round picks other seeds and skips what was shown before. */
    @Volatile var refreshRound = 0
    /** The latest personal suggestions (for the player's "up next" mix). */
    @Volatile var lastForYou: List<Item> = emptyList()
    @Volatile var lastDiscovery: List<Item> = emptyList()
    private val shownForYou = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    suspend fun forYouVideos(liked: List<Item>, watchedHere: List<Item> = emptyList()): List<Row> = coroutineScope {
        Library.ready.await()
        // Signals: what was watched with attention on this TV (learnt profile), the Google watch
        // history (Takeout), liked videos. Recent viewing first: what the viewer is into now.
        val strongHere = vn.aio.core.data.Interests.recentWatches(12).filter { it.completion >= 0.5 && it.url.isNotBlank() }
            .map { Item(it.url, it.title, kind = Kind.VIDEO) }
        val gh = (strongHere + watchedHere + Library.googleHistory.value).filter { it.kind == Kind.VIDEO }.distinctBy { it.key }
        val watched = (gh.take(16) + gh.sortedByDescending { it.count }.take(8)).distinctBy { it.key }
        val round = refreshRound
        val seeds = if (round == 0) Recommender.seeds(liked.take(20), watched.take(24), 10)
        else {
            val r = kotlin.random.Random(round * 7919L + System.currentTimeMillis() / 60_000)
            val wPool = (gh.take(40) + gh.sortedByDescending { it.count }.take(40)).distinctBy { it.key }
            Recommender.seeds(liked.take(80).shuffled(r).take(20), wPool.shuffled(r).take(24), 10)
        }
        if (seeds.isEmpty()) return@coroutineScope emptyList()
        val gate = kotlinx.coroutines.sync.Semaphore(3)
        val lists = seeds.map { (seed, w) ->
            async { gate.acquire(); try { Triple(seed, w, runCatching { related(seed.url) }.getOrDefault(emptyList())) } finally { gate.release() } }
        }.awaitAll()
        val exclude = (liked + gh.take(500)).map { it.key }.toSet() + (if (round > 0) synchronized(shownForYou) { shownForYou.toSet() } else emptySet())
        val favs = Library.channels.value.map { it.url.substringAfterLast('/') }.toSet()
        // Candidate retrieval: YouTube's related graph around the seeds (blend = how strongly each
        // video is linked), then the personal ranking (profile, sequence, diversity, discovery).
        val seedOf = HashMap<String, String>()
        lists.forEach { (s, _, l) -> l.forEach { seedOf.putIfAbsent(it.key, s.title) } }
        val pool = Recommender.blend(lists.map { Recommender.Seeded(it.third, it.second) }, exclude, favs, limit = 200, perChannel = 6)
        val cands = pool.mapIndexed { i, it -> vn.aio.core.data.Ranker.Candidate(it, 1.0 - i / pool.size.coerceAtLeast(1).toDouble(), seedOf[it.key]) }
        val ranked = vn.aio.core.data.Ranker.rank(cands, limit = 96, perChannel = 3, discoveryShare = 0.18, exclude = exclude)
        val main = ranked.filter { !it.discovery }.map { it.item }
        val discovery = ranked.filter { it.discovery }.map { it.item }
        lastForYou = main; lastDiscovery = discovery
        synchronized(shownForYou) { ranked.forEach { v -> shownForYou += v.item.key }; while (shownForYou.size > 1500) shownForYou.remove(shownForYou.first()) }
        val rows = mutableListOf<Row>()
        // "Dành riêng cho bạn": a mixed row, then one row per topic the viewer watches most (so
        // several of their interests show at once), then the rest.
        val first = main.take(24)
        rows += Row("Dành riêng cho bạn", first, big = true, id = "youtube:foryou", source = "youtube")
        val rest = main.drop(24).toMutableList()
        val topics = vn.aio.core.data.Interests.topTopics(12).map { it.first }
        var made = 0
        for (t in topics) {
            if (made >= 3) break
            val inTopic = rest.filter { t in vn.aio.core.data.Interests.tokens(it.title) }
            if (inTopic.size < 6) continue
            rest.removeAll(inTopic.toSet())
            rows += Row("Dành riêng cho bạn · ${t.replaceFirstChar { it.uppercase() }}", inTopic.take(24), id = "youtube:foryou:t$made", source = "youtube")
            made++
        }
        rest.chunked(26).filter { it.size >= 6 }.take(2).forEachIndexed { i, part ->
            rows += Row(if (i == 0) "Có thể bạn sẽ thích" else "Đề xuất mới", part, id = "youtube:foryou:${i + 1}", source = "youtube")
        }
        if (discovery.size >= 5) rows += Row("Khám phá nội dung mới", discovery, id = "youtube:foryou:discover", source = "youtube")
        // Topic rows like the YouTube app: "<kênh> và các chủ đề khác", one per seed, no repeats.
        val used = HashSet<String>(rows.flatMap { r -> r.items.map { it.key } })
        val seenAuthors = HashSet<String>()
        lists.filter { it.third.isNotEmpty() && it.first.author.isNotBlank() }.forEach { (s, _, l) ->
            val name = s.author.removeSuffix(" - Topic").trim()
            if (!seenAuthors.add(name.lowercase())) return@forEach
            val items = l.filter { it.key !in exclude && it.key !in used }.take(30)
            if (items.size >= 5) { used += items.map { it.key }; rows += Row("$name và các chủ đề khác", items, id = "youtube:topic:${s.key}", source = "youtube") }
        }
        rows.filter { it.items.size >= 4 }
    }

    // ---------- comments, description, chapters ----------

    private fun toComment(c: org.schabi.newpipe.extractor.comments.CommentsInfoItem) = vn.aio.core.model.Comment(
        author = c.uploaderName ?: "", avatar = Item.bestImage(c.uploaderAvatars, 88), text = htmlToText(c.commentText?.content() ?: ""),
        likes = c.textualLikeCount?.takeIf { it.isNotBlank() } ?: if (c.likeCount > 0) c.likeCount.toString() else "",
        date = c.textualUploadDate, pinned = c.isPinned, hearted = c.isHeartedByUploader, replies = c.replyCount.coerceAtLeast(0),
    )

    suspend fun comments(url: String): vn.aio.core.model.CommentPage = io {
        val normalized = url.replace("music.youtube.com", "www.youtube.com")
        val info = org.schabi.newpipe.extractor.comments.CommentsInfo.getInfo(yt, normalized)
        fun page(items: List<org.schabi.newpipe.extractor.comments.CommentsInfoItem>, next: Page?): vn.aio.core.model.CommentPage =
            vn.aio.core.model.CommentPage(items.map(::toComment), if (next == null || !Page.isValid(next)) null else ({
                io { org.schabi.newpipe.extractor.comments.CommentsInfo.getMoreItems(yt, info, next).let { p -> page(p.items, p.nextPage) } }
            }))
        if (info.isCommentsDisabled) vn.aio.core.model.CommentPage(emptyList(), null) else page(info.relatedItems, info.nextPage)
    }

    /** Video description as plain text, and chapters (title, start second). */
    fun about(si: StreamInfo): Pair<String, List<Pair<String, Int>>> =
        htmlToText(si.description?.content() ?: "") to si.streamSegments.map { it.title to it.startTimeSeconds }

    fun htmlToText(h: String): String = h.replace(Regex("(?i)<br\\s*/?>"), "\n").replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").trim()

    // ---------- more rows (loaded page by page while browsing) ----------

    /** "Vì bạn đã xem …" for the watched videos number [from] until [until] (most recent first). */
    suspend fun becauseYouWatched(from: Int, until: Int): List<Row> = coroutineScope {
        Library.ready.await()
        Library.googleHistory.value.filter { it.kind == Kind.VIDEO }
            .drop(from).take(until - from).map { v ->
                async {
                    runCatching {
                        Row("Vì bạn đã xem \"${v.title.take(40)}\"",
                            stream(v.url).relatedItems.mapNotNull { Item.from(it) }.filter { it.isStream },
                            id = "youtube:related:${v.key}", source = "youtube")
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
    }

    /** One row per followed channel (latest uploads), most recently followed first. */
    suspend fun channelRows(max: Int): List<Row> = coroutineScope {
        Library.ready.await()
        val gate = kotlinx.coroutines.sync.Semaphore(4)
        Library.channels.value.filter { it.kind == Kind.CHANNEL }.take(max).map { ch ->
            async(Dispatchers.IO) {
                gate.acquire()
                try {
                    runCatching {
                        Row("Mới từ ${ch.title}", FeedInfo.getInfo(yt, ch.url).relatedItems.mapNotNull { Item.from(it) },
                            id = "youtube:channel:${ch.url}", source = "youtube")
                    }.getOrNull()
                } finally { gate.release() }
            }
        }.awaitAll().filterNotNull()
    }

    /**
     * Topic rows built from YouTube search. Labelled "Khám phá: …" so it is clear these are search
     * results for a topic, not YouTube's own editorial shelves.
     */
    suspend fun explore(topics: List<Pair<String, String>>, filter: String, music: Boolean): List<Row> = coroutineScope {
        val gate = kotlinx.coroutines.sync.Semaphore(4)
        topics.map { (label, query) ->
            async {
                gate.acquire()
                try {
                    runCatching { Row("Khám phá: $label", search(query, filter).items.filter { !music || it.kind != Kind.CHANNEL },
                        id = "${if (music) "ytmusic" else "youtube"}:explore:$label", source = if (music) "ytmusic" else "youtube") }.getOrNull()
                } finally { gate.release() }
            }
        }.awaitAll().filterNotNull().filter { it.items.size >= 4 }
    }

    /**
     * Music home. Personal first: "Mix dành cho bạn" blends YouTube Music radios started from songs
     * the viewer liked on their Google account and songs played here; then a radio per favourite,
     * their liked songs, replays. Then the general shelves.
     */
    suspend fun musicHome(liked: List<Item> = emptyList(), watchedHere: List<Item> = emptyList()): List<Row> = coroutineScope {
        Library.ready.await()
        // Account signals only: songs in the Google watch history (YouTube Music plays and music
        // videos watched on YouTube) and songs liked on the account.
        val recent = (watchedHere + Library.googleHistory.value).filter { it.kind == Kind.SONG }.distinctBy { it.key }
        val top = recent.filter { it.count >= 2 }.sortedByDescending { it.count }
        val library = Library.googleMusicLibrary.value
        val seeds = Recommender.seeds(liked.take(10) + top.take(10) + library.take(10), recent.take(15), 8)
        val gate = kotlinx.coroutines.sync.Semaphore(3)
        val radios = seeds.map { (seed, w) ->
            async { gate.acquire(); try { Triple(seed, w, runCatching { mix(seed).drop(1).take(40) }.getOrDefault(emptyList())) } finally { gate.release() } }
        }
        val trending = async { runCatching { kiosk("trending_music", music = true) }.getOrDefault(emptyList()) }
        val charts = async {
            runCatching { search("top hits việt nam ${java.time.Year.now()}", Q.MUSIC_PLAYLISTS).items }
                .getOrDefault(emptyList())
        }
        val newReleases = async {
            runCatching { search("nhạc mới nhất", Q.MUSIC_SONGS).items }.getOrDefault(emptyList())
        }
        val r = radios.awaitAll()
        val rows = mutableListOf<Row>()
        val known = (recent.take(30) + liked + library).map { it.key }.toSet()
        Recommender.blend(r.map { Recommender.Seeded(it.third, it.second) }, exclude = known, limit = 50, perChannel = 3, skipShorts = false)
            .takeIf { it.size >= 6 }?.let { rows += Row("Mix dành cho bạn", it, big = true, id = "ytmusic:foryou", source = "ytmusic") }
        if (top.size >= 4) rows += Row("Bạn nghe nhiều nhất", top.take(30), id = "ytmusic:top", source = "ytmusic")
        if (recent.isNotEmpty()) rows += Row("Nghe lại gần đây", recent.take(30), id = "ytmusic:again", source = "ytmusic")
        r.filter { it.third.size >= 6 }.take(3).forEach { (s, _, l) ->
            rows += Row("Radio từ \"${s.title.take(36)}\"", l, id = "ytmusic:radio:${s.key}", source = "ytmusic")
        }
        liked.takeIf { it.isNotEmpty() }?.let { rows += Row("Bài hát đã thích trên YouTube", it, id = "ytmusic:liked", source = "ytmusic") }
        library.takeIf { it.isNotEmpty() }?.let { rows += Row("Thư viện YouTube Music của bạn", it, id = "ytmusic:library", source = "ytmusic") }
        // Artists the viewer plays most: one row of their latest songs each comes from "Radio".
        recent.groupBy { it.author }.filterKeys { it.isNotBlank() }.entries.sortedByDescending { e -> e.value.sumOf { it.count } }
            .take(12).mapNotNull { e -> e.value.first().authorUrl?.let { u -> Item(u, e.key, kind = Kind.ARTIST, thumb = e.value.first().thumb) } }
            .takeIf { it.size >= 4 }?.let { rows += Row("Nghệ sĩ bạn nghe nhiều", it, id = "ytmusic:artists", source = "ytmusic") }
        // Honest labels: these rows are search results, not editorial charts (P0 fix).
        newReleases.await().takeIf { it.isNotEmpty() }?.let { rows += Row("Từ tìm kiếm: nhạc mới", it) }
        trending.await().takeIf { it.isNotEmpty() }?.let { rows += Row("Thịnh hành", it) }
        charts.await().takeIf { it.isNotEmpty() }?.let { rows += Row("Từ tìm kiếm: playlist top hits", it) }
        rows
    }

    // ---------- Shorts ----------

    private fun isShort(i: InfoItem): Boolean = i is org.schabi.newpipe.extractor.stream.StreamInfoItem &&
        (i.isShortFormContent || i.url.contains("/shorts/") || i.duration in 1..60)

    /**
     * A Shorts feed: the Shorts tabs of channels the account subscribes to, plus Shorts found for
     * what the viewer watches (account history channels / topics), interleaved so sources alternate.
     */
    suspend fun shorts(topics: List<String>): List<Item> = coroutineScope {
        Library.ready.await()
        val gate = kotlinx.coroutines.sync.Semaphore(4)
        val fromChannels = Library.channels.value.filter { it.kind == Kind.CHANNEL }.shuffled().take(10).map { ch ->
            async(Dispatchers.IO) {
                gate.acquire()
                try { runCatching {
                    val info = ChannelInfo.getInfo(yt, ch.url)
                    val tab = info.tabs.firstOrNull { ChannelTabs.SHORTS in it.contentFilters } ?: return@runCatching emptyList()
                    ChannelTabInfo.getInfo(yt, tab).relatedItems.take(8).mapNotNull { Item.from(it) }
                }.getOrDefault(emptyList()) } finally { gate.release() }
            }
        }
        val fromSearch = (topics + "shorts việt nam" + "#shorts trending").distinct().take(6).map { q ->
            async(Dispatchers.IO) {
                gate.acquire()
                try { runCatching {
                    SearchInfo.getInfo(yt, yt.searchQHFactory.fromQuery("$q #shorts", listOf(Q.VIDEOS), "")).relatedItems
                        .filter(::isShort).mapNotNull { Item.from(it) }
                }.getOrDefault(emptyList()) } finally { gate.release() }
            }
        }
        val lists = (fromChannels + fromSearch).awaitAll().filter { it.isNotEmpty() }.map { it.shuffled() }
        val out = LinkedHashMap<String, Item>()
        var i = 0
        while (out.size < 80 && lists.any { i < it.size }) { for (l in lists) l.getOrNull(i)?.let { out.putIfAbsent(it.key, it) }; i++ }
        out.values.toList()
    }

    // ---------- search ----------
    suspend fun search(query: String, filter: String = Q.ALL): Paged = io {
        val music = filter.startsWith("music_")
        val handler = yt.searchQHFactory.fromQuery(query, listOf(filter), "")
        val info = SearchInfo.getInfo(yt, handler)
        Paged(
            info.relatedItems.mapNotNull { Item.from(it, music) },
            more(info.nextPage, { page ->
                SearchInfo.getMoreItems(yt, handler, page).let { it.items to it.nextPage }
            }, music)
        )
    }

    /** Generic pager: turns a "load page" function into a chain of Paged. */
    private fun more(
        page: Page?,
        load: (Page) -> Pair<List<InfoItem>, Page?>,
        music: Boolean = false,
    ): (suspend () -> Paged)? {
        if (page == null || !Page.isValid(page)) return null
        return {
            io {
                val (items, next) = load(page)
                Paged(items.mapNotNull { Item.from(it, music) }, more(next, load, music))
            }
        }
    }

    suspend fun searchAllMusic(query: String): List<Row> = coroutineScope {
        val specs = listOf(
            "Bài hát" to Q.MUSIC_SONGS,
            "Album" to Q.MUSIC_ALBUMS,
            "Nghệ sĩ" to Q.MUSIC_ARTISTS,
            "Video nhạc" to Q.MUSIC_VIDEOS,
            "Playlist" to Q.MUSIC_PLAYLISTS,
        )
        specs.map { (t, f) ->
            async { Row(t, runCatching { search(query, f).items }.getOrDefault(emptyList())) }
        }.awaitAll().filter { it.items.isNotEmpty() }
    }

    suspend fun suggestions(query: String): List<String> = io {
        runCatching { yt.suggestionExtractor.suggestionList(query) }.getOrDefault(emptyList())
    }

    // ---------- streams ----------
    suspend fun stream(url: String, fresh: Boolean = false): StreamInfo = io {
        val key = Item(url, "").key
        val cached = streamCache.get(key)
        // stream URLs expire after ~6h; refresh after 2h to be safe
        if (!fresh && cached != null && System.currentTimeMillis() - cached.first < 2 * 3600_000L) {
            cached.second
        } else {
            val normalized = url.replace("music.youtube.com", "www.youtube.com")
            StreamInfo.getInfo(yt, normalized).also { streamCache.put(key, System.currentTimeMillis() to it) }
        }
    }

    /** YouTube Music radio for a song (first item is the seed). */
    suspend fun mix(seed: Item): List<Item> = io {
        val id = seed.videoId ?: return@io emptyList()
        val info = PlaylistInfo.getInfo(yt, "https://www.youtube.com/watch?v=$id&list=RDAMVM$id")
        info.relatedItems.mapNotNull { Item.from(it, music = true) }
    }

    // ---------- playlists / channels ----------
    suspend fun playlist(url: String, music: Boolean): PlaylistData = io {
        val info = PlaylistInfo.getInfo(yt, url)
        val item = Item(
            url = url, title = info.name, author = Item.cleanArtist(info.uploaderName ?: ""),
            authorUrl = info.uploaderUrl,
            thumb = Item.bestImage(info.thumbnails, 480),
            kind = if (music) Kind.ALBUM else Kind.PLAYLIST, count = info.streamCount,
        )
        PlaylistData(
            item,
            Paged(info.relatedItems.mapNotNull { Item.from(it, music) },
                more(info.nextPage, { p -> PlaylistInfo.getMoreItems(yt, url, p).let { it.items to it.nextPage } }, music))
        )
    }

    suspend fun channel(url: String, music: Boolean): ChannelData = io {
        val info = ChannelInfo.getInfo(yt, url)
        val item = Item(
            url = url, title = info.name, thumb = Item.bestImage(info.avatars, 240),
            kind = if (music) Kind.ARTIST else Kind.CHANNEL, count = info.subscriberCount,
        )
        val videosTab = info.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters }
            ?: info.tabs.firstOrNull { ChannelTabs.TRACKS in it.contentFilters }
        val videos = if (videosTab != null) runCatching {
            val t = ChannelTabInfo.getInfo(yt, videosTab)
            Paged(t.relatedItems.mapNotNull { Item.from(it, music) },
                more(t.nextPage, { p -> ChannelTabInfo.getMoreItems(yt, videosTab, p).let { it.items to it.nextPage } }, music))
        }.getOrDefault(Paged(emptyList(), null)) else Paged(emptyList(), null)
        val plTab = info.tabs.firstOrNull { ChannelTabs.ALBUMS in it.contentFilters }
            ?: info.tabs.firstOrNull { ChannelTabs.PLAYLISTS in it.contentFilters }
        val playlists = plTab?.let { tab ->
            runCatching {
                ChannelTabInfo.getInfo(yt, tab).relatedItems.mapNotNull { Item.from(it, music) }
            }.getOrNull()
        } ?: emptyList()
        ChannelData(item, Item.bestImage(info.banners, 400), info.description ?: "", videos, playlists)
    }

    suspend fun subscriptionFeed(limit: Int = 60): List<Item> = coroutineScope {
        // At most 6 channel feeds at a time (P0: avoid 40 parallel requests on weak boxes).
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        Library.channels.value.take(40).map { ch ->
            async(Dispatchers.IO) {
                gate.acquire()
                try { runCatching {
                    FeedInfo.getInfo(yt, ch.url).relatedItems.mapNotNull { si ->
                        val ts = si.uploadDate?.offsetDateTime()?.toEpochSecond() ?: 0L
                        Item.from(si)?.let { ts to it }
                    }
                }.getOrDefault(emptyList()) } finally { gate.release() }
            }
        }.awaitAll().flatten().sortedByDescending { it.first }.map { it.second }
            .distinctBy { it.key }.take(limit)
    }

    // ---------- SponsorBlock ----------
    data class Segment(val start: Double, val end: Double, val category: String)

    suspend fun sponsorSegments(videoId: String): List<Segment> = io {
        val cats = URLEncoder.encode("[\"sponsor\",\"selfpromo\",\"interaction\",\"music_offtopic\"]", "UTF-8")
        val txt = YouTube.getText("https://sponsor.ajay.app/api/skipSegments?videoID=$videoId&categories=$cats")
            ?: return@io emptyList()
        runCatching {
            val a = JSONArray(txt)
            List(a.length()) {
                val o = a.getJSONObject(it); val s = o.getJSONArray("segment")
                Segment(s.getDouble(0), s.getDouble(1), o.getString("category"))
            }.filter { it.end - it.start > 1 }
        }.getOrDefault(emptyList())
    }
}
