package vn.aio.provider.youtube

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory as Q
import vn.aio.core.data.Library
import vn.aio.core.model.ChannelData
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Paged
import vn.aio.core.model.PlaylistData
import vn.aio.core.model.Row
import vn.aio.core.provider.AppError
import vn.aio.core.provider.Capability
import vn.aio.core.provider.MediaProvider
import vn.aio.core.provider.SearchScope
import vn.aio.core.provider.Section

private fun isYouTube(url: String) = url.contains("youtube.com/") || url.contains("youtu.be/")
private fun isMusicItem(item: Item) = item.isMusic || item.url.contains("music.youtube.com")

/** NewPipe/network exceptions → AppError with the existing Vietnamese messages. */
internal suspend fun <T> yt(block: suspend () -> T): T = try { block() } catch (e: AppError) { throw e } catch (e: Exception) {
    val generic = AppError.from(e)
    throw if (generic is AppError.Unknown) AppError.Unavailable(YouTubeErrors.describe(e) ?: (e.message ?: "Lỗi YouTube"), e) else generic
}

/**
 * YouTube videos, live, channels, playlists and subscriptions (local follow list), ad-free via
 * NewPipe Extractor. No sign-in yet: subscriptions are followed locally (Google OAuth is a later phase).
 */
private val videoTopics1 = listOf(
    "Tin tức" to "tin tức mới nhất hôm nay", "Âm nhạc Việt" to "nhạc việt mới nhất mv", "Hài" to "hài mới nhất",
    "Ẩm thực" to "nấu ăn món ngon", "Du lịch" to "du lịch việt nam vlog",
)
private val videoTopics2 = listOf(
    "Bóng đá" to "bóng đá highlights", "Công nghệ" to "đánh giá công nghệ điện thoại", "Trò chơi" to "game việt gameplay",
    "Khoa học" to "khoa học khám phá thế giới", "Podcast" to "podcast tiếng việt", "Phim ngắn" to "phim ngắn việt nam",
)
private val musicTopics1 = listOf(
    "V-Pop" to "vpop hits", "Rap Việt" to "rap việt", "Ballad" to "ballad việt buồn", "Lofi chill" to "lofi chill việt",
    "Bolero" to "bolero trữ tình",
)
private val musicTopics2 = listOf(
    "K-Pop" to "kpop hits", "US-UK" to "us uk top hits", "EDM" to "edm remix", "Nhạc Hoa" to "nhạc hoa lời việt",
    "Acoustic" to "acoustic cover", "Nhạc không lời" to "nhạc không lời piano thư giãn",
)

class YouTubeProvider(private val account: YouTubeAccount? = null) : MediaProvider {
    override val id = "youtube"
    override val name = "YouTube"
    override val capabilities = setOf(
        Capability.CATALOG, Capability.SEARCH, Capability.SUGGESTIONS, Capability.COLLECTIONS,
        Capability.PLAYBACK, Capability.LIVE, Capability.SUBSCRIPTIONS,
    )

    override fun handles(item: Item) = isYouTube(item.url) && !isMusicItem(item)

