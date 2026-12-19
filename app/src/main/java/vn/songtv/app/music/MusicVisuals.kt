package vn.songtv.app.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import vn.songtv.app.data.Prefs
import vn.songtv.app.player.AudioSpectrum
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Scenes that failed to compile on this TV's GPU (the artwork background is used instead). */
object SceneHealth { val failed = androidx.compose.runtime.mutableStateListOf<String>() }

/** Audio sensitivity for the chosen intensity: Relaxed / Balanced / Dynamic. */
fun sensitivity() = if (Prefs.chillMode) 0.5f else when (Prefs.fxIntensity) { 0 -> 0.55f; 2 -> 1.45f; else -> 1f }

/**
 * Performance level for the music screen: 0 Ultra, 1 High, 2 Balanced, 3 Performance, 4 OLED saver.
 * In Auto (setting 5) it starts at High and steps down, one level at a time, when frames come
 * in slower than ~45 per second for a few seconds — the decorative layers go first (particles,
 * blur, scene resolution), never the essentials (record, lyrics timing, focus).
 */
object MusicPerf {
    var autoLevel by androidx.compose.runtime.mutableIntStateOf(1)
    val level: Int get() = if (Prefs.musicPerf == 5) autoLevel else Prefs.musicPerf.coerceIn(0, 4)
    val glScene get() = level <= 2 && Prefs.perfMode < 2
    val sceneScale get() = when (level) { 0 -> 0.5f; 1 -> 0.38f; else -> 0.28f }
    val fps30 get() = Prefs.scene30fps || level >= 2
    val particleFactor get() = when (level) { 0 -> 1.4f; 1 -> 1f; 2 -> 0.55f; else -> 0f }
    val blur get() = level <= 2 && android.os.Build.VERSION.SDK_INT >= 31
    val oled get() = level == 4
    fun name(l: Int) = listOf("Ultra", "Cao", "Cân bằng", "Hiệu năng", "Tiết kiệm OLED", "Tự động").getOrElse(l) { "" }

    private var slowSince = 0L; private var ema = 0f
    /** Called once per frame with the frame time; Auto steps down after sustained slow frames. */
    fun onFrame(dt: Float, now: Long) {
        if (Prefs.musicPerf != 5 || dt <= 0f) return
        ema += (dt - ema) * 0.05f
        if (ema > 0.022f) { if (slowSince == 0L) slowSince = now; if (now - slowSince > 4_000_000_000L && autoLevel < 3) { autoLevel++; slowSince = 0L; ema = 0.016f } }
        else slowSince = 0L
    }
}

/** Effective look: Chill mode softens everything without overwriting the viewer's own settings. */
object Fx {
    val vis get() = if (Prefs.chillMode) "glow" else Prefs.visStyle
    val lyricsFx get() = if (Prefs.chillMode) "fade" else Prefs.lyricsFx
    val sceneSpeed get() = Prefs.sceneSpeed / 100f * (if (Prefs.chillMode) 0.65f else 1f)
    val particles get() = if (Prefs.chillMode) minOf(Prefs.particles, 40) else Prefs.particles
}

/**
 * Layered background: (1) the GPU scene (or the blurred artwork), (2) a faint blurred artwork
 * layer so the scene takes the album's light, (3) a light layer pulsed by the measured bass,
 * (4) a particle layer drifting with a little parallax. [clock] is read only while drawing.
 */
