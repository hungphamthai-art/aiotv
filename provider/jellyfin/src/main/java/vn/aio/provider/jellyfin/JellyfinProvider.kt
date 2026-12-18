package vn.aio.provider.jellyfin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import vn.aio.core.data.Accounts
import vn.aio.core.model.Episode
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Paged
import vn.aio.core.model.PlaylistData
import vn.aio.core.model.Row
import vn.aio.core.model.StreamOption
import vn.aio.core.model.TitleDetails
import vn.aio.core.provider.Account
import vn.aio.core.provider.AppError
import vn.aio.core.provider.AuthMethod
import vn.aio.core.provider.AuthProvider
import vn.aio.core.provider.AuthState
import vn.aio.core.provider.Capability
import vn.aio.core.provider.MediaProvider
import vn.aio.core.provider.SearchScope
import vn.aio.core.provider.Section
import java.net.URLEncoder

/**
 * Jellyfin: the viewer's own media server. Sign-in with server URL + user + password; only the
 * access token is kept (encrypted). Playback uses Jellyfin's direct stream URLs (static=true).
 */
class JellyfinProvider(private val client: OkHttpClient, private val accounts: Accounts, private val deviceId: String) : MediaProvider {
    override val id = "jellyfin"
    override val name = "Jellyfin"
    override val capabilities = setOf(Capability.CATALOG, Capability.SEARCH, Capability.METADATA, Capability.PLAYBACK, Capability.COLLECTIONS, Capability.AUTH)

    override fun handles(item: Item) = item.url.startsWith(PREFIX)

    private val authState = MutableStateFlow<AuthState>(accounts.account(id)?.let { AuthState.SignedIn(it) } ?: AuthState.SignedOut)
    private val server get() = accounts.account(id)?.server?.trimEnd('/')
    private val token get() = accounts.token(id)
    private val userId get() = accounts.refreshToken(id) // stored in the "refresh" slot: Jellyfin user id

    private fun authHeader(token: String? = null) =
        "MediaBrowser Client=\"AIO TV\", Device=\"Android TV\", DeviceId=\"$deviceId\", Version=\"1.5.0\"" + (token?.let { ", Token=\"$it\"" } ?: "")

    override val auth: AuthProvider = object : AuthProvider {
        override val method = AuthMethod.SERVER_LOGIN
        override val state: StateFlow<AuthState> = authState
        override suspend fun startSignIn(server: String?, user: String?, password: CharArray?) {
            val srv = normalizeServer(server ?: "")
            val body = JSONObject().put("Username", user ?: "").put("Pw", password?.let { String(it) } ?: "")
            password?.fill(' ')
            val r = withContext(Dispatchers.IO) {
                try {
                    client.newCall(Request.Builder().url("$srv/Users/AuthenticateByName")
                        .header("Authorization", authHeader())
                        .post(body.toString().toRequestBody("application/json".toMediaType())).build()).execute().use { resp ->
                        if (resp.code == 401) throw AppError.Unavailable("Sai tên đăng nhập hoặc mật khẩu Jellyfin.")
                        if (!resp.isSuccessful) throw AppError.Unavailable("Máy chủ Jellyfin trả lỗi ${resp.code}.")
                        JSONObject(resp.body.string())
                    }
                } catch (e: AppError) { throw e } catch (e: IllegalArgumentException) { throw AppError.Unavailable("Địa chỉ máy chủ không hợp lệ.") } catch (e: Exception) { throw AppError.from(e) }
            }
            val tok = r.optString("AccessToken").ifBlank { throw AppError.Auth("Jellyfin") }
            val u = r.optJSONObject("User")
            val acc = Account(id, u?.optString("Name")?.ifBlank { null } ?: (user ?: ""), srv)
            accounts.saveSession(acc, tok, u?.optString("Id"))
            authState.value = AuthState.SignedIn(acc)
        }
        override suspend fun signOut() { accounts.signOut(id); authState.value = AuthState.SignedOut }
    }

    private suspend fun get(path: String): JSONObject = withContext(Dispatchers.IO) {
        val srv = server ?: throw AppError.Auth("Jellyfin"); val tok = token ?: throw AppError.Auth("Jellyfin")
        try {
            client.newCall(Request.Builder().url(srv + path).header("Authorization", authHeader(tok)).build()).execute().use { r ->
                if (r.code == 401) throw AppError.Auth("Jellyfin")
                if (!r.isSuccessful) throw AppError.Unavailable("Jellyfin trả lỗi ${r.code}.")
                JSONObject(r.body.string())
            }
        } catch (e: AppError) { throw e } catch (e: Exception) { throw AppError.from(e) }
    }

    private fun signedIn() = server != null && token != null && userId != null

