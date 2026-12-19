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
    // ---- Cinematic Now Playing ----
    private fun str(k: String, d: String) = tick.intValue.let { sp.getString(k, d) ?: d }
    private fun setStr(k: String, v: String) { sp.edit().putString(k, v).apply(); bump() }
    /** Layout: "center" (record in the middle, lyrics under it), "side" (record left, lyrics right), "minimal". */
    var npLayout: String get() = str("npLayout", "center"); set(v) = setStr("npLayout", v)
    /** Lyrics: "cinematic", "floating", "karaoke", "minimal", "full". */
    var lyricsMode: String get() = str("lyricsMode", "karaoke"); set(v) = setStr("lyricsMode", v)
    /** Line change: "fade" (soft fade + float up), "blur" (blur reveal), "particles" (dissolve). */
    var lyricsFx: String get() = str("lyricsFx", "fade"); set(v) = setStr("lyricsFx", v)
    /** Scene: "auto", "random" or a scene id. */
    var sceneMode: String get() = str("sceneMode", "auto"); set(v) = setStr("sceneMode", v)
    var sceneFavs: Set<String> get() = str("sceneFavs", "").split(",").filter { it.isNotBlank() }.toSet(); set(v) = setStr("sceneFavs", v.joinToString(","))
    /** 0..2: minimal, balanced, dynamic. */
    var fxIntensity: Int get() = tick.intValue.let { sp.getInt("fxIntensity", 1) }; set(v) { sp.edit().putInt("fxIntensity", v).apply(); bump() }
    var sceneBright: Int get() = tick.intValue.let { sp.getInt("sceneBright", 100) }; set(v) { sp.edit().putInt("sceneBright", v).apply(); bump() }
    var sceneSpeed: Int get() = tick.intValue.let { sp.getInt("sceneSpeed", 100) }; set(v) { sp.edit().putInt("sceneSpeed", v).apply(); bump() }
    /** "bars", "wave", "ring", "particles", "glow", "off". */
    var visStyle: String get() = str("visStyle", "ring"); set(v) = setStr("visStyle", v)
    var scene30fps: Boolean get() = tick.intValue.let { sp.getBoolean("scene30fps", false) }; set(v) { sp.edit().putBoolean("scene30fps", v).apply(); bump() }
    private fun int(k: String, d: Int) = tick.intValue.let { sp.getInt(k, d) }
    private fun setInt(k: String, v: Int) { sp.edit().putInt(k, v).apply(); bump() }
    private fun bool(k: String, d: Boolean) = tick.intValue.let { sp.getBoolean(k, d) }
    private fun setBool(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply(); bump() }
    var chillMode: Boolean get() = bool("chillMode", false); set(v) = setBool("chillMode", v)
    /** song key → Mood name, set by the viewer when the detected mood is wrong. */
    var moodOverrides: Map<String, String>
        get() = str("moodOverrides", "").split(";").mapNotNull { e -> e.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        set(v) = setStr("moodOverrides", v.entries.toList().takeLast(300).joinToString(";") { it.key.replace(";", "").replace("=", "") + "=" + it.value })
    /** "classic" black, "color" (artwork tinted), "clear", "gold". */
    var vinylStyle: String get() = str("vinylStyle", "classic"); set(v) = setStr("vinylStyle", v)
    /** Rotation in rpm (33 / 45 / 16). */
    var vinylRpm: Int get() = int("vinylRpm", 33); set(v) = setInt("vinylRpm", v)
    /** 0 small, 1 medium, 2 large. */
    var vinylSize: Int get() = int("vinylSize", 1); set(v) = setInt("vinylSize", v)
    /** 0..100 */
    var vinylGlow: Int get() = int("vinylGlow", 60); set(v) = setInt("vinylGlow", v)
    var vinylArm: Boolean get() = bool("vinylArm", true); set(v) = setBool("vinylArm", v)
    /** "sans", "serif", "mono", "soft" or "auto" (follows the mood). */
    var lyricsFont: String get() = str("lyricsFont", "auto"); set(v) = setStr("lyricsFont", v)
    /** Size % (80..140). */
    var lyricsSize: Int get() = int("lyricsSize", 100); set(v) = setInt("lyricsSize", v)
    /** "warm" white, "accent" (artwork colour), "white". */
    var lyricsColor: String get() = str("lyricsColor", "accent"); set(v) = setStr("lyricsColor", v)
    /** Animation speed % (50..150). */
    var lyricsAnim: Int get() = int("lyricsAnim", 100); set(v) = setInt("lyricsAnim", v)
    /** Fill word by word: real word times when the lyrics have them, otherwise spread over the line's time. */
    /** Spread a line's time over its words when the lyrics only time whole lines (an estimate, off by default). */
    var wordFill: Boolean get() = bool("wordFillEst", false); set(v) = setBool("wordFillEst", v)
    /** Vietnamese translation under English lines (on-device). */
    var lyricsBilingual: Boolean get() = bool("lyricsBilingual", false); set(v) = setBool("lyricsBilingual", v)
    /** Lyrics timing offset, ms (+ = earlier). */
    var lyricsOffset: Int get() = int("lyricsOffset", 0); set(v) = setInt("lyricsOffset", v)
    /** Per-song lyrics offset (ms, ±5000), for lyrics whose source version is shifted against the audio. */
    var songOffsets: Map<String, Int>
        get() = str("songOffsets", "").split(";").mapNotNull { e -> e.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0] to (it[1].toIntOrNull() ?: 0) } }.toMap()
        set(v) = setStr("songOffsets", v.entries.filter { it.value != 0 }.toList().takeLast(400).joinToString(";") { it.key.replace(";", "").replace("=", "") + "=" + it.value })
    /** Scene crossfade, ms (500..1200). */
    var sceneFadeMs: Int get() = int("sceneFadeMs", 900); set(v) = setInt("sceneFadeMs", v)
    /** Music performance: 0 Ultra, 1 High, 2 Balanced, 3 Performance, 4 OLED saver, 5 Auto. */
    var musicPerf: Int get() = int("musicPerf", 5); set(v) = setInt("musicPerf", v)
    /** "codec" line under the record. */
    var showTech: Boolean get() = bool("showTech", true); set(v) = setBool("showTech", v)
    var particles: Int get() = int("particles", 60); set(v) = setInt("particles", v)
    var lightFx: Int get() = int("lightFx", 70); set(v) = setInt("lightFx", v)
    var artBlur: Int get() = int("artBlur", 60); set(v) = setInt("artBlur", v)
    var parallax: Boolean get() = bool("parallax", true); set(v) = setBool("parallax", v)
    /** Minutes without a key press before the ambient screensaver (0 = never). */
    var screensaverMin: Int get() = int("screensaverMin", 3); set(v) = setInt("screensaverMin", v)
    /** Saved themes: JSON array of {name, cfg}. */
    var musicThemes: String get() = str("musicThemes", "[]"); set(v) = setStr("musicThemes", v)
    var defaultTheme: String get() = str("defaultTheme", ""); set(v) = setStr("defaultTheme", v)
    var ambientClock: Boolean get() = tick.intValue.let { sp.getBoolean("ambientClock", true) }; set(v) { sp.edit().putBoolean("ambientClock", v).apply(); bump() }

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