@UnstableApi
@Composable
fun AmbientBackdrop(
    sceneId: String, art: String?, accent: Color, second: Color, base: Color,
    clock: () -> Long, dim: Float, lite: Boolean,
) {
    val gl = !lite && MusicPerf.glScene && sceneId != Scenes.ARTWORK && sceneId !in SceneHealth.failed && "*" !in SceneHealth.failed &&
        android.os.Build.FINGERPRINT != "robolectric"
    Box(Modifier.fillMaxSize()) {
        // Artwork: the whole background in "Ảnh bìa" mode, a faint tint over a GPU scene.
        val blurDp = (20 + Prefs.artBlur * 0.8f).dp
        AsyncImage(art, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
                .graphicsLayer { scaleX = 1.15f; scaleY = 1.15f }
                .alpha(if (gl) 0.10f else if (MusicPerf.blur) 0.45f else 0.15f)
                .then(if (MusicPerf.blur) Modifier.blur(blurDp) else Modifier))
        if (gl) {
            val renderer = remember { AmbientRenderer { id -> android.os.Handler(android.os.Looper.getMainLooper()).post { if (id !in SceneHealth.failed) SceneHealth.failed += id } } }
            renderer.scene = sceneId
            renderer.fps30 = MusicPerf.fps30
            renderer.scale = MusicPerf.sceneScale
            renderer.fadeSec = Prefs.sceneFadeMs / 1000f
            Canvas(Modifier.size(1.dp)) { // feeds the renderer once per frame (draws nothing)
                clock()
                renderer.r1 = accent.red; renderer.g1 = accent.green; renderer.b1 = accent.blue
                renderer.r2 = second.red; renderer.g2 = second.green; renderer.b2 = second.blue
                val s = sensitivity()
                renderer.bass = (AudioSpectrum.bass * s).coerceIn(0f, 1.5f)
                renderer.level = (AudioSpectrum.level * s).coerceIn(0f, 1.5f)
                renderer.brightness = Prefs.sceneBright / 100f * dim
                renderer.speed = Fx.sceneSpeed
                renderer.playing = vn.songtv.app.player.PlayerManager.exo.isPlaying
            }
            AndroidView(
                factory = { c -> android.view.TextureView(c).apply { isOpaque = false; surfaceTextureListener = renderer } },
                modifier = Modifier.fillMaxSize(),
            )
        }
        LightAndParticles(accent, second, base, clock, gl, dim)
    }
}

@UnstableApi
@Composable
private fun LightAndParticles(accent: Color, second: Color, base: Color, clock: () -> Long, gl: Boolean, dim: Float) {
    val count = (Fx.particles * 0.5f * MusicPerf.particleFactor).toInt().coerceIn(0, 80)
    val motes = remember(count) { val r = Random(7); List(count) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.6f + r.nextFloat() * 1.8f, 0.006f + r.nextFloat() * 0.02f, r.nextFloat() * 6.28f, r.nextFloat()) } }
    val light = Prefs.lightFx / 100f
    val parallax = Prefs.parallax
    Canvas(Modifier.fillMaxSize()) {
        val t = clock() / 1e9f
        val w = size.width; val h = size.height
        val bass = (AudioSpectrum.bass * sensitivity()).coerceIn(0f, 1.2f)
        if (!gl) {
            val c1 = Offset(w * (0.28f + 0.06f * sin(t * 0.11f)), h * (0.45f + 0.08f * cos(t * 0.09f)))
            val c2 = Offset(w * (0.78f + 0.05f * cos(t * 0.07f)), h * (0.30f + 0.10f * sin(t * 0.13f)))
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = (0.30f + 0.25f * bass) * light), Color.Transparent), c1, w * 0.42f), w * 0.42f, c1)
            drawCircle(Brush.radialGradient(listOf(second.copy(alpha = 0.2f * light), Color.Transparent), c2, w * 0.38f), w * 0.38f, c2)
            drawRect(Brush.horizontalGradient(listOf(base.copy(alpha = 0.5f), base.copy(alpha = 0.2f), base.copy(alpha = 0.7f))))
        } else {
            // Soft bloom of the album's colour, breathing with the bass.
            val c = Offset(w * 0.5f, h * 0.55f)
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.10f * light + 0.12f * bass * light), Color.Transparent), c, w * 0.55f), w * 0.55f, c)
        }
        // Particles (floating dust), a touch of parallax: nearer motes drift faster.
        for (m in motes) {
            val depth = m[5]
            val y = ((m[1] - t * m[3] * (if (parallax) 0.5f + depth else 1f)) % 1f + 1f) % 1f
            val x = m[0] * w + sin(t * 0.4f + m[4]) * 10.dp.toPx() * (if (parallax) 0.5f + depth else 1f)
            drawCircle(if (m[2] > 1.8f) second else accent, m[2] * density * (0.8f + depth * 0.6f) * (1f + bass * 0.5f), Offset(x, y * h), alpha = (0.18f + 0.22f * depth) * dim)
        }
        // Sleep dimming / screensaver darkening.
        if (dim < 1f) drawRect(Color.Black.copy(alpha = (1f - dim) * 0.85f))
    }
}

/**
 * The visualizer collection, all drawn from the measured spectrum ([AudioSpectrum]) of what is
 * playing. With nothing measured (Dolby/DTS sent straight to the amplifier, or paused) the
 * shapes rest instead of pretending.
 */
