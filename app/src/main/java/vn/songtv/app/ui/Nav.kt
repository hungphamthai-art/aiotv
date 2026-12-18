package vn.songtv.app.ui

import vn.aio.core.designsystem.*
import android.view.KeyEvent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.songtv.app.player.PlayerManager

/** Entertainment areas: NEXORA CINEMA (films, series, anime, live TV) and NEXORA PLAY (YouTube, music). LIVE is kept for old saved choices. */
enum class Mode(val key: String, val home: Screen, val tabs: List<Pair<Screen, String>>) {
    CINEMA("cinema", Screen.Home, listOf(
        Screen.Home to "Trang chủ", Screen.Movies to "Phim lẻ", Screen.Series to "Phim bộ",
        Screen.Anime to "Anime", Screen.TV to "Truyền hình", Screen.Explore to "Khám phá", Screen.Library to "Danh sách",
    )),
    YOUTUBE("youtube", Screen.YouTube, listOf(
        Screen.YouTube to "Trang chủ", Screen.Shorts to "Shorts", Screen.Music to "Âm nhạc", Screen.Subs to "Kênh đăng ký", Screen.Library to "Thư viện",
    )),
    LIVE("live", Screen.TV, listOf(Screen.TV to "Kênh trực tiếp", Screen.IptvSetup to "Danh sách kênh"));

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: CINEMA }
}

sealed interface Screen {
    /** Start screen: choose Phim & Series, YouTube or Truyền hình. */
    data object Hub : Screen
    data object YouTube : Screen
    /** Film browsing grid with filters (type, sort, year, genre). */
    data object Explore : Screen
    data object IptvSetup : Screen
    data object Search : Screen
    data object Home : Screen
    data object Movies : Screen
    data object Series : Screen
    data object TV : Screen
    data object Anime : Screen
    data object Music : Screen
    data object Subs : Screen
    data object Library : Screen
    data object Settings : Screen
    data object Diagnostics : Screen
    data class Channel(val item: Item) : Screen
    data class Playlist(val item: Item) : Screen
    data class Detail(val item: Item) : Screen
    /** Pick a source (add-on stream, server file) for a movie or an episode. */
    data class Streams(val item: Item) : Screen
    /** Provider sign-ins and add-ons (Stremio, Jellyfin, Navidrome/Subsonic, files on this TV). */
    data object Accounts : Screen
    data object Video : Screen
    data object NowPlaying : Screen
    /** Listening statistics (top songs / artists from the account history). */
    data object MusicStats : Screen
    /** TikTok-style vertical feed of YouTube Shorts. */
    data object Shorts : Screen

    val isTab get() = this is Search || this is Home || this is Movies || this is Series || this is TV ||
        this is Anime || this is Music || this is Subs || this is Library || this is Settings ||
        this is YouTube || this is IptvSetup || this is Explore
    /** Screens drawn under a full-bleed hero, with the top bar floating over them. */
    val isHero get() = this is Home || this is Movies || this is Series || this is TV || this is Anime ||
        this is Detail
    val isFullscreen get() = this is Video || this is NowPlaying || this is Shorts
}

object Nav {
    val stack = mutableStateListOf<Screen>(Screen.Hub)
    val mode = mutableStateOf(Mode.CINEMA)

    /** Enter an area from the start screen (or the logo). */
    fun enter(m: Mode) {
        mode.value = m
        vn.songtv.app.data.Prefs.lastMode = m.key
        tab(m.home)
    }

    fun hub() = tab(Screen.Hub)

    /** Cold start with "remember my choice": open the last area with the gateway underneath. */
    fun enterOnStart() {
        val m = Mode.of(vn.songtv.app.data.Prefs.lastMode).let { if (it == Mode.LIVE) Mode.CINEMA else it }
        mode.value = m
        stack.clear(); stack.add(Screen.Hub); stack.add(m.home)
    }
    val menuFor = mutableStateOf<Item?>(null)
    val toast = mutableStateOf<String?>(null)

    val top get() = stack.last()

    fun go(s: Screen) {
        if (s.isFullscreen) stack.removeAll { it.isFullscreen }
        stack.add(s)
    }

    fun tab(s: Screen) {
        stack.clear(); stack.add(s)
    }

    /** @return false when the app should close */
    fun back(): Boolean {
        if (stack.size > 1) {
            val leaving = stack.removeAt(stack.lastIndex)
            if (leaving is Screen.Video && !PlayerManager.audioOnly.value) PlayerManager.stop()
            return true
        }
        val top = stack.last()
        if (top == Screen.Hub) return false
        if (top != mode.value.home) { tab(mode.value.home); return true }
        hub(); return true
    }

    /** Open any item: streams start playing, lists open their page. */
    fun open(item: Item, list: List<Item> = listOf(item), index: Int = 0, playAll: Boolean = false) {
        when (item.kind) {
            Kind.VIDEO -> {
                if (playAll) PlayerManager.play(list.filter { it.isStream }, list.filter { it.isStream }.indexOf(item).coerceAtLeast(0), audio = false)
                else PlayerManager.playOne(item, audio = false)
                go(Screen.Video)
            }
            Kind.SONG -> {
                if (playAll) {
                    val songs = list.filter { it.isStream }
                    PlayerManager.play(songs, songs.indexOf(item).coerceAtLeast(0), audio = true)
                } else {
                    // Like Spotify: the rest of the row plays next, then YouTube Music radio keeps going.
                    val songs = list.filter { it.isStream && it.kind == Kind.SONG }
                    val at = songs.indexOfFirst { it.key == item.key }.coerceAtLeast(0)
                    val rest = if (songs.isEmpty()) listOf(item) else songs.drop(at).take(60)
                    PlayerManager.play(rest, 0, audio = true, radio = true)
                }
                go(Screen.NowPlaying)
            }
            Kind.MOVIE, Kind.SERIES -> go(Screen.Detail(item))
            Kind.PLAYLIST, Kind.ALBUM -> go(Screen.Playlist(item))
            Kind.CHANNEL, Kind.ARTIST -> go(Screen.Channel(item))
        }
    }

    fun openPlayer() {
        if (PlayerManager.current.value == null) return
        go(if (PlayerManager.audioOnly.value) Screen.NowPlaying else Screen.Video)
    }
}

/** Lets the current screen see remote-control keys before views do. */
object KeyHub {
    var handler: ((KeyEvent) -> Boolean)? = null
}
