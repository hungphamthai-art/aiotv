package vn.songtv.app.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import vn.songtv.app.data.Prefs

/**
 * Audio Lab: the system Equalizer and Bass Boost attached to the player's own audio session, so
 * they really change what you hear (music and video). Some TV boxes don't offer audio effects;
 * then [supported] is false and the settings say so. Effects don't apply to Dolby / DTS passthrough.
 */
object AudioLab {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var session = 0
    var supported = true; private set
    /** Preset names from the device's equalizer ("Normal", "Rock", "Jazz"…). */
    var presets: List<String> = emptyList(); private set

    fun attach(audioSessionId: Int) {
        if (audioSessionId == 0 || audioSessionId == session) { apply(); return }
        release(); session = audioSessionId
        runCatching {
            eq = Equalizer(0, audioSessionId)
            presets = (0 until eq!!.numberOfPresets).map { eq!!.getPresetName(it.toShort()) }
        }.onFailure { supported = false }
        runCatching { bass = BassBoost(0, audioSessionId) }
        apply()
    }

    /** Applies the saved settings: preset index (-1 = off) and bass level 0..3. */
    fun apply() {
        runCatching {
            val p = Prefs.eqPreset
            eq?.enabled = p >= 0
            if (p >= 0 && p < presets.size) eq?.usePreset(p.toShort())
        }
        runCatching {
            val lvl = Prefs.bassLevel
            bass?.enabled = lvl > 0
            if (lvl > 0 && bass?.strengthSupported == true) bass?.setStrength((lvl * 333).coerceAtMost(1000).toShort())
        }
    }

    fun release() { runCatching { eq?.release() }; runCatching { bass?.release() }; eq = null; bass = null; session = 0 }
}
