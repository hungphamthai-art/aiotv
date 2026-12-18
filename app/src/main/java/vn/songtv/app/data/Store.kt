package vn.songtv.app.data

import vn.aio.core.designsystem.*
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

/** User settings. */
object Prefs {
    private lateinit var sp: SharedPreferences
    val version = MutableStateFlow(0)

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }

    /** Compose-observable twin of [version]: every getter reads it, so any screen showing a
     *  setting redraws when it changes (Settings rows looked "locked" without this). */
    private val tick = androidx.compose.runtime.mutableIntStateOf(0)
    private fun bump() { version.value++; tick.intValue++ }

    var maxHeight: Int
        get() = tick.intValue.let { sp.getInt("maxHeight", 1080) }
        set(v) { sp.edit().putInt("maxHeight", v).apply(); bump() }

    /** 0 = off, 1 = show a skip button, 2 = skip automatically */
    var sponsorMode: Int
        get() = tick.intValue.let { sp.getInt("sponsorMode", 1) }
        set(v) { sp.edit().putInt("sponsorMode", v).apply(); bump() }

    var autoplay: Boolean
        get() = tick.intValue.let { sp.getBoolean("autoplay", true) }
        set(v) { sp.edit().putBoolean("autoplay", v).apply(); bump() }

    var afr: Boolean
        get() = tick.intValue.let { sp.getBoolean("afr", true) }
        set(v) { sp.edit().putBoolean("afr", v).apply(); bump() }

    var backgroundVideo: Boolean
        get() = tick.intValue.let { sp.getBoolean("bgVideo", false) }
        set(v) { sp.edit().putBoolean("bgVideo", v).apply(); bump() }

    var preferHw: Boolean
        get() = tick.intValue.let { sp.getBoolean("preferHw", true) }
        set(v) { sp.edit().putBoolean("preferHw", v).apply(); bump() }

    var country: String
        get() = tick.intValue.let { sp.getString("country", "VN") ?: "VN" }
        set(v) { sp.edit().putString("country", v).apply(); bump() }

    var lyricsOn: Boolean
        get() = tick.intValue.let { sp.getBoolean("lyrics", true) }
        set(v) { sp.edit().putBoolean("lyrics", v).apply(); bump() }

    var speed: Float
        get() = tick.intValue.let { sp.getFloat("speed", 1f) }
        set(v) { sp.edit().putFloat("speed", v).apply(); bump() }

    /** Last entertainment area chosen on the start screen: "cinema", "youtube", "live". */
    var lastMode: String
        get() = tick.intValue.let { sp.getString("lastMode", "cinema") ?: "cinema" }
        set(v) { sp.edit().putString("lastMode", v).apply(); bump() }
    /** Record videos watched here on the Google account ("Đã xem trên NEXORA" playlist). */
    var ytRecord: Boolean
        get() = tick.intValue.let { sp.getBoolean("ytRecord", true) }
        set(v) { sp.edit().putBoolean("ytRecord", v).apply(); bump() }
    /** Audio Lab: equalizer preset index (-1 off) and bass boost 0..3. */
    var eqPreset: Int
        get() = tick.intValue.let { sp.getInt("eqPreset", -1) }
        set(v) { sp.edit().putInt("eqPreset", v).apply(); bump() }
    var bassLevel: Int
        get() = tick.intValue.let { sp.getInt("bassLevel", 0) }
        set(v) { sp.edit().putInt("bassLevel", v).apply(); bump() }
    // ---- Music experience ----
    /** Where the now-playing bar sits: "top" (in the menu bar), "br", "bl", "bc" (floating at the bottom). */
    var miniPos: String
        get() = tick.intValue.let { sp.getString("miniPos", "top") ?: "top" }
        set(v) { sp.edit().putString("miniPos", v).apply(); bump() }
    /** Two quick presses of ▼ open the music player (while music plays). */
    var doubleDownOpen: Boolean
        get() = tick.intValue.let { sp.getBoolean("doubleDownOpen", true) }
        set(v) { sp.edit().putBoolean("doubleDownOpen", v).apply(); bump() }
    /** "auto" = colours from the artwork, "nexora" = fixed brand violet, "locked" = a saved palette. */
    var musicTheme: String
        get() = tick.intValue.let { sp.getString("musicTheme", "auto") ?: "auto" }
        set(v) { sp.edit().putString("musicTheme", v).apply(); bump() }
    var musicLocked: IntArray?
        get() = tick.intValue.let { sp.getString("musicLocked", null)?.split(",")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }?.toIntArray() }
        set(v) { sp.edit().putString("musicLocked", v?.joinToString(",")).apply(); bump() }
    var vinyl: Boolean
        get() = tick.intValue.let { sp.getBoolean("vinyl", true) }
        set(v) { sp.edit().putBoolean("vinyl", v).apply(); bump() }
    var visualizer: Boolean
        get() = tick.intValue.let { sp.getBoolean("visualizer", true) }
        set(v) { sp.edit().putBoolean("visualizer", v).apply(); bump() }
    var musicBgAnim: Boolean
        get() = tick.intValue.let { sp.getBoolean("musicBgAnim", true) }
        set(v) { sp.edit().putBoolean("musicBgAnim", v).apply(); bump() }
    var lyricsAutoScroll: Boolean
        get() = tick.intValue.let { sp.getBoolean("lyricsAutoScroll", true) }
        set(v) { sp.edit().putBoolean("lyricsAutoScroll", v).apply(); bump() }
    var miniPlayer: Boolean
        get() = tick.intValue.let { sp.getBoolean("miniPlayer", true) }
        set(v) { sp.edit().putBoolean("miniPlayer", v).apply(); bump() }
    /** Right side of Now Playing: "lyrics", "queue" or "art" (artwork / vinyl only). */
    var musicScreen: String
        get() = tick.intValue.let { sp.getString("musicScreen", "lyrics") ?: "lyrics" }
        set(v) { sp.edit().putString("musicScreen", v).apply(); bump() }

    /** One-time clean-up done (see App: YouTube history inside the app cleared in 2.2.0). */
    var ytLocalCleared: Boolean
        get() = sp.getBoolean("ytLocalCleared", false)
        set(v) { sp.edit().putBoolean("ytLocalCleared", v).apply() }
    /** "Remember my choice": skip the Cinema / Play gateway and open the last area. */
    var skipGateway: Boolean
        get() = tick.intValue.let { sp.getBoolean("skipGateway", false) }
        set(v) { sp.edit().putBoolean("skipGateway", v).apply(); bump() }
    /** Cinematic intro on a cold start (it can always be skipped with any key). */
    var intro: Boolean
        get() = tick.intValue.let { sp.getBoolean("intro", true) }
        set(v) { sp.edit().putBoolean("intro", v).apply(); bump() }

    /**
     * Performance mode: 0 = tự động (suggested from this TV's RAM/CPU), 1 = Đẹp nhất,
     * 2 = Cân bằng, 3 = Mượt nhất.
     */
    var perfMode: Int
        get() = tick.intValue.let { sp.getInt("perfMode", 0) }
        set(v) { sp.edit().putInt("perfMode", v).apply(); bump() }

    /** Translate English synopses to Vietnamese on the TV (ML Kit). */
    var translateVi: Boolean
        get() = tick.intValue.let { sp.getBoolean("translateVi", true) }
        set(v) { sp.edit().putBoolean("translateVi", v).apply(); bump() }

    /** Per-title memory (player/TitleMemory): JSON per film or series. */
    fun memo(key: String): String? = sp.getString("tm:$key", null)
    fun setMemo(key: String, v: String) { sp.edit().putString("tm:$key", v).apply() }

    /** Remembered subtitle language ("vi", "en"…), "off", or "" = not chosen yet (Vietnamese first). */
    var subLang: String
        get() = tick.intValue.let { sp.getString("subLang", "") ?: "" }
        set(v) { sp.edit().putString("subLang", v).apply(); bump() }

    /** Remembered audio language for videos with several dubs ("" = the original). */
    var audioLang: String
        get() = tick.intValue.let { sp.getString("audioLang", "") ?: "" }
        set(v) { sp.edit().putString("audioLang", v).apply(); bump() }

    /** Subtitle size 0 = nhỏ, 1 = vừa, 2 = lớn, 3 = rất lớn; background box on/off. */
    var subSize: Int
        get() = tick.intValue.let { sp.getInt("subSize", 1) }
        set(v) { sp.edit().putInt("subSize", v).apply(); bump() }
    var subBg: Boolean
        get() = tick.intValue.let { sp.getBoolean("subBg", true) }
        set(v) { sp.edit().putBoolean("subBg", v).apply(); bump() }

    /** Add-on picked last time in the source list (shown first next time, used for the next episode). */
    var lastSource: String
        get() = tick.intValue.let { sp.getString("lastSource", "") ?: "" }
        set(v) { sp.edit().putString("lastSource", v).apply(); bump() }

    /** Muted trailer in the hero after the focus rests on a title (Netflix-style). */
    /** Trailers and video previews play with sound. */
    var previewSound: Boolean
        get() = tick.intValue.let { sp.getBoolean("previewSound", true) }
        set(v) { sp.edit().putBoolean("previewSound", v).apply(); bump() }

    var heroTrailer: Boolean
        get() = tick.intValue.let { sp.getBoolean("heroTrailer", true) }
        set(v) { sp.edit().putBoolean("heroTrailer", v).apply(); bump() }

    /** Google OAuth client entered on the TV (when the build has none). Not a user password. */
    var googleClientId: String
        get() = tick.intValue.let { sp.getString("gClientId", "") ?: "" }
        set(v) { sp.edit().putString("gClientId", v.trim()).apply(); bump() }
    var googleClientSecret: String
        get() = tick.intValue.let { sp.getString("gClientSecret", "") ?: "" }
        set(v) { sp.edit().putString("gClientSecret", v.trim()).apply(); bump() }

    var lastUpdateCheck: Long
        get() = sp.getLong("lastUpdateCheck", 0)
        set(v) { sp.edit().putLong("lastUpdateCheck", v).apply() }

    /** Random id for this TV, sent to the viewer's own Jellyfin server to identify the device. */
    val deviceId: String
        get() = tick.intValue.let { sp.getString("deviceId", null) ?: java.util.UUID.randomUUID().toString().also { sp.edit().putString("deviceId", it).apply() } }

    /** The viewer's own IPTV playlist (M3U/M3U8 URL). Empty = none. */
    var iptvUrl: String
        get() = tick.intValue.let { sp.getString("iptvUrl", "") ?: "" }
        set(v) { sp.edit().putString("iptvUrl", v.trim()).apply(); bump() }
}
