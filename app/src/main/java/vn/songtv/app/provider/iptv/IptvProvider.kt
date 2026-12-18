package vn.songtv.app.provider.iptv

import vn.aio.core.designsystem.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Row
import vn.aio.core.provider.AppError
import vn.aio.core.provider.Capability
import vn.aio.core.provider.MediaProvider
import vn.aio.core.provider.SearchScope
import vn.aio.core.provider.Section

/** One channel from an M3U playlist. */
data class Channel(val name: String, val url: String, val logo: String?, val group: String?)

/** Minimal, tolerant M3U/M3U8 (IPTV) parser: #EXTINF attributes tvg-logo, group-title; the name after the last comma. */
object M3u {
    private val attr = Regex("""([a-zA-Z0-9-]+)="([^"]*)"""")

    fun parse(text: String): List<Channel> {
        val out = ArrayList<Channel>()
        var name: String? = null; var logo: String? = null; var group: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> {}
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    name = line.substringAfterLast(',').trim().ifEmpty { attrs["tvg-name"] }
                    logo = attrs["tvg-logo"]?.ifBlank { null }
                    group = attrs["group-title"]?.ifBlank { null }
                }
                line.startsWith("#EXTGRP", ignoreCase = true) -> group = line.substringAfter(':').trim().ifEmpty { group }
                line.startsWith("#") -> {}
                line.startsWith("http://") || line.startsWith("https://") -> {
                    out += Channel(name ?: line.substringAfterLast('/'), line, logo, group)
                    name = null; logo = null; group = null
                }
            }
        }
        return out
    }
}

/**
 * Live TV from the viewer's own IPTV playlist (M3U URL entered in the app). AIO TV ships no
 * channel list of its own; the viewer is responsible for the playlist they add.
 * Items use the url form "iptv:<stream url>" so they are routed here and played directly.
 */
class IptvProvider(private val client: OkHttpClient, private val playlistUrl: () -> String) : MediaProvider {
    override val id = "iptv"
    override val name = "IPTV"
    override val capabilities = setOf(Capability.CATALOG, Capability.LIVE, Capability.PLAYBACK, Capability.SEARCH)

    override fun handles(item: Item) = item.url.startsWith(PREFIX)

    private var cache: Triple<String, Long, List<Channel>>? = null

    suspend fun channels(): List<Channel> {
        val url = playlistUrl().ifBlank { return emptyList() }
        cache?.let { (u, at, list) -> if (u == url && System.currentTimeMillis() - at < 30 * 60_000) return list }
        val text = withContext(Dispatchers.IO) {
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) throw AppError.Unavailable("Không tải được danh sách kênh (mã ${r.code}).")
                    r.body.string()
                }
            } catch (e: AppError) { throw e } catch (e: IllegalArgumentException) {
                throw AppError.Unavailable("Địa chỉ danh sách kênh không hợp lệ.")
            } catch (e: Exception) { throw AppError.from(e) }
        }
        val list = M3u.parse(text)
        if (list.isEmpty()) throw AppError.Unavailable("Danh sách không có kênh nào (cần định dạng M3U).")
        cache = Triple(url, System.currentTimeMillis(), list)
        return list
    }

    override suspend fun rows(section: Section, page: Int): List<Row> {
        if (section != Section.LIVE_TV || page > 0) return emptyList()
        return toRows(channels())
    }

    override suspend fun search(query: String, scope: SearchScope): List<Row> {
        if (scope != SearchScope.VIDEOS || playlistUrl().isBlank()) return emptyList()
        val hits = runCatching { channels() }.getOrDefault(emptyList()).filter { it.name.contains(query, ignoreCase = true) }
        return listOf(Row("Kênh truyền hình", hits.map(::toItem), id = "iptv:search", source = id))
    }

    companion object {
        const val PREFIX = "iptv:"

        fun toItem(c: Channel) = Item(
            url = PREFIX + c.url, title = c.name, author = c.group ?: "", thumb = c.logo,
            kind = Kind.VIDEO, isLive = true,
        )

        /** Rows by group, in playlist order; channels without a group go to "Kênh". */
        fun toRows(list: List<Channel>): List<Row> =
            list.groupBy { it.group ?: "Kênh" }.map { (g, cs) -> Row(g, cs.map(::toItem), id = "iptv:$g", source = "iptv") }
    }
}