    override suspend fun rows(section: Section, page: Int): List<Row> = if (page > 0) more(section, page) else when (section) {
        // YouTube area home: subscriptions, "because you watched", watch again, trending kiosks.
        Section.YOUTUBE -> coroutineScope {
            // Signed in with Google: the account's subscriptions join the follow list (feed rows),
            // its likes seed the personal rows, its liked videos / playlists become rows too.
            val acc = account?.takeIf { it.signedIn }
            if (acc != null && System.currentTimeMillis() - lastSubsImport > 3600_000) {
                runCatching { Library.importChannels(acc.subscriptions()) }; lastSubsImport = System.currentTimeMillis()
            }
            val likedAll = acc?.let { a -> runCatching { a.likedVideos() }.getOrNull() }.orEmpty()
            val lists = async { acc?.let { a -> runCatching { a.playlists() }.getOrNull() } }
            val here = acc?.let { a -> runCatching { a.watchedHere() }.getOrNull() }.orEmpty()
            val personal = async { runCatching { YouTubeApi.forYouVideos(likedAll, here) }.getOrDefault(emptyList()) }
            val home = async { yt { YouTubeApi.videoHome(includeLive = false) } }
            val shortsTopics = (Library.googleHistory.value.filter { it.kind == Kind.VIDEO } + likedAll)
                .groupingBy { it.author }.eachCount().filterKeys { it.isNotBlank() }.entries.sortedByDescending { it.value }.take(4).map { it.key }
            val shorts = async { runCatching { YouTubeApi.shorts(shortsTopics) }.getOrDefault(emptyList()) }
            val channels = async { runCatching { YouTubeApi.topChannels() }.getOrDefault(emptyList()) }
            // The categories the account likes (sports, games, science…): what is popular in them now.
            val catNames = mapOf("1" to "Phim & hoạt hình", "2" to "Ô tô & xe cộ", "15" to "Thú cưng & động vật", "17" to "Thể thao",
                "19" to "Du lịch & sự kiện", "20" to "Trò chơi", "23" to "Hài", "24" to "Giải trí", "25" to "Tin tức & chính trị",
                "26" to "Mẹo & phong cách", "27" to "Giáo dục", "28" to "Khoa học & công nghệ", "29" to "Phi lợi nhuận")
            val catRows = async {
                val a = acc ?: return@async emptyList<Row>()
                runCatching { a.likedCategories() }.getOrDefault(emptyList()).filter { it in catNames }.take(3).mapNotNull { c ->
                    runCatching { a.popular(c) }.getOrNull()?.takeIf { it.size >= 5 }?.let { Row("${catNames[c]} · đang thịnh hành", it, id = "youtube:cat:$c") }
                }
            }
            val p = personal.await(); val h = home.await()
            val subs = h.filter { it.id == "youtube:subscriptions" }.map { it.copy(title = "Tải lên gần đây") }
            val again = h.filter { it.id == "youtube:again" }
            val trending = h - h.filter { it.id == "youtube:subscriptions" }.toSet() - again.toSet()
            val forYou = p.filter { it.id.startsWith("youtube:foryou") && it.id != "youtube:foryou:discover" && !it.id.startsWith("youtube:foryou:t") }
            val forYouTopics = p.filter { it.id.startsWith("youtube:foryou:t") }
            val discover = p.firstOrNull { it.id == "youtube:foryou:discover" }
            val seen = (Library.history.value.take(300) + Library.googleHistory.value.take(800)).map { it.key }.toHashSet()
            // "Tiếp tục xem": YouTube videos started on this TV and not finished.
            val resume = Library.continueWatching().map { it.first }.filter { it.kind == Kind.VIDEO && isYouTube(it.url) }.take(20)
            // "Video tương tự nội dung vừa xem": around the last video watched with attention here.
            val lastSeen = vn.aio.core.data.Interests.recentWatches(5).firstOrNull { it.completion >= 0.3 && it.url.isNotBlank() }
            val similar = async {
                lastSeen?.let { w ->
                    runCatching { YouTubeApi.related(w.url) }.getOrNull()?.let { rel ->
                        vn.aio.core.data.Ranker.rank(rel.mapIndexed { i, it -> vn.aio.core.data.Ranker.Candidate(it, 1.0 - i / 30.0, w.title) },
                            limit = 20, perChannel = 3, discoveryShare = 0.0, exclude = seen).map { it.item }
                    }
                }.orEmpty()
            }
            // From the subscription feed: channels the viewer cares about most, and what they missed.
            val feed = h.firstOrNull { it.id == "youtube:subscriptions" }?.items.orEmpty().filter { it.key !in seen && !vn.aio.core.data.Interests.isBlocked(it) }
            val careChannels = vn.aio.core.data.Interests.topChannels(12).map { it.first }.toSet()
            val fromCare = feed.filter { vn.aio.core.data.Interests.channelKey(it) in careChannels }
            val missed = feed.filter { (vn.aio.core.data.Ranker.uploadedAgeDays(it.uploaded, System.currentTimeMillis()) ?: 0.0) >= 2.0 }
                .sortedByDescending { vn.aio.core.data.Interests.score(it) }.take(20)
            val topics = p.filter { it.id.startsWith("youtube:topic:") }
            // Same order as the YouTube app on TV: Đề xuất, Tải lên gần đây, Shorts, topic rows, the
            // channels watched most, more suggestions, Nghe lại, watch again, Đề xuất mới, yours, trending.
            val out = ArrayList<Row>()
            forYou.getOrNull(0)?.let { out += it }
            out += forYouTopics
            resume.takeIf { it.isNotEmpty() }?.let { out += Row("Tiếp tục xem", it, id = "youtube:resume") }
            out += subs
            similar.await().takeIf { it.size >= 5 }?.let { out += Row("Video tương tự nội dung vừa xem", it, id = "youtube:similar") }
            fromCare.takeIf { it.size >= 4 }?.let { out += Row("Mới từ kênh bạn quan tâm", it, id = "youtube:care") }
            shorts.await().takeIf { it.size >= 4 }?.let { out += Row("Shorts", it, id = "youtube:shorts") }
            topics.getOrNull(0)?.let { out += it }
            val cats = catRows.await()
            cats.getOrNull(0)?.let { out += it }
            channels.await().takeIf { it.size >= 3 }?.let { out += Row("Những kênh bạn xem nhiều nhất", it, id = "youtube:topchannels") }
            topics.getOrNull(1)?.let { out += it }
            forYou.getOrNull(1)?.let { out += it }
            missed.takeIf { it.size >= 4 }?.let { out += Row("Có thể bạn đã bỏ lỡ", it, id = "youtube:missed") }
            cats.getOrNull(1)?.let { out += it }
            YouTubeApi.listenAgain().takeIf { it.size >= 4 }?.let { out += Row("Nghe lại", it, id = "youtube:listenagain") }
            topics.getOrNull(2)?.let { out += it }
            discover?.let { out += it }
            cats.getOrNull(2)?.let { out += it }
            out += again
            forYou.getOrNull(2)?.let { out += it }
            out += topics.drop(3)
            likedAll.takeIf { it.isNotEmpty() }?.let { out += Row("Video đã thích trên YouTube", it, id = "youtube:account:liked") }
            lists.await()?.let { out += Row("Playlist của bạn", it, id = "youtube:account:playlists") }
            out += trending
            out.map { it.copy(source = id, id = if (it.id == it.title) "youtube:${it.title}" else it.id) }
        }
        // Live TV area: YouTube live streams (IPTV rows come from the IPTV provider).
        Section.LIVE_TV -> listOf(Row("YouTube đang phát trực tiếp", yt { YouTubeApi.kiosk("live") }, id = "youtube:live", source = id))
        Section.SUBSCRIPTIONS -> listOf(Row("Kênh đăng ký", yt { YouTubeApi.subscriptionFeed(90) }, id = "youtube:subscriptions", source = id))
        Section.SHORTS -> {
            // Topics from the account: channels watched most in the Google history and liked videos.
            val acc = account?.takeIf { it.signedIn }
            val liked = acc?.let { a -> runCatching { a.likedVideos() }.getOrNull() }.orEmpty()
            val topics = (Library.googleHistory.value.filter { it.kind == Kind.VIDEO } + liked)
                .groupingBy { it.author }.eachCount().filterKeys { it.isNotBlank() }
                .entries.sortedByDescending { it.value }.take(4).map { it.key }
            listOf(Row("Shorts", yt { YouTubeApi.shorts(topics) }, id = "youtube:shorts", source = id))
        }
        else -> emptyList()
    }