    override suspend fun rows(section: Section, page: Int): List<Row> {
        if (!signedIn()) return emptyList()
        val uid = userId!!
        return when {
            (section == Section.HOME && page == 1) -> listOf(
                Row("Tiếp tục xem trên Jellyfin", items(get("/Users/$uid/Items/Resume?Limit=24&MediaTypes=Video&Fields=Overview")), id = "jellyfin:resume", source = id),
            ) + libraryRows(uid, onlyVideo = true).take(2)
            section == Section.PERSONAL && page == 0 -> listOf(
                Row("Jellyfin: Tiếp tục xem", items(get("/Users/$uid/Items/Resume?Limit=24&MediaTypes=Video&Fields=Overview")), id = "jellyfin:resume", source = id),
            ) + libraryRows(uid, onlyVideo = false)
            else -> emptyList()
        }.filter { it.items.isNotEmpty() }
    }

    /** One "latest" row per library (Phim, TV, Nhạc…). */
    private suspend fun libraryRows(uid: String, onlyVideo: Boolean): List<Row> = coroutineScope {
        val views = get("/Users/$uid/Views").optJSONArray("Items") ?: return@coroutineScope emptyList()
        (0 until views.length()).map { views.getJSONObject(it) }
            .filter { v -> !onlyVideo || v.optString("CollectionType") in listOf("movies", "tvshows") }
            .map { v ->
                async {
                    runCatching {
                        val a = org.json.JSONArray(getRaw("/Users/$uid/Items/Latest?ParentId=${v.optString("Id")}&Limit=30&Fields=Overview"))
                        Row("Jellyfin: ${v.optString("Name")} mới thêm", List(a.length()) { a.getJSONObject(it) }.mapNotNull(::toItem),
                            id = "jellyfin:latest:${v.optString("Id")}", source = id)
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
    }

    private suspend fun getRaw(path: String): String = withContext(Dispatchers.IO) {
        val srv = server ?: throw AppError.Auth("Jellyfin")
        client.newCall(Request.Builder().url(srv + path).header("Authorization", authHeader(token)).build()).execute().use { r ->
            if (!r.isSuccessful) throw AppError.Unavailable("Jellyfin trả lỗi ${r.code}.")
            r.body.string()
        }
    }

    private fun items(o: JSONObject): List<Item> {
        val a = o.optJSONArray("Items") ?: return emptyList()
        return List(a.length()) { a.getJSONObject(it) }.mapNotNull(::toItem)
    }

    fun toItem(o: JSONObject): Item? = map(o, server ?: return null)

    override suspend fun search(query: String, scope: SearchScope): List<Row> {
        if (!signedIn()) return emptyList()
        val types = when (scope) { SearchScope.MUSIC -> "Audio,MusicAlbum"; SearchScope.TITLES -> "Movie,Series"; else -> "Movie,Series,Episode" }
        val q = URLEncoder.encode(query, "UTF-8")
        return listOf(Row("Jellyfin", items(get("/Users/$userId/Items?searchTerm=$q&Recursive=true&IncludeItemTypes=$types&Limit=40&Fields=Overview")), id = "jellyfin:search", source = id))
    }

    override suspend fun details(item: Item): TitleDetails {
        val (_, itemId, _) = parse(item.url)
        val o = get("/Users/$userId/Items/$itemId")
        val base = toItem(o) ?: item
        val people = o.optJSONArray("People")
        val cast = people?.let { p -> (0 until p.length()).map { p.getJSONObject(it) }.filter { it.optString("Type") == "Actor" }.map { it.optString("Name") }.take(8) } ?: emptyList()
        val director = people?.let { p -> (0 until p.length()).map { p.getJSONObject(it) }.filter { it.optString("Type") == "Director" }.map { it.optString("Name") } } ?: emptyList()
        val eps = if (o.optString("Type") == "Series") {
            val a = get("/Shows/$itemId/Episodes?UserId=$userId&Fields=Overview").optJSONArray("Items")
            a?.let { arr -> (0 until arr.length()).map { arr.getJSONObject(it) }.mapNotNull { e ->
                val s = e.optInt("ParentIndexNumber", -1); val n = e.optInt("IndexNumber", -1)
                if (s < 0 || n < 0) null else Episode(s.coerceAtLeast(0), n, e.optString("Name"), e.optString("Overview").ifBlank { null },
                    "$server/Items/${e.optString("Id")}/Images/Primary?maxWidth=480", e.optString("PremiereDate").take(10).ifBlank { null })
            } } ?: emptyList()
        } else emptyList()
        return TitleDetails(base.copy(url = item.url.substringBefore("|ep")), cast, director, eps, emptyList())
    }

    override suspend fun playlist(item: Item): PlaylistData {
        val (_, itemId, _) = parse(item.url)
        val tracks = items(get("/Users/$userId/Items?ParentId=$itemId&SortBy=ParentIndexNumber,IndexNumber&Fields=Overview"))
        return PlaylistData(item, Paged(tracks, null))
    }

    override suspend fun streams(item: Item): List<StreamOption> {
        if (!handles(item) || !signedIn()) return emptyList()
        val (type, itemId, ep) = parse(item.url)
        val target = if (ep != null) {
            // Series item with ":season:episode" → find that episode's id.
            val (s, n) = ep
            val a = get("/Shows/$itemId/Episodes?UserId=$userId").optJSONArray("Items") ?: return emptyList()
            (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optInt("ParentIndexNumber") == s && it.optInt("IndexNumber") == n }?.optString("Id") ?: return emptyList()
        } else itemId
        val path = if (type == "audio") "Audio" else "Videos"
        return listOf(StreamOption("$server/$path/$target/stream?static=true&api_key=$token", "Phát trực tiếp (bản gốc)", source = name))
    }

    companion object {
        const val PREFIX = "jellyfin:"

        fun normalizeServer(s: String): String {
            val t = s.trim().trimEnd('/')
            if (t.isBlank()) throw AppError.Unavailable("Nhập địa chỉ máy chủ Jellyfin, ví dụ http://192.168.1.10:8096")
            return if (t.startsWith("http://") || t.startsWith("https://")) t else "http://$t"
        }

        /** "jellyfin:<type>:<id>" or "jellyfin:series:<id>:<season>:<episode>" */
        fun parse(url: String): Triple<String, String, Pair<Int, Int>?> {
            val p = url.removePrefix(PREFIX).split(":")
            val ep = if (p.size >= 4) (p[2].toIntOrNull() ?: 0) to (p[3].toIntOrNull() ?: 0) else null
            return Triple(p.getOrElse(0) { "" }, p.getOrElse(1) { "" }, ep)
        }

        fun map(o: JSONObject, server: String): Item? {
            val id = o.optString("Id").ifBlank { return null }
            val name = o.optString("Name")
            val type = o.optString("Type")
            val img = "$server/Items/$id/Images/Primary?maxHeight=480"
            val backdrop = if ((o.optJSONArray("BackdropImageTags")?.length() ?: 0) > 0) "$server/Items/$id/Images/Backdrop?maxWidth=1280" else null
            val year = o.optInt("ProductionYear", 0).takeIf { it > 0 }?.toString()
            val genres = o.optJSONArray("Genres")?.let { g -> (0 until g.length()).map { g.optString(it) }.take(2).joinToString(", ") }?.ifBlank { null }
            val runtime = o.optLong("RunTimeTicks", 0).takeIf { it > 0 }?.let { "${it / 600_000_000} phút" }
            return when (type) {
                "Movie" -> Item("${PREFIX}movie:$id", name, thumb = img, kind = Kind.MOVIE, backdrop = backdrop, description = o.optString("Overview").ifBlank { null },
                    year = year, rating = o.optDouble("CommunityRating", 0.0).takeIf { it > 0 }?.let { "%.1f".format(it) }, genres = genres, runtime = runtime)
                "Series" -> Item("${PREFIX}series:$id", name, thumb = img, kind = Kind.SERIES, backdrop = backdrop, description = o.optString("Overview").ifBlank { null }, year = year, genres = genres)
                "Episode" -> {
                    val sid = o.optString("SeriesId")
                    val s = o.optInt("ParentIndexNumber", 0); val n = o.optInt("IndexNumber", 0)
                    Item("${PREFIX}series:$sid:$s:$n", "${o.optString("SeriesName")} · S$s:E$n $name", thumb = "$server/Items/$sid/Images/Primary?maxHeight=480",
                        kind = Kind.SERIES, backdrop = "$server/Items/$sid/Images/Backdrop?maxWidth=1280", description = o.optString("Overview").ifBlank { null })
                }
                "Audio" -> Item("${PREFIX}audio:$id", name, author = o.optString("AlbumArtist").ifBlank { o.optJSONArray("Artists")?.optString(0) ?: "" },
                    thumb = o.optString("AlbumId").ifBlank { null }?.let { "$server/Items/$it/Images/Primary?maxHeight=300" } ?: img,
                    duration = o.optLong("RunTimeTicks", 0) / 10_000_000, kind = Kind.SONG)
                "MusicAlbum" -> Item("${PREFIX}album:$id", name, author = o.optString("AlbumArtist"), thumb = img, kind = Kind.ALBUM)
                else -> null
            }
        }
    }
}
