package vn.aio.provider.subsonic

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import vn.aio.core.data.Accounts
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Paged
import vn.aio.core.model.PlaylistData
import vn.aio.core.model.Row
import vn.aio.core.model.StreamOption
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
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Subsonic-compatible music servers (Navidrome, Airsonic, Gonic…). Uses the token method of the
 * Subsonic API: the password is used once to compute md5(password + salt); only that token and
 * salt are stored (encrypted), never the password.
 */
class SubsonicProvider(private val client: OkHttpClient, private val accounts: Accounts) : MediaProvider {
    override val id = "subsonic"
    override val name = "Navidrome / Subsonic"
    override val capabilities = setOf(Capability.CATALOG, Capability.SEARCH, Capability.PLAYBACK, Capability.COLLECTIONS, Capability.MUSIC, Capability.AUTH)

    override fun handles(item: Item) = item.url.startsWith(PREFIX)

    private val authState = MutableStateFlow<AuthState>(accounts.account(id)?.let { AuthState.SignedIn(it) } ?: AuthState.SignedOut)

    /** token = "user\nmd5\nsalt" */
    private fun creds(): Triple<String, String, String>? {
        val srv = accounts.account(id)?.server ?: return null
        val t = accounts.token(id)?.split("\n") ?: return null
        if (t.size != 3) return null
        return Triple(srv, t[0], "u=${enc(t[0])}&t=${t[1]}&s=${t[2]}")
    }

    private fun url(method: String, params: String = ""): String {
        val (srv, _, auth) = creds() ?: throw AppError.Auth(name)
        return "$srv/rest/$method?$auth&v=1.16.1&c=AIO-TV&f=json" + (if (params.isNotEmpty()) "&$params" else "")
    }

    override val auth: AuthProvider = object : AuthProvider {
        override val method = AuthMethod.SERVER_LOGIN
        override val state: StateFlow<AuthState> = authState
        override suspend fun startSignIn(server: String?, user: String?, password: CharArray?) {
            val srv = normalizeServer(server ?: "")
            val u = user?.trim().orEmpty()
            if (u.isBlank() || password == null) throw AppError.Unavailable("Nhập tên đăng nhập và mật khẩu.")
            val salt = salt()
            val tok = md5(String(password) + salt)
            password.fill(' ')
            val test = "$srv/rest/ping?u=${enc(u)}&t=$tok&s=$salt&v=1.16.1&c=AIO-TV&f=json"
            val r = call(test)
            if (r.optString("status") != "ok") throw AppError.Unavailable(r.optJSONObject("error")?.optString("message")?.ifBlank { null } ?: "Sai tên đăng nhập hoặc mật khẩu.")
            val acc = Account(id, u, srv)
            accounts.saveSession(acc, "$u\n$tok\n$salt")
            authState.value = AuthState.SignedIn(acc)
        }
        override suspend fun signOut() { accounts.signOut(id); authState.value = AuthState.SignedOut }
    }

    private suspend fun call(u: String): JSONObject = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(u).build()).execute().use { r ->
                if (!r.isSuccessful) throw AppError.Unavailable("Máy chủ nhạc trả lỗi ${r.code}.")
                JSONObject(r.body.string()).optJSONObject("subsonic-response") ?: throw AppError.Parse(name)
            }
        } catch (e: AppError) { throw e } catch (e: IllegalArgumentException) { throw AppError.Unavailable("Địa chỉ máy chủ không hợp lệ.") } catch (e: Exception) { throw AppError.from(e) }
    }

    private fun cover(id: String?) = id?.let { runCatching { url("getCoverArt", "id=${enc(it)}&size=300") }.getOrNull() }

    private fun albums(o: JSONObject?): List<Item> {
        val a = o?.optJSONArray("album") ?: return emptyList()
        return List(a.length()) { a.getJSONObject(it) }.map { x ->
            Item("${PREFIX}album:${x.optString("id")}", x.optString("name").ifBlank { x.optString("title") }, author = x.optString("artist"),
                thumb = cover(x.optString("coverArt").ifBlank { null }), kind = Kind.ALBUM, count = x.optLong("songCount", -1))
        }
    }

    private fun songs(a: JSONArray?): List<Item> = if (a == null) emptyList() else List(a.length()) { a.getJSONObject(it) }.map { x ->
        Item("${PREFIX}song:${x.optString("id")}", x.optString("title"), author = x.optString("artist"),
            thumb = cover(x.optString("coverArt").ifBlank { null }), duration = x.optLong("duration", -1), kind = Kind.SONG)
    }

    override suspend fun rows(section: Section, page: Int): List<Row> {
        if (creds() == null || page != 0 || (section != Section.MUSIC && section != Section.PERSONAL)) return emptyList()
        val specs = listOf("newest" to "Mới thêm", "recent" to "Nghe gần đây", "frequent" to "Hay nghe", "random" to "Ngẫu nhiên")
        return coroutineScope {
            specs.map { (t, label) ->
                async { runCatching { Row("Máy chủ nhạc: $label", albums(call(url("getAlbumList2", "type=$t&size=30")).optJSONObject("albumList2")), id = "subsonic:$t", source = id) }.getOrNull() }
            }.awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
        }
    }

    override suspend fun search(query: String, scope: SearchScope): List<Row> {
        if (creds() == null || scope != SearchScope.MUSIC) return emptyList()
        val r = call(url("search3", "query=${enc(query)}&songCount=30&albumCount=20&artistCount=0")).optJSONObject("searchResult3")
        return listOf(
            Row("Máy chủ nhạc: bài hát", songs(r?.optJSONArray("song")), id = "subsonic:search:songs", source = id),
            Row("Máy chủ nhạc: album", albums(r), id = "subsonic:search:albums", source = id),
        ).filter { it.items.isNotEmpty() }
    }

    override suspend fun playlist(item: Item): PlaylistData {
        val albumId = item.url.removePrefix("${PREFIX}album:")
        val a = call(url("getAlbum", "id=${enc(albumId)}")).optJSONObject("album")
        return PlaylistData(item, Paged(songs(a?.optJSONArray("song")), null))
    }

    override suspend fun streams(item: Item): List<StreamOption> {
        if (!item.url.startsWith("${PREFIX}song:") || creds() == null) return emptyList()
        return listOf(StreamOption(url("stream", "id=${enc(item.url.removePrefix("${PREFIX}song:"))}"), item.title, source = name))
    }

    companion object {
        const val PREFIX = "subsonic:"
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
        private fun salt() = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        fun normalizeServer(s: String): String {
            val t = s.trim().trimEnd('/')
            if (t.isBlank()) throw AppError.Unavailable("Nhập địa chỉ máy chủ, ví dụ http://192.168.1.10:4533")
            return if (t.startsWith("http://") || t.startsWith("https://")) t else "http://$t"
        }
    }
}