    override suspend fun search(query: String, scope: SearchScope): List<Row> {
        if (scope != SearchScope.VIDEOS) return emptyList()
        val all = yt { YouTubeApi.search(query).items }
        return listOf(
            Row("Video", all.filter { it.isStream }, id = "youtube:search:videos", source = id),
            Row("Kênh & danh sách phát", all.filter { !it.isStream }, id = "youtube:search:other", source = id),
        )
    }

    /** Later pages of the YouTube home: more "because you watched", one row per channel, topics. */
    private suspend fun more(section: Section, page: Int): List<Row> = if (section != Section.YOUTUBE) emptyList() else when (page) {
        1 -> YouTubeApi.becauseYouWatched(2, 4) + YouTubeApi.channelRows(6)
        2 -> YouTubeApi.explore(videoTopics1, Q.VIDEOS, music = false)
        3 -> YouTubeApi.explore(videoTopics2, Q.VIDEOS, music = false)
        else -> emptyList()
    }

    private var lastSubsImport = 0L

    override suspend fun searchPaged(query: String, scope: SearchScope): Paged? =
        if (scope == SearchScope.VIDEOS) yt { YouTubeApi.search(query) } else null

    override suspend fun suggestions(query: String) = YouTubeApi.suggestions(query)

    override suspend fun playlist(item: Item): PlaylistData {
        val pub = runCatching { yt { YouTubeApi.playlist(item.url, music = false) } }
        if (pub.getOrNull()?.items?.items?.isNotEmpty() == true) return pub.getOrThrow()
        // Private / unlisted playlists of the signed-in account: read them through the account.
        val acc = account?.takeIf { it.signedIn }
        val listId = Regex("[?&]list=([\\w-]+)").find(item.url)?.groupValues?.get(1)
        if (acc != null && listId != null) {
            val vids = runCatching { acc.playlistItems(listId) }.getOrNull().orEmpty()
            if (vids.isNotEmpty()) return PlaylistData(item.copy(count = vids.size.toLong()), vn.aio.core.model.Paged(vids, null))
        }
        return pub.getOrThrow()
    }
    override suspend fun comments(item: Item): vn.aio.core.model.CommentPage? = yt { YouTubeApi.comments(item.url) }
    override suspend fun channel(item: Item): ChannelData = yt { YouTubeApi.channel(item.url, music = false) }
}