@UnstableApi
@Composable
fun Visualizer(style: String, accent: Color, second: Color, clock: () -> Long, modifier: Modifier) {
    val history = remember { ArrayDeque<FloatArray>() }
    val sparks = remember { ArrayList<FloatArray>() }
    val lastBeat = remember { FloatArray(1) }
    Canvas(modifier) {
        clock()
        val s = sensitivity()
        val n = AudioSpectrum.BANDS
        fun v(i: Int) = (AudioSpectrum.bands[i.coerceIn(0, n - 1)] * s).coerceIn(0f, 1f)
        when (style) {
            "bars", "neon", "mini" -> {
                val count = if (style == "mini") 7 else n
                val gap = (if (style == "mini") 8 else 3) * density
                val bw = (size.width - gap * (count - 1)) / count
                val floor = size.height * 0.75f
                for (i in 0 until count) {
                    val x = i * (bw + gap)
                    val vv = if (style == "mini") v(i * n / count) else v(i)
                    val hh = (floor * vv).coerceAtLeast(2 * density)
                    if (style == "neon") drawRoundRect(accent.copy(alpha = 0.25f), Offset(x - 3 * density, floor - hh - 3 * density), Size(bw + 6 * density, hh + 6 * density), CornerRadius(bw))
                    drawRoundRect(Brush.verticalGradient(listOf(second, accent), 0f, floor), Offset(x, floor - hh), Size(bw, hh), CornerRadius(bw / 2), alpha = 0.6f + 0.4f * vv)
                    drawRoundRect(accent.copy(alpha = 0.22f), Offset(x, floor + 2 * density), Size(bw, (hh * 0.3f).coerceAtMost(size.height - floor)), CornerRadius(bw / 2))
                    if (style != "mini") {
                        val pk = (AudioSpectrum.peaks[i] * s).coerceIn(0f, 1f)
                        drawRect(Color.White.copy(alpha = 0.7f), Offset(x, floor - floor * pk - 2 * density), Size(bw, 1.5f * density))
                    }
                }
            }
            "wave" -> {
                val mid = size.height / 2
                for (dir in listOf(-1f, 1f)) {
                    val p = Path(); p.moveTo(0f, mid)
                    val pts = n + 2
                    for (i in 0..pts) {
                        val x = size.width * i / pts
                        val vv = if (i == 0 || i == pts) 0f else v(i - 1)
                        val prevX = size.width * (i - 1) / pts
                        val y = mid + dir * vv * size.height * 0.45f
                        if (i == 0) p.lineTo(x, y) else p.quadraticTo(prevX + (x - prevX) / 2, y, x, y)
                    }
                    drawPath(p, Brush.horizontalGradient(listOf(second, accent, second)), style = Stroke(2.5f * density, cap = StrokeCap.Round), alpha = if (dir < 0) 1f else 0.45f)
                }
            }
            "waves3d" -> {
                if (AudioSpectrum.live || history.isNotEmpty()) {
                    history.addFirst(FloatArray(n) { v(it) }); while (history.size > 22) history.removeLast()
                }
                history.forEachIndexed { k, row ->
                    val depth = k / 22f
                    val y0 = size.height * (0.92f - depth * 0.7f)
                    val inset = size.width * depth * 0.18f
                    val p = Path()
                    for (i in 0 until n) {
                        val x = inset + (size.width - 2 * inset) * i / (n - 1)
                        val y = y0 - row[i] * size.height * 0.35f * (1f - depth * 0.5f)
                        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    drawPath(p, if (k == 0) accent else second, style = Stroke(1.6f * density), alpha = (1f - depth) * 0.8f)
                }
            }
            "rings" -> {
                val c = Offset(size.width / 2, size.height / 2)
                val groups = 6
                for (g in 0 until groups) {
                    var e = 0f; val from = g * n / groups; val to = (g + 1) * n / groups
                    for (i in from until to) e += v(i)
                    e /= (to - from)
                    val r = size.minDimension * (0.12f + g * 0.07f) * (1f + e * 0.35f)
                    drawCircle(if (g % 2 == 0) accent else second, r, c, style = Stroke((1.5f + e * 4f) * density), alpha = 0.25f + e * 0.6f)
                }
            }
            "analog" -> {
                val c = Offset(size.width / 2, size.height * 0.95f)
                val r = size.height * 0.85f
                for (k in 0..10) {
                    val a = PI.toFloat() * (1.15f + 0.7f * k / 10f)
                    val red = k >= 8
                    drawLine(if (red) Color(0xFFFF5A4A) else Color.White.copy(alpha = 0.6f), c + Offset(cos(a) * r * 0.86f, sin(a) * r * 0.86f), c + Offset(cos(a) * r, sin(a) * r), 2 * density)
                }
                val lv = (AudioSpectrum.level * s * 1.6f).coerceIn(0f, 1f)
                val a = PI.toFloat() * (1.15f + 0.7f * lv)
                drawLine(accent, c, c + Offset(cos(a) * r * 0.95f, sin(a) * r * 0.95f), 3 * density, cap = StrokeCap.Round)
                drawCircle(Color.White, 5 * density, c)
            }
            "particles" -> {
                val b = AudioSpectrum.beat
                if (b > 0.95f && lastBeat[0] < 0.95f) repeat((10 * s).toInt() + 4) {
                    val a = Random.nextFloat() * 6.28f; val sp = 40f + Random.nextFloat() * 120f * s
                    sparks += floatArrayOf(size.width / 2, size.height / 2, cos(a) * sp, sin(a) * sp * 0.5f, 1f)
                }
                lastBeat[0] = b
                val it = sparks.iterator()
                while (it.hasNext()) {
                    val p = it.next(); p[0] += p[2] * 0.016f * density; p[1] += p[3] * 0.016f * density; p[4] -= 0.016f / 1.4f
                    if (p[4] <= 0f) it.remove() else drawCircle(if (p[2] > 0) accent else second, 2.5f * density, Offset(p[0], p[1]), alpha = p[4])
                }
                drawCircle(accent.copy(alpha = 0.25f + 0.4f * b), 10 * density * (1f + b), Offset(size.width / 2, size.height / 2))
            }
            "glow" -> {
                val lv = (AudioSpectrum.level * s).coerceIn(0f, 1f)
                val c = Offset(size.width / 2, size.height / 2)
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.15f + lv * 0.5f), Color.Transparent), c, size.width * 0.5f), size.width * 0.5f, c)
            }
        }
    }
}

