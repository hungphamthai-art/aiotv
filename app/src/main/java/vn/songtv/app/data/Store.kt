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