/** YouTube Music: songs, albums, artists, radio, trending — ad-free via NewPipe Extractor. */
class YouTubeMusicProvider(private val account: YouTubeAccount? = null) : MediaProvider {
    override val id = "ytmusic"
    override val name = "YouTube Music"
    override val capabilities = setOf(
        Capability.CATALOG, Capability.SEARCH, Capability.COLLECTIONS, Capability.PLAYBACK, Capability.MUSIC,
    )

    override fun handles(item: Item) = isYouTube(item.url) && isMusicItem(item)

    override suspend fun rows(section: Section, page: Int): List<Row> = when (section) {
        Section.MUSIC -> when (page) {
            0 -> {
                val acc = account?.takeIf { it.signedIn }
                val liked = acc?.let { a -> runCatching { a.likedMusic() }.getOrNull() }.orEmpty()
                val here = acc?.let { a -> runCatching { a.watchedHere() }.getOrNull() }.orEmpty()
                yt { YouTubeApi.musicHome(liked, here) }.map { it.copy(source = id, id = if (it.id == it.title) "ytmusic:${it.title}" else it.id) }
            }
            1 -> YouTubeApi.explore(musicTopics1, Q.MUSIC_PLAYLISTS, music = true)
            2 -> YouTubeApi.explore(musicTopics2, Q.MUSIC_PLAYLISTS, music = true)
            else -> emptyList()
        }
        else -> emptyList()
    }

    override suspend fun search(query: String, scope: SearchScope): List<Row> = when (scope) {
        SearchScope.MUSIC -> yt { YouTubeApi.searchAllMusic(query) }.map { it.copy(source = id) }
        // Video search also shows matching songs, after the videos.
        SearchScope.VIDEOS -> listOf(Row("Bài hát", yt { YouTubeApi.search(query, Q.MUSIC_SONGS).items }, id = "ytmusic:search:songs", source = id))
        else -> emptyList()
    }

    override suspend fun playlist(item: Item): PlaylistData = yt { YouTubeApi.playlist(item.url, music = true) }
    override suspend fun comments(item: Item): vn.aio.core.model.CommentPage? = if (item.kind == Kind.SONG) yt { YouTubeApi.comments(item.url) } else null
    override suspend fun channel(item: Item): ChannelData = yt { YouTubeApi.channel(item.url, music = true) }
}

