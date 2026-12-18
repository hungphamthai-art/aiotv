package vn.songtv.app.player

import android.content.Context
import coil3.request.allowHardware
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import vn.songtv.app.data.Prefs

/**
 * Dynamic music theme: colours taken from the playing song's artwork (accent for buttons,
 * progress, vinyl light and visualizer; a second hue and a dark base for the background).
 * Readability is kept by construction: the accent is always light and saturated enough on the
 * dark base, the base is always dark. Grey / black-and-white artwork falls back to NEXORA violet.
 */
object MusicTheme {
    data class Palette(val accent: Color, val second: Color, val base: Color)

    val NEXORA = Palette(Color(0xFF8055FF), Color(0xFF9BD3FF), Color(0xFF120E22))
    val current = MutableStateFlow(NEXORA)
    private var lastUrl: String? = null

    /** Mode from settings: "auto" (from artwork), "nexora" (fixed), "locked" (the saved one). */
    fun effective(): Palette = when (Prefs.musicTheme) {
        "nexora" -> NEXORA
        "locked" -> Prefs.musicLocked?.let { Palette(Color(it[0]), Color(it[1]), Color(it[2])) } ?: current.value
        else -> current.value
    }

    fun lockCurrent() { val p = current.value; Prefs.musicLocked = intArrayOf(argb(p.accent), argb(p.second), argb(p.base)); Prefs.musicTheme = "locked" }
    private fun argb(c: Color) = ((c.alpha * 255).toInt() shl 24) or ((c.red * 255).toInt() shl 16) or ((c.green * 255).toInt() shl 8) or (c.blue * 255).toInt()

    /** Loads the artwork small (64 px) and updates [current]; cheap, cached by Coil. */
    suspend fun update(ctx: Context, url: String?) {
        if (url == null || url == lastUrl) return
        lastUrl = url
        val req = coil3.request.ImageRequest.Builder(ctx).data(url).size(64).allowHardware(false).build()
        val res = runCatching { coil3.SingletonImageLoader.get(ctx).execute(req) }.getOrNull() as? coil3.request.SuccessResult ?: return
        val bmp = runCatching { (res.image as coil3.BitmapImage).bitmap }.getOrNull() ?: return
        val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        current.value = fromPixels(px)
    }

    /** Pure palette extraction (tested): hue histogram weighted by saturation × brightness. */
    fun fromPixels(px: IntArray): Palette {
        val bins = 24
        val weight = DoubleArray(bins); val satSum = DoubleArray(bins); val valSum = DoubleArray(bins)
        val hsv = FloatArray(3)
        var colourful = 0.0; var total = 0.0
        for (p in px) {
            val a = (p ushr 24) and 0xff; if (a < 128) continue
            android.graphics.Color.colorToHSV(p, hsv)
            val w = (hsv[1] * hsv[2]).toDouble()
            total += 1
            if (hsv[1] < 0.18f || hsv[2] < 0.15f) continue
            colourful += 1
            val b = ((hsv[0] / 360f) * bins).toInt().coerceIn(0, bins - 1)
            weight[b] += w; satSum[b] += hsv[1] * w; valSum[b] += hsv[2] * w
        }
        if (total == 0.0 || colourful / total < 0.04) return NEXORA
        // Smooth neighbouring bins so a hue split across two bins still wins.
        val sm = DoubleArray(bins) { i -> weight[i] + 0.5 * (weight[(i + 1) % bins] + weight[(i + bins - 1) % bins]) }
        val first = sm.indices.maxBy { sm[it] }
        val second = sm.indices.filter { d -> val dist = minOf(kotlin.math.abs(d - first), bins - kotlin.math.abs(d - first)); dist >= 3 }
            .maxByOrNull { sm[it] }?.takeIf { sm[it] > sm[first] * 0.15 } ?: ((first + 4) % bins)
        fun hue(b: Int) = (b + 0.5f) * 360f / bins
        fun sat(b: Int) = if (weight[b] > 0) (satSum[b] / weight[b]).toFloat() else 0.6f
        val accent = android.graphics.Color.HSVToColor(floatArrayOf(hue(first), sat(first).coerceIn(0.45f, 0.85f), 0.92f))
        val sec = android.graphics.Color.HSVToColor(floatArrayOf(hue(second), sat(second).coerceIn(0.35f, 0.75f), 0.85f))
        val base = android.graphics.Color.HSVToColor(floatArrayOf(hue(first), 0.55f, 0.13f))
        return Palette(Color(accent), Color(sec), Color(base))
    }
}
