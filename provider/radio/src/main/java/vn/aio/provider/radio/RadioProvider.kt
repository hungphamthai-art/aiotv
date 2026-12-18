package vn.aio.provider.radio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Row
import vn.aio.core.model.StreamOption
import vn.aio.core.provider.AppError
import vn.aio.core.provider.Capability
import vn.aio.core.provider.MediaProvider
import vn.aio.core.provider.SearchScope
import vn.aio.core.provider.Section
import java.net.URLEncoder

/** Internet radio from Radio Browser (radio-browser.info, a free, community-run station directory). */
class RadioProvider(
    private val client: OkHttpClient,
    private val base: String = "https://all.api.radio-browser.info",
) : MediaProvider {
    override val id = "radio"
    override val name = "Radio"
    override val capabilities = setOf(Capability.CATALOG, Capability.SEARCH, Capability.PLAYBACK, Capability.LIVE, Capability.MUSIC)

    override fun handles(item: Item) = item.url.startsWith(PREFIX)

    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Item>>>()

    private suspend fun stations(path: String): List<Item> {
        cache[path]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000 }?.let { return it.second }
        val txt = withContext(Dispatchers.IO) {
            try {
                client.newCall(Request.Builder().url("$base/json/$path").header("User-Agent", "AIO-TV/1.5").build()).execute().use { r ->
                    if (!r.isSuccessful) throw AppError.Unavailable("Danh bạ radio trả lỗi ${r.code}.")
                    r.body.string()
                }
            } catch (e: AppError) { throw e } catch (e: Exception) { throw AppError.from(e) }
        }
        return parse(txt).also { cache[path] = System.currentTimeMillis() to it }
    }

    override suspend fun rows(section: Section, page: Int): List<Row> {
        val specs: List<Pair<String, String>> = when {
            section == Section.LIVE_TV && page == 0 -> listOf(
                "Radio Việt Nam" to "stations/bycountrycodeexact/VN?order=votes&reverse=true&limit=60&hidebroken=true",
                "Radio phổ biến thế giới" to "stations/topvote/60?hidebroken=true",
            )
            section == Section.MUSIC && page == 3 -> listOf(
                "Radio: Pop" to "stations/bytagexact/pop?order=votes&reverse=true&limit=40&hidebroken=true",
                "Radio: Jazz" to "stations/bytagexact/jazz?order=votes&reverse=true&limit=40&hidebroken=true",
                "Radio: Classical" to "stations/bytagexact/classical?order=votes&reverse=true&limit=40&hidebroken=true",
                "Radio: Lofi" to "stations/bytagexact/lofi?order=votes&reverse=true&limit=40&hidebroken=true",
            )
            else -> emptyList()
        }
        return coroutineScope {
            specs.map { (t, p) -> async { runCatching { Row(t, stations(p), id = "radio:$t", source = id) }.getOrNull() } }
                .awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
        }
    }

    override suspend fun search(query: String, scope: SearchScope): List<Row> {
        if (scope != SearchScope.MUSIC) return emptyList()
        val q = URLEncoder.encode(query, "UTF-8")
        return listOf(Row("Đài radio", runCatching { stations("stations/byname/$q?order=votes&reverse=true&limit=30&hidebroken=true") }.getOrDefault(emptyList()), id = "radio:search", source = id))
    }

    override suspend fun streams(item: Item): List<StreamOption> =
        if (handles(item)) listOf(StreamOption(item.url.removePrefix(PREFIX), item.title, source = name)) else emptyList()

    companion object {
        const val PREFIX = "radio:"

        fun parse(json: String): List<Item> {
            val a = JSONArray(json)
            return List(a.length()) { a.getJSONObject(it) }.mapNotNull { o ->
                val url = o.optString("url_resolved").ifBlank { o.optString("url") }
                if (!url.startsWith("http")) return@mapNotNull null
                val tags = o.optString("tags").split(',').filter { it.isNotBlank() }.take(2).joinToString(", ")
                Item(
                    url = PREFIX + url, title = o.optString("name").trim().ifBlank { return@mapNotNull null },
                    author = listOf(o.optString("country"), tags).filter { it.isNotBlank() }.joinToString(" • "),
                    thumb = o.optString("favicon").takeIf { it.startsWith("http") },
                    kind = Kind.SONG, isLive = true,
                )
            }.distinctBy { it.url }
        }
    }
}
