package vn.aio.provider.stremio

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
import org.json.JSONArray
import org.json.JSONObject
import vn.aio.core.data.Accounts
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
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
import vn.aio.core.storage.JsonFileStore
import vn.aio.provider.cinemeta.CinemetaProvider
import java.net.URLEncoder

/**
 * Stremio: the viewer's add-ons (from their Stremio account, or added by URL) give catalogs and
 * — most importantly — streams for Cinemeta movies and episodes. Add-ons are third-party: AIO TV
 * plays only direct links they return and the viewer is responsible for which add-ons they use.
 */
class StremioProvider(
    private val client: OkHttpClient,
    private val store: JsonFileStore,
    private val accounts: Accounts,
    private val api: String = "https://api.strem.io",
) : MediaProvider {
    override val id = "stremio"
    override val name = "Stremio"
    override val capabilities = setOf(Capability.CATALOG, Capability.SEARCH, Capability.METADATA, Capability.PLAYBACK, Capability.AUTH, Capability.SUBTITLES)

    val addons = MutableStateFlow<List<Addon>>(load())

    override fun handles(item: Item) = item.url.startsWith(PREFIX)

    // ---------------- add-on collection ----------------

    private fun load(): List<Addon> = store.read(FILE) { t ->
        val a = JSONArray(t)
        List(a.length()) { a.getJSONObject(it) }.mapNotNull { o ->
            runCatching { Addon(o.getString("transportUrl"), Protocol.parseManifest(o.getString("manifest"))) }.getOrNull()
        }
    } ?: emptyList()

    private fun save(list: List<Addon>) {
        addons.value = list
        val a = JSONArray(); list.forEach { a.put(JSONObject().put("transportUrl", it.transportUrl).put("manifest", it.manifest.raw)) }
        store.writeAsync(FILE, a.toString())
    }

    /** Installs an add-on from its manifest URL (checked by downloading the manifest). */
    suspend fun install(url: String): Addon {
        val u = Addon.normalize(url).let { if (it.endsWith("manifest.json")) it else it.trimEnd('/') + "/manifest.json" }
        if (!u.startsWith("http")) throw AppError.Unavailable("Địa chỉ add-on phải bắt đầu bằng https:// hoặc stremio://")
        val m = runCatching { Protocol.parseManifest(get(u)) }.getOrElse { throw if (it is AppError) it else AppError.Unavailable("Không đọc được manifest của add-on.") }
        val a = Addon(u, m)
        save(addons.value.filter { it.manifest.id != m.id } + a)
        return a
    }

    fun remove(a: Addon) = save(addons.value.filter { it.transportUrl != a.transportUrl })

    // ---------------- account ----------------

    private val authState = MutableStateFlow<AuthState>(accounts.account(id)?.let { AuthState.SignedIn(it) } ?: AuthState.SignedOut)

    override val auth: AuthProvider = object : AuthProvider {
        override val method = AuthMethod.SERVER_LOGIN
        override val state: StateFlow<AuthState> = authState
        /** Email + password are sent once to Stremio; only the returned authKey is kept (encrypted). */
        override suspend fun startSignIn(server: String?, user: String?, password: CharArray?) {
            val email = user?.trim().orEmpty()
            if (email.isBlank() || password == null || password.isEmpty()) throw AppError.Unavailable("Nhập email và mật khẩu Stremio.")
            val body = JSONObject().put("type", "Login").put("email", email).put("password", String(password)).put("facebook", false)
            java.util.Arrays.fill(password, ' ')
            val r = apiCall("login", body)
            val key = r.optString("authKey").ifBlank { throw AppError.Auth("Stremio") }
            val acc = Account(id, r.optJSONObject("user")?.optString("email")?.ifBlank { null } ?: email)
            accounts.saveSession(acc, key)
            authState.value = AuthState.SignedIn(acc)
            syncAddons()
            runCatching { syncWatched(force = true) }
        }
        override suspend fun signOut() {
            accounts.signOut(id); authState.value = AuthState.SignedOut
        }
    }

    /** Replaces local add-ons with the account's collection (keeps manually added ones too). */
    suspend fun syncAddons(): Int {
        val key = accounts.token(id) ?: throw AppError.Auth("Stremio")
        val r = apiCall("addonCollectionGet", JSONObject().put("type", "AddonCollectionGet").put("authKey", key).put("update", true))
        val a = r.optJSONArray("addons") ?: JSONArray()
        val remote = List(a.length()) { a.getJSONObject(it) }.mapNotNull { o ->
            val url = o.optString("transportUrl").ifBlank { return@mapNotNull null }
            val m = o.optJSONObject("manifest")?.toString() ?: return@mapNotNull null
            runCatching { Addon(Addon.normalize(url), Protocol.parseManifest(m)) }.getOrNull()
        }
        save((remote + addons.value).distinctBy { it.manifest.id })
        return remote.size
    }

    private suspend fun apiCall(method: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$api/api/$method").post(body.toString().toRequestBody("application/json".toMediaType())).build()
        val txt = try { client.newCall(req).execute().use { it.body.string() } } catch (e: Exception) { throw AppError.from(e) }
        val o = JSONObject(txt)
        o.optJSONObject("error")?.let { e ->
            throw if (e.optInt("code") in listOf(2, 3)) AppError.Unavailable("Sai email hoặc mật khẩu Stremio.") else AppError.Unavailable(e.optString("message", "Stremio từ chối yêu cầu."))
        }
        o.optJSONObject("result") ?: o.optJSONArray("result")?.let { JSONObject().put("items", it) } ?: throw AppError.Parse("Stremio")
    }

    // ---------------- catalogs ----------------

    /** Add-ons other than Cinemeta (already shown natively) that publish browsable catalogs. */
    private fun catalogAddons() = addons.value.filter { it.manifest.id != CINEMETA_ID && "catalog" in it.manifest.resources }

    /**
     * Stremio account library (what you watch in the Stremio apps): imported into the local
     * "Tiếp tục xem" / "Lịch sử xem" rows, newest wins. Read-only: AIO TV does not write to it.
     */
    private var lastSync = 0L
    /** Imports the Stremio watch state; returns how many titles came from the account (-1 = skipped). */
    suspend fun syncWatched(force: Boolean = false): Int {
        val key = accounts.token(id) ?: return -1
        if (!force && System.currentTimeMillis() - lastSync < 5 * 60_000) return -1
        val res = apiCall("datastoreGet", JSONObject().put("authKey", key).put("collection", "libraryItem").put("ids", JSONArray()).put("all", true))
        val arr = res.optJSONArray("items") ?: res.optJSONArray("result") ?: JSONArray()
        val list = Protocol.parseLibrary(arr)
        vn.aio.core.data.Library.importWatched(list)
        lastSync = System.currentTimeMillis()
        return list.size
    }

    override suspend fun rows(section: Section, page: Int): List<Row> {
        if (section == Section.HOME && page == 0) { runCatching { syncWatched() }; return emptyList() }
        val wanted: (CatalogDef) -> Boolean = when (section) {
            Section.MOVIES -> { c -> c.type == "movie" }
            Section.SERIES -> { c -> c.type == "series" }
            Section.ANIME -> { c -> c.type == "anime" || c.name.contains("anime", true) }
            Section.LIVE_TV -> { c -> c.type == "tv" || c.type == "channel" }
            Section.HOME -> { c -> c.type == "movie" || c.type == "series" }
            else -> { _ -> false }
        }
        // Home shows add-on rows on page 2 (after Cinemeta); the other sections on page 1.
        val myPage = if (section == Section.HOME) 2 else 1
        if (page != myPage) return emptyList()
        val defs = catalogAddons().flatMap { a -> a.manifest.catalogs.filter { !it.requiredExtra && wanted(it) }.map { a to it } }.take(16)
        return coroutineScope {
            defs.map { (a, c) ->
                async {
                    runCatching {
                        Row("${c.name} • ${a.manifest.name}", catalog(a, c), id = "stremio:${a.manifest.id}:${c.type}:${c.id}", source = id)
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
        }
    }

    private suspend fun catalog(a: Addon, c: CatalogDef, extra: String? = null): List<Item> {
        val path = "${a.base}/catalog/${c.type}/${enc(c.id)}${extra?.let { "/$it" } ?: ""}.json"
        val arr = JSONObject(get(path)).optJSONArray("metas") ?: return emptyList()
        return List(arr.length()) { arr.getJSONObject(it) }.mapNotNull { toItem(it, a) }
    }

    override suspend fun search(query: String, scope: SearchScope): List<Row> {
        if (scope != SearchScope.TITLES) return emptyList()
        val defs = catalogAddons().flatMap { a ->
            a.manifest.catalogs.filter { c -> c.type in listOf("movie", "series") && searchable(a, c) }.map { a to it }
        }.take(6)
        return coroutineScope {
            defs.map { (a, c) ->
                async { runCatching { Row("${c.name} • ${a.manifest.name}", catalog(a, c, "search=${enc(query)}"), id = "stremio:search:${a.manifest.id}:${c.id}", source = id) }.getOrNull() }
            }.awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
        }
    }

    private fun searchable(a: Addon, c: CatalogDef): Boolean = runCatching {
        val cats = JSONObject(a.manifest.raw).optJSONArray("catalogs") ?: return false
        (0 until cats.length()).map { cats.getJSONObject(it) }.firstOrNull { it.optString("id") == c.id && it.optString("type") == c.type }?.let { o ->
            val ex = o.optJSONArray("extra")
            (ex != null && (0 until ex.length()).any { ex.optJSONObject(it)?.optString("name") == "search" }) ||
                (o.optJSONArray("extraSupported")?.toString()?.contains("search") == true)
        } ?: false
    }.getOrDefault(false)

    /** IMDb ids are shown through Cinemeta (rich metadata); other ids stay with the add-on. */
    private fun toItem(o: JSONObject, a: Addon): Item? {
        val base = CinemetaProvider.toItem(o) ?: return null
        val (type, rawId) = CinemetaProvider.parse(base.url)
        return if (rawId.startsWith("tt")) base else base.copy(url = "$PREFIX${a.manifest.id}|$type|$rawId", kind = if (type == "movie") Kind.MOVIE else Kind.SERIES)
    }

    override suspend fun details(item: Item): TitleDetails {
        val (addonId, type, rawId) = parse(item.url)
        val a = addons.value.firstOrNull { it.manifest.id == addonId && it.manifest.supports("meta", type, rawId) }
            ?: addons.value.firstOrNull { it.manifest.supports("meta", type, rawId) } ?: throw AppError.NotFound("Thông tin phim")
        val m = JSONObject(get("${a.base}/meta/$type/${enc(rawId)}.json")).optJSONObject("meta") ?: throw AppError.NotFound("Phim")
        val d = CinemetaProvider.parseMeta(m, item)
        return d.copy(item = d.item.copy(url = item.url))
    }

    // ---------------- streams ----------------

    override suspend fun streams(item: Item): List<StreamOption> {
        val (type, sid) = streamId(item) ?: return emptyList()
        val list = addons.value.filter { it.manifest.supports("stream", type, sid) }
        return coroutineScope {
            list.map { a ->
                async { runCatching { Protocol.parseStreams(get("${a.base}/stream/$type/${enc(sid)}.json"), a.manifest.name) }.getOrDefault(emptyList()) }
            }.awaitAll().flatten()
        }
    }

    /** Subtitles from subtitle add-ons (OpenSubtitles v3 …): GET /subtitles/{type}/{id}.json */
    override suspend fun subtitles(item: Item): List<vn.aio.core.model.SubtitleRef> {
        val (type, sid) = streamId(item) ?: return emptyList()
        val list = addons.value.filter { it.manifest.supports("subtitles", type, sid) }
        return coroutineScope {
            list.map { a ->
                async { runCatching { Protocol.parseSubtitles(get("${a.base}/subtitles/$type/${enc(sid)}.json"), a.manifest.name) }.getOrDefault(emptyList()) }
            }.awaitAll().flatten()
        }
    }

    val hasSubtitleAddon get() = addons.value.any { "subtitles" in it.manifest.resources }

    /** Stremio stream id: "tt123" for a movie, "tt123:1:2" for an episode. */
    private fun streamId(item: Item): Pair<String, String>? = when {
        item.url.startsWith("cinemeta:") -> {
            val (type, id) = CinemetaProvider.parse(item.url)
            if (type == "series" && id.count { it == ':' } < 2) null else type to id
        }
        item.url.startsWith(PREFIX) -> { val (_, t, id) = parse(item.url); t to id }
        else -> null
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) throw AppError.Unavailable("Add-on trả lỗi ${r.code}.")
                r.body.string()
            }
        } catch (e: AppError) { throw e } catch (e: IllegalArgumentException) { throw AppError.Unavailable("Địa chỉ add-on không hợp lệ.") } catch (e: Exception) { throw AppError.from(e) }
    }

    companion object {
        const val PREFIX = "stremio:"
        const val FILE = "addons.json"
        const val CINEMETA_ID = "com.linvo.cinemeta"
        /** Stremio's official OpenSubtitles add-on (installed by default in Stremio accounts). */
        const val OPENSUBTITLES_URL = "https://opensubtitles-v3.strem.io/manifest.json"
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        /** "stremio:addonId|type|id" */
        fun parse(url: String): Triple<String, String, String> {
            val p = url.removePrefix(PREFIX).split("|")
            return Triple(p.getOrElse(0) { "" }, p.getOrElse(1) { "movie" }, p.drop(2).joinToString("|"))
        }
    }
}
