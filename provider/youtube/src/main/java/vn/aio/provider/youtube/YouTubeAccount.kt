package vn.aio.provider.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import org.json.JSONObject
import vn.aio.core.data.Accounts
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.provider.Account
import vn.aio.core.provider.AppError
import vn.aio.core.provider.AuthMethod
import vn.aio.core.provider.AuthProvider
import vn.aio.core.provider.AuthState

/**
 * Google sign-in for YouTube with the official OAuth 2.0 device flow ("TVs and limited input
 * devices"): the TV shows a code (and a QR code for google.com/device), the viewer approves on a
 * phone. Uses the viewer's own OAuth client (Google Cloud project with YouTube Data API v3).
 * Only the refresh token is stored, encrypted with the Android Keystore; never the password.
 * Playback stays ad-free through NewPipe; the account is used for subscriptions, likes, playlists.
 */
class YouTubeAccount(
    private val client: OkHttpClient,
    private val accounts: Accounts,
    /** client id / secret: from the build (local file) or entered on the TV */
    private val credentials: () -> Pair<String, String>?,
) : AuthProvider {
    companion object {
        const val ID = "youtube"
        const val SCOPE = "https://www.googleapis.com/auth/youtube"
        private const val API = "https://www.googleapis.com/youtube/v3"
        const val WATCH_PLAYLIST = "Đã xem trên NEXORA"
    }

    override val method = AuthMethod.DEVICE_CODE
    private val st = MutableStateFlow<AuthState>(accounts.account(ID)?.let { AuthState.SignedIn(it) } ?: AuthState.SignedOut)
    override val state: StateFlow<AuthState> = st

    val configured get() = credentials()?.let { it.first.isNotBlank() } == true

    private var access: String? = null
    private var accessUntil = 0L

    private suspend fun post(url: String, form: Map<String, String>): JSONObject = withContext(Dispatchers.IO) {
        val body = FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        try {
            client.newCall(Request.Builder().url(url).post(body).build()).execute().use { JSONObject(it.body.string()) }
        } catch (e: Exception) { throw AppError.from(e) }
    }

    /** Shows the code (state Pending) and waits until the viewer approves, refuses or it expires. */
    override suspend fun startSignIn(server: String?, user: String?, password: CharArray?) {
        val (id, secret) = credentials()?.takeIf { it.first.isNotBlank() } ?: throw AppError.Unavailable("Chưa có Client ID của Google (xem hướng dẫn ở mục YouTube).")
        val d = post("https://oauth2.googleapis.com/device/code", mapOf("client_id" to id, "scope" to SCOPE))
        d.optString("error").takeIf { it.isNotBlank() }?.let { throw AppError.Unavailable("Google từ chối: $it ${d.optString("error_description")}") }
        val code = d.getString("device_code")
        st.value = AuthState.Pending(d.getString("user_code"), d.optString("verification_url", "https://www.google.com/device"))
        var interval = d.optLong("interval", 5)
        val until = System.currentTimeMillis() + d.optLong("expires_in", 1800) * 1000
        while (System.currentTimeMillis() < until) {
            delay(interval * 1000)
            val t = post("https://oauth2.googleapis.com/token", mapOf(
                "client_id" to id, "client_secret" to secret, "device_code" to code,
                "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
            ))
            when (t.optString("error")) {
                "" -> {
                    access = t.getString("access_token"); accessUntil = System.currentTimeMillis() + (t.optLong("expires_in", 3600) - 60) * 1000
                    val name = runCatching { channelName() }.getOrNull() ?: "Tài khoản Google"
                    val acc = Account(ID, name)
                    accounts.saveSession(acc, t.optString("access_token"), t.optString("refresh_token"))
                    st.value = AuthState.SignedIn(acc)
                    return
                }
                "authorization_pending" -> {}
                "slow_down" -> interval += 5
                "access_denied" -> { st.value = AuthState.SignedOut; throw AppError.Unavailable("Bạn đã từ chối trên điện thoại.") }
                else -> { st.value = AuthState.SignedOut; throw AppError.Unavailable("Đăng nhập thất bại: ${t.optString("error")}") }
            }
        }
        st.value = AuthState.SignedOut
        throw AppError.Unavailable("Mã đã hết hạn. Thử lại.")
    }

    fun cancel() { if (st.value is AuthState.Pending) st.value = AuthState.SignedOut }

    override suspend fun signOut() {
        accounts.refreshToken(ID)?.let { tok -> runCatching { post("https://oauth2.googleapis.com/revoke", mapOf("token" to tok)) } }
        accounts.signOut(ID); access = null; likedCache = null; watchedCache = null; watchPlaylist = null; recorded.clear(); st.value = AuthState.SignedOut
    }

    private suspend fun token(): String {
        access?.takeIf { System.currentTimeMillis() < accessUntil }?.let { return it }
        val (id, secret) = credentials() ?: throw AppError.Auth("YouTube")
        val refresh = accounts.refreshToken(ID) ?: throw AppError.Auth("YouTube")
        val t = post("https://oauth2.googleapis.com/token", mapOf("client_id" to id, "client_secret" to secret, "refresh_token" to refresh, "grant_type" to "refresh_token"))
        if (t.optString("error") == "invalid_grant") { accounts.signOut(ID); st.value = AuthState.SignedOut; throw AppError.Auth("YouTube") }
        access = t.optString("access_token").ifBlank { throw AppError.Auth("YouTube") }
        accessUntil = System.currentTimeMillis() + (t.optLong("expires_in", 3600) - 60) * 1000
        return access!!
    }

    private suspend fun api(method: String, path: String, body: String? = null): JSONObject {
        val tok = token()
        return withContext(Dispatchers.IO) {
            val rb = Request.Builder().url("$API/$path").header("Authorization", "Bearer $tok")
            when (method) {
                "POST" -> rb.post((body ?: "").toRequestBody(if (body == null) null else "application/json".toMediaTypeOrNull()))
                "DELETE" -> rb.delete()
            }
            client.newCall(rb.build()).execute().use { r ->
                val txt = r.body.string()
                if (!r.isSuccessful) throw AppError.Unavailable("YouTube API ${r.code}: " + runCatching { JSONObject(txt).getJSONObject("error").getString("message") }.getOrDefault(""))
                if (txt.isBlank()) JSONObject() else JSONObject(txt)
            }
        }
    }

    val signedIn get() = st.value is AuthState.SignedIn

    private suspend fun channelName(): String? =
        api("GET", "channels?part=snippet&mine=true").optJSONArray("items")?.optJSONObject(0)?.optJSONObject("snippet")?.optString("title")

    private fun thumb(sn: JSONObject?) = sn?.optJSONObject("thumbnails")?.let { t ->
        listOf("maxres", "standard", "high", "medium", "default").firstNotNullOfOrNull { t.optJSONObject(it)?.optString("url") }
    }

    /** Channels the account is subscribed to (all pages, up to 500). */
    suspend fun subscriptions(): List<Item> {
        val out = ArrayList<Item>(); var page: String? = null
        do {
            val r = api("GET", "subscriptions?part=snippet&mine=true&maxResults=50&order=relevance" + (page?.let { "&pageToken=$it" } ?: ""))
            val a = r.optJSONArray("items")
            for (i in 0 until (a?.length() ?: 0)) {
                val sn = a!!.getJSONObject(i).getJSONObject("snippet")
                val cid = sn.getJSONObject("resourceId").optString("channelId")
                out += Item("https://www.youtube.com/channel/$cid", sn.optString("title"), thumb = thumb(sn), kind = Kind.CHANNEL)
            }
            page = r.optString("nextPageToken").ifBlank { null }
        } while (page != null && out.size < 500)
        return out
    }

    private var likedCache: Pair<Long, List<Pair<Item, String>>>? = null

    /** Everything the account liked (newest first, up to 150) with its YouTube category id; cached 10 min. */
    private suspend fun liked(): List<Pair<Item, String>> {
        likedCache?.takeIf { System.currentTimeMillis() - it.first < 600_000 }?.let { return it.second }
        val out = ArrayList<Pair<Item, String>>(); var page: String? = null
        do {
            val r = api("GET", "videos?part=snippet,contentDetails&myRating=like&maxResults=50&hl=vi" + (page?.let { "&pageToken=$it" } ?: ""))
            val a = r.optJSONArray("items")
            for (i in 0 until (a?.length() ?: 0)) {
                val v = a!!.getJSONObject(i); val sn = v.getJSONObject("snippet")
                out += Item("https://www.youtube.com/watch?v=${v.getString("id")}", sn.optJSONObject("localized")?.optString("title")?.ifBlank { null } ?: sn.optString("title"), author = sn.optString("channelTitle"),
                    authorUrl = "https://www.youtube.com/channel/${sn.optString("channelId")}", thumb = thumb(sn),
                    duration = isoSeconds(v.optJSONObject("contentDetails")?.optString("duration")), kind = Kind.VIDEO) to sn.optString("categoryId")
            }
            page = r.optString("nextPageToken").ifBlank { null }
        } while (page != null && out.size < 150)
        likedCache = System.currentTimeMillis() to out
        return out
    }

    /** YouTube categories the account likes most (music and "people & blogs" left out), most first. */
    suspend fun likedCategories(): List<String> = liked().map { it.second }.filter { it.isNotBlank() && it != "10" && it != "22" }
        .groupingBy { it }.eachCount().entries.filter { it.value >= 2 }.sortedByDescending { it.value }.map { it.key }

    /** What is popular in Vietnam right now in one YouTube category (Data API "mostPopular" chart). */
    suspend fun popular(category: String, region: String = "VN", max: Int = 30): List<Item> {
        val r = api("GET", "videos?part=snippet,contentDetails,statistics&chart=mostPopular&regionCode=$region&videoCategoryId=$category&maxResults=$max&hl=vi")
        val a = r.optJSONArray("items") ?: return emptyList()
        return (0 until a.length()).map { i ->
            val v = a.getJSONObject(i); val sn = v.getJSONObject("snippet")
            Item("https://www.youtube.com/watch?v=${v.getString("id")}", sn.optJSONObject("localized")?.optString("title")?.ifBlank { null } ?: sn.optString("title"), author = sn.optString("channelTitle"),
                authorUrl = "https://www.youtube.com/channel/${sn.optString("channelId")}", thumb = thumb(sn),
                duration = isoSeconds(v.optJSONObject("contentDetails")?.optString("duration")), kind = Kind.VIDEO,
                views = v.optJSONObject("statistics")?.optString("viewCount")?.toLongOrNull() ?: -1, uploaded = sn.optString("publishedAt").ifBlank { null })
        }
    }

    /** Videos the account liked (music videos included: YouTube lists them as videos). */
    suspend fun likedVideos(): List<Item> = liked().map { it.first }

    /** Liked videos in YouTube's Music category, as songs (played in the music player). */
    suspend fun likedMusic(): List<Item> = liked().filter { it.second == "10" }.map { (v, _) ->
        v.copy(url = v.url.replace("www.youtube.com", "music.youtube.com"), kind = Kind.SONG,
            author = v.author.removeSuffix(" - Topic"))
    }

    // ---------- "Đã xem trên NEXORA": watches recorded on the account ----------
    // The YouTube Data API cannot write the account's real watch history (only the YouTube apps can),
    // so videos watched here go into a private playlist on the account instead. It is visible in the
    // YouTube app (Library → Playlists) and the suggestions here read it back.

    private var watchPlaylist: String? = null
    private val recorded = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    private var watchedCache: Pair<Long, List<Item>>? = null

    private suspend fun watchPlaylistId(create: Boolean): String? {
        watchPlaylist?.let { return it }
        val a = api("GET", "playlists?part=snippet&mine=true&maxResults=50").optJSONArray("items")
        val found = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }
            .firstOrNull { it.getJSONObject("snippet").optString("title") == WATCH_PLAYLIST }?.getString("id")
        watchPlaylist = found ?: if (!create) return null else api("POST", "playlists?part=snippet,status", JSONObject()
            .put("snippet", JSONObject().put("title", WATCH_PLAYLIST).put("description", "Video đã xem trên NEXORA (TV). Do ứng dụng NEXORA tạo."))
            .put("status", JSONObject().put("privacyStatus", "private")).toString()).getString("id")
        return watchPlaylist
    }

    /** Records a watched video on the account (newest first, no repeats in a row). */
    suspend fun recordWatched(videoId: String) {
        if (!signedIn || !recorded.add(videoId)) return
        val pl = watchPlaylistId(create = true) ?: return
        api("POST", "playlistItems?part=snippet", JSONObject().put("snippet", JSONObject()
            .put("playlistId", pl).put("position", 0)
            .put("resourceId", JSONObject().put("kind", "youtube#video").put("videoId", videoId))).toString())
        watchedCache = null
    }

    /** Videos recorded by [recordWatched], newest first (up to 100); cached 10 min. */
    suspend fun watchedHere(): List<Item> {
        watchedCache?.takeIf { System.currentTimeMillis() - it.first < 600_000 }?.let { return it.second }
        val pl = watchPlaylistId(create = false) ?: return emptyList()
        val out = ArrayList<Item>(); var page: String? = null
        do {
            val r = api("GET", "playlistItems?part=snippet&maxResults=50&playlistId=$pl" + (page?.let { "&pageToken=$it" } ?: ""))
            val a = r.optJSONArray("items")
            for (i in 0 until (a?.length() ?: 0)) {
                val sn = a!!.getJSONObject(i).getJSONObject("snippet")
                val vid = sn.optJSONObject("resourceId")?.optString("videoId") ?: continue
                val ch = sn.optString("videoOwnerChannelTitle")
                val title = sn.optString("title")
                if (title == "Deleted video" || title == "Private video") continue
                val music = Takeout.looksLikeMusic(title, ch)
                out += Item(if (music) "https://music.youtube.com/watch?v=$vid" else "https://www.youtube.com/watch?v=$vid", title,
                    author = ch.removeSuffix(" - Topic"), authorUrl = sn.optString("videoOwnerChannelId").ifBlank { null }?.let { "https://www.youtube.com/channel/$it" },
                    thumb = thumb(sn), kind = if (music) Kind.SONG else Kind.VIDEO)
            }
            page = r.optString("nextPageToken").ifBlank { null }
        } while (page != null && out.size < 100)
        watchedCache = System.currentTimeMillis() to out
        return out
    }

    /** Videos of one playlist through the account (works for private / unlisted ones too). */
    suspend fun playlistItems(listId: String, max: Int = 300): List<Item> {
        val out = ArrayList<Item>(); var page: String? = null
        do {
            val r = api("GET", "playlistItems?part=snippet&maxResults=50&playlistId=$listId" + (page?.let { "&pageToken=$it" } ?: ""))
            val a = r.optJSONArray("items")
            for (i in 0 until (a?.length() ?: 0)) {
                val sn = a!!.getJSONObject(i).getJSONObject("snippet")
                val vid = sn.optJSONObject("resourceId")?.optString("videoId") ?: continue
                val title = sn.optString("title")
                if (title == "Deleted video" || title == "Private video") continue
                out += Item("https://www.youtube.com/watch?v=$vid", title, author = sn.optString("videoOwnerChannelTitle").removeSuffix(" - Topic"),
                    authorUrl = sn.optString("videoOwnerChannelId").ifBlank { null }?.let { "https://www.youtube.com/channel/$it" },
                    thumb = thumb(sn), kind = Kind.VIDEO)
            }
            page = r.optString("nextPageToken").ifBlank { null }
        } while (page != null && out.size < max)
        return out
    }

    /** The account's own playlists. */
    suspend fun playlists(): List<Item> {
        val a = api("GET", "playlists?part=snippet,contentDetails&mine=true&maxResults=50").optJSONArray("items") ?: return emptyList()
        return List(a.length()) { a.getJSONObject(it) }.map { p ->
            val sn = p.getJSONObject("snippet")
            Item("https://www.youtube.com/playlist?list=${p.getString("id")}", sn.optString("title"), author = sn.optString("channelTitle"),
                thumb = thumb(sn), kind = Kind.PLAYLIST, count = p.optJSONObject("contentDetails")?.optLong("itemCount", -1) ?: -1)
        }
    }

    /** "like", "dislike" or "none". */
    suspend fun rating(videoId: String): String =
        api("GET", "videos/getRating?id=$videoId").optJSONArray("items")?.optJSONObject(0)?.optString("rating") ?: "none"

    suspend fun rate(videoId: String, rating: String) { api("POST", "videos/rate?id=$videoId&rating=$rating") }

    suspend fun subscribe(channelId: String) {
        api("POST", "subscriptions?part=snippet", JSONObject().put("snippet", JSONObject().put("resourceId",
            JSONObject().put("kind", "youtube#channel").put("channelId", channelId))).toString())
    }

    private fun isoSeconds(d: String?): Long {
        val m = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""").find(d ?: return -1) ?: return -1
        return (m.groupValues[1].toLongOrNull() ?: 0) * 3600 + (m.groupValues[2].toLongOrNull() ?: 0) * 60 + (m.groupValues[3].toLongOrNull() ?: 0)
    }
}
