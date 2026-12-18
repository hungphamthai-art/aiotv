package vn.aio.core.provider

import kotlinx.coroutines.flow.StateFlow
import vn.aio.core.model.ChannelData
import vn.aio.core.model.Item
import vn.aio.core.model.LyricLine
import vn.aio.core.model.Paged
import vn.aio.core.model.PlaylistData
import vn.aio.core.model.Row
import vn.aio.core.model.TitleDetails

/** What a provider can do. The UI only offers actions the owning provider declares. */
enum class Capability { SUBTITLES, CATALOG, SEARCH, SUGGESTIONS, METADATA, COLLECTIONS, PLAYBACK, LIVE, MUSIC, LYRICS, AUTH, SUBSCRIPTIONS }

/** Top-level destinations; providers contribute rows to the ones they support. */
enum class Section {
    HOME, MOVIES, SERIES, LIVE_TV, ANIME, MUSIC, SUBSCRIPTIONS, YOUTUBE,
    /** The viewer's own media: Jellyfin, Subsonic/Navidrome, files on this TV. */
    PERSONAL,
    /** Short vertical videos (YouTube Shorts), watched one after another. */
    SHORTS,
}

enum class SearchScope { VIDEOS, MUSIC, TITLES }

/**
 * A content source (YouTube, YouTube Music, Cinemeta/Stremio, later Jellyfin, Subsonic, radio,
 * local media). Every member has a safe default, so a provider implements only what it supports.
 * Providers are reached only through the repository (`Media`), never from UI code.
 */
interface MediaProvider {
    val id: String
    val name: String
    val capabilities: Set<Capability>

    /** Account/session handling; null when the provider needs no sign-in. */
    val auth: AuthProvider? get() = null

    /** True when [item] belongs to this provider (decides who serves details, playlists, playback). */
    fun handles(item: Item): Boolean

    /**
     * Rows for a section, in pages: page 0 is what the screen shows first (fast), later pages are
     * loaded while the viewer browses ("tải thêm"). Return an empty list when there are no more.
     * Row ids must be "<providerId>:<name>" so the repository can order them.
     */
    suspend fun rows(section: Section, page: Int = 0): List<Row> = emptyList()

    suspend fun search(query: String, scope: SearchScope): List<Row> = emptyList()

    /** Paged search (endless list). Null when the provider has no paging. */
    suspend fun searchPaged(query: String, scope: SearchScope): Paged? = null

    suspend fun suggestions(query: String): List<String> = emptyList()

    suspend fun details(item: Item): TitleDetails = throw AppError.Unsupported(name)

    suspend fun playlist(item: Item): PlaylistData = throw AppError.Unsupported(name)

    suspend fun channel(item: Item): ChannelData = throw AppError.Unsupported(name)

    suspend fun lyrics(item: Item): List<LyricLine>? = null

    /**
     * Playable sources for [item] that this provider can offer, even for items it does not own
     * (a Stremio add-on offers streams for a Cinemeta movie). Empty = none.
     */
    suspend fun streams(item: Item): List<vn.aio.core.model.StreamOption> = emptyList()

    /** One page of a filtered catalog (grid browsing); empty when unsupported or at the end. */
    suspend fun catalogPage(q: vn.aio.core.model.CatalogQuery, skip: Int): List<Item> = emptyList()

    /** Genres this provider can filter by, value → Vietnamese label. */
    fun genres(kind: vn.aio.core.model.Kind): List<Pair<String, String>> = emptyList()

    /** Comments for [item], newest page first; null when the provider has none. */
    suspend fun comments(item: Item): vn.aio.core.model.CommentPage? = null

    /** External subtitles for [item] (e.g. Stremio subtitle add-ons such as OpenSubtitles). */
    suspend fun subtitles(item: Item): List<vn.aio.core.model.SubtitleRef> = emptyList()
}

// ---------------- errors ----------------

/** Errors every layer understands; [message] is ready to show on a TV (Vietnamese). */
sealed class AppError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Network(cause: Throwable? = null) : AppError("Không có kết nối mạng. Kiểm tra Wi-Fi/Ethernet rồi thử lại.", cause)
    class Timeout(cause: Throwable? = null) : AppError("Máy chủ phản hồi quá lâu. Thử lại sau.", cause)
    class NotFound(what: String = "Nội dung") : AppError("$what không tồn tại hoặc đã bị xoá.")
    class Unavailable(reason: String, cause: Throwable? = null) : AppError(reason, cause)
    class Unsupported(provider: String) : AppError("$provider chưa hỗ trợ thao tác này.")
    class Auth(provider: String) : AppError("Cần đăng nhập $provider để xem nội dung này.")
    class Parse(provider: String, cause: Throwable? = null) : AppError("Dữ liệu từ $provider không đọc được.", cause)
    class Unknown(cause: Throwable? = null) : AppError("Đã xảy ra lỗi: ${cause?.message ?: "không rõ"}", cause)

    companion object {
        /** Generic mapping; providers map their own SDK exceptions first. */
        fun from(t: Throwable): AppError = when (t) {
            is AppError -> t
            is java.net.SocketTimeoutException -> Timeout(t)
            is java.net.UnknownHostException, is java.net.ConnectException -> Network(t)
            is java.io.IOException -> Network(t)
            is org.json.JSONException -> Parse("nguồn", t)
            else -> Unknown(t)
        }
    }
}

// ---------------- authentication ----------------

enum class AuthMethod {
    /** Code shown on the TV, confirmed on a phone (Google/YouTube OAuth device flow, Stremio link). */
    DEVICE_CODE,
    /** Server URL + user name + password exchanged once for a token (Jellyfin, Subsonic/Navidrome). */
    SERVER_LOGIN,
}

data class Account(val providerId: String, val displayName: String, val server: String? = null)

sealed interface AuthState {
    data object SignedOut : AuthState
    data class Pending(val userCode: String, val verifyUrl: String) : AuthState
    data class SignedIn(val account: Account) : AuthState
    data class Failed(val error: AppError) : AuthState
}

/**
 * Sign-in for one provider. Implementations keep only tokens, in the encrypted store (Android
 * Keystore); passwords are used once for the exchange and never written anywhere.
 */
interface AuthProvider {
    val method: AuthMethod
    val state: StateFlow<AuthState>
    suspend fun startSignIn(server: String? = null, user: String? = null, password: CharArray? = null)
    suspend fun signOut()
}