/** Circular spectrum around the record: 64 bars, mirrored left/right. */
@UnstableApi
fun DrawScope.ringSpectrum(center: Offset, radius: Float, accent: Color, second: Color) {
    val n = AudioSpectrum.BANDS; val s = sensitivity(); val bars = 64
    for (k in 0 until bars) {
        val half = k % (bars / 2); val i = if (half < bars / 4) half else bars / 2 - 1 - half
        val v = (AudioSpectrum.bands[(i * n / (bars / 4)).coerceIn(0, n - 1)] * s).coerceIn(0f, 1f)
        val a = (k / bars.toFloat()) * 2 * PI.toFloat() - PI.toFloat() / 2
        val len = radius * (0.03f + v * 0.16f)
        val p0 = center + Offset(cos(a), sin(a)) * (radius * 1.04f)
        drawLine(if (k % 2 == 0) accent else second, p0, p0 + Offset(cos(a), sin(a)) * len, 3f * density, cap = StrokeCap.Round, alpha = 0.45f + 0.55f * v)
    }
}

/** Big thin clock for the ambient modes. */
@Composable
fun AmbientClock(modifier: Modifier, big: Boolean) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    val f = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    val d = remember { java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.forLanguageTag("vi")) }
    androidx.compose.foundation.layout.Column(modifier) {
        androidx.tv.material3.Text(f.format(java.util.Date(now)), color = Color.White.copy(alpha = 0.92f),
            style = androidx.compose.ui.text.TextStyle(fontSize = if (big) androidx.compose.ui.unit.TextUnit(96f, androidx.compose.ui.unit.TextUnitType.Sp) else androidx.compose.ui.unit.TextUnit(34f, androidx.compose.ui.unit.TextUnitType.Sp),
                fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraLight, letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp)))
        if (big) androidx.tv.material3.Text(d.format(java.util.Date(now)).replaceFirstChar { it.uppercase() }, color = Color.White.copy(alpha = 0.6f),
            style = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(20f, androidx.compose.ui.unit.TextUnitType.Sp), fontWeight = androidx.compose.ui.text.font.FontWeight.Light))
    }
}
