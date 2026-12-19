package vn.songtv.app.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import vn.aio.core.model.LyricLine
import vn.songtv.app.data.Prefs
import vn.songtv.app.player.AudioSpectrum
import vn.songtv.app.player.PlayerManager
import kotlin.math.abs
import kotlin.math.sin

/** Screenshot tests: no entry animation (frames do not advance there). */
var instantForTest = false

/** One word's place in the line text and when it is sung. */
data class WordTime(val c0: Int, val c1: Int, val t0: Long, val t1: Long)

object LyricsTiming {
    /** Where playback is in lyrics time (the user's offset applied). */
    /**
     * Lyrics time = the player's own playback position (it already stops on pause, jumps on seek,
     * waits while buffering and follows the speed) + the offsets. Nothing here counts time itself.
     */
    fun now(): Long = (nowForTest ?: PlayerManager.exo.currentPosition) + Prefs.lyricsOffset + songOffset
    /** Offset of the song playing (set per song from the sync tool). */
    @Volatile var songOffset = 0
    fun loadOffset(key: String) { songOffset = Prefs.songOffsets[key] ?: 0 }
    fun setOffset(key: String, ms: Int) {
        val v = ms.coerceIn(-5000, 5000); songOffset = v
        Prefs.songOffsets = Prefs.songOffsets.toMutableMap().also { it[key] = v }
    }
    /** Screenshot tests: a fixed playback position. */
    var nowForTest: Long? = null

    fun lineEnd(lines: List<LyricLine>, i: Int): Long {
        val start = lines[i].timeMs
        val next = lines.getOrNull(i + 1)?.timeMs ?: (start + 6000)
        // A long instrumental gap after a line: the line ends after a natural singing time.
        val chars = lines[i].text.length
        return minOf(next, start + maxOf(1800L, chars * 380L))
    }

    /**
     * Word times: exact when the lyrics carry them (enhanced LRC); otherwise each word gets a
     * share of the line's own time, weighted by its length. [estimated] says which it is.
     */
    fun words(line: LyricLine, end: Long): Pair<List<WordTime>, Boolean> {
        val text = line.text
        line.words?.takeIf { it.isNotEmpty() }?.let { ws ->
            val out = ArrayList<WordTime>(); var cur = 0
            ws.forEachIndexed { i, (t, w) ->
                val word = w.trim(); if (word.isEmpty()) return@forEachIndexed
                val at = text.indexOf(word, cur).takeIf { it >= 0 } ?: return@forEachIndexed
                val t1 = ws.getOrNull(i + 1)?.first ?: end
                out += WordTime(at, at + word.length, t, maxOf(t + 80, t1)); cur = at + word.length
            }
            if (out.isNotEmpty()) return out to false
        }
        val tokens = Regex("\\S+").findAll(text).toList()
        if (tokens.isEmpty()) return emptyList<WordTime>() to true
        val dur = (end - line.timeMs).coerceIn(600, 12_000)
        val weights = tokens.map { it.value.length + 1.5f }; val total = weights.sum()
        var t = line.timeMs.toFloat()
        return tokens.mapIndexed { i, m ->
            val d = dur * weights[i] / total
            WordTime(m.range.first, m.range.last + 1, t.toLong(), (t + d).toLong()).also { t += d }
        } to true
    }
}

/** Type style from the setting, or from the song's mood. */
fun lyricStyle(mood: Mood?, base: Float, genre: Genre?): TextStyle {
    val scale = Prefs.lyricsSize / 100f
    val font = (if (Prefs.chillMode) "soft" else Prefs.lyricsFont).let { f ->
        if (f != "auto") f else when {
            genre == Genre.JAZZ || mood == Mood.NOSTALGIC -> "serif-italic"
            genre == Genre.BALLAD || mood == Mood.ROMANTIC || mood == Mood.SAD || mood == Mood.MELANCHOLIC -> "serif"
            genre == Genre.EDM || mood == Mood.ENERGETIC -> "bold"
            genre == Genre.HIPHOP || mood == Mood.DARK -> "heavy"
            else -> "soft"
        }
    }
    val (fam, w, it, sp) = when (font) {
        "serif" -> listOf(FontFamily.Serif, FontWeight.Medium, false, 0.2f)
        "serif-italic" -> listOf(FontFamily.Serif, FontWeight.Normal, true, 0.3f)
        "mono" -> listOf(FontFamily.Monospace, FontWeight.Medium, false, 0f)
        "bold" -> listOf(FontFamily.SansSerif, FontWeight.Bold, false, -0.2f)
        "heavy" -> listOf(FontFamily.SansSerif, FontWeight.ExtraBold, false, 0f)
        "sans" -> listOf(FontFamily.SansSerif, FontWeight.SemiBold, false, 0f)
        else -> listOf(FontFamily.SansSerif, FontWeight.Light, false, 0.6f) // soft
    }
    return TextStyle(
        fontFamily = fam as FontFamily, fontWeight = w as FontWeight, fontStyle = if (it as Boolean) FontStyle.Italic else FontStyle.Normal,
        letterSpacing = (sp as Float).sp, fontSize = (base * scale).sp, lineHeight = (base * scale * 1.28f).sp,
        shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 14f),
    )
}

fun lyricHighlight(accent: Color): Color = when (Prefs.lyricsColor) {
    "white" -> Color.White
    "warm" -> Color(0xFFFFF1DC)
    // Mostly white with a clear tint of the album colour: bright against the unsung words.
    else -> Color((accent.red * 0.3f + 0.72f).coerceAtMost(1f), (accent.green * 0.3f + 0.72f).coerceAtMost(1f), (accent.blue * 0.3f + 0.72f).coerceAtMost(1f))
}

/**
 * A lyric line drawn by hand so words can light up one by one across wrapped lines: the base
 * text, then the sung part in the highlight colour, the word being sung with a soft moving edge.
 * [dissolve] (0..1) breaks the glyphs into drifting points of light.
 */
@Composable
fun KaraokeLine(
    line: LyricLine, end: Long, style: TextStyle, base: Color, hi: Color, glow: Color,
    active: Boolean, center: Boolean, clock: () -> Long, modifier: Modifier = Modifier, dissolve: () -> Float = { 0f },
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wPx = constraints.maxWidth
        val st = style.copy(textAlign = if (center) TextAlign.Center else TextAlign.Start)
        val layout: TextLayoutResult = remember(line.text, st, wPx) {
            measurer.measure(AnnotatedString(line.text.ifBlank { "♪" }), st, constraints = Constraints.fixedWidth(wPx))
        }
        val timing = remember(line, end) { LyricsTiming.words(line, end) }
        val sparks = remember(line.text, wPx) { glyphPoints(layout) }
        Canvas(Modifier.fillMaxWidth().height(with(density) { layout.size.height.toDp() + 6.dp })) {
            val dv = dissolve()
            if (dv > 0f) {
                drawText(layout, color = base.copy(alpha = base.alpha * (1f - dv) * (1f - dv)))
                for (p in sparks) {
                    val life = ((dv - p[3] * 0.3f) / 0.7f).coerceIn(0f, 1f)
                    if (life <= 0f || life >= 1f) continue
                    val pos = Offset(p[0] + p[2] * life * 60f * density.density, p[1] - life * (30f + p[3] * 50f) * density.density)
                    drawCircle(hi, (1.2f + p[3] * 1.6f) * density.density * (1f - life * 0.6f), pos, alpha = (1f - life) * 0.9f)
                }
                return@Canvas
            }
            if (!active) { drawText(layout, color = base); return@Canvas }
            clock()
            val now = LyricsTiming.now()
            val (words, estimated) = timing
            if (estimated && !Prefs.wordFill) {
                // Only whole lines are timed: the line lights up as a whole when it starts
                // (a short soft sweep), no pretend word timing.
                val k = ((now - line.timeMs) / 320f).coerceIn(0f, 1f)
                drawText(layout, color = base)
                if (k >= 1f) drawText(layout, color = hi, shadow = Shadow(glow.copy(alpha = 0.6f), blurRadius = 16f))
                else {
                    val x = layout.size.width * k
                    drawText(layout, brush = Brush.horizontalGradient(listOf(hi, hi, hi.copy(alpha = 0f)), startX = 0f, endX = x + 80f * density.density))
                }
                return@Canvas
            }
            drawText(layout, color = base)
            val sung = Path()
            var edge: Rect? = null; var edgeFrac = 0f
            for (w in words) {
                if (now < w.t0) break
                val f = ((now - w.t0).toFloat() / (w.t1 - w.t0).coerceAtLeast(1)).coerceIn(0f, 1f)
                val ln = layout.getLineForOffset(w.c0)
                val top = layout.getLineTop(ln); val bottom = layout.getLineBottom(ln)
                val l = layout.getBoundingBox(w.c0).left
                val r = layout.getBoundingBox((w.c1 - 1).coerceAtLeast(w.c0)).right
                if (f >= 1f) sung.addRect(Rect(minOf(l, r), top, maxOf(l, r), bottom))
                else { edge = Rect(minOf(l, r), top, maxOf(l, r), bottom); edgeFrac = f }
            }
            val beat = if (Prefs.fxIntensity >= 2) AudioSpectrum.beat * 0.4f else 0f
            clipPath(sung) { drawText(layout, color = hi, shadow = Shadow(glow.copy(alpha = 0.7f + beat * 0.3f), blurRadius = 18f)) }
            edge?.let { e ->
                val x = e.left + e.width * edgeFrac
                val feather = 14f * density.density
                clipRect(e.left, e.top, e.right, e.bottom) {
                    drawText(layout, brush = Brush.horizontalGradient(listOf(hi, hi, hi.copy(alpha = 0f)), startX = e.left - feather, endX = x + feather),
                        shadow = Shadow(glow.copy(alpha = 0.5f), blurRadius = 14f))
                }
            }
        }
    }
}

/** Points on the glyphs (from the measured character boxes) for the particle dissolve. */
private fun glyphPoints(layout: TextLayoutResult): List<FloatArray> {
    val out = ArrayList<FloatArray>()
    val rnd = kotlin.random.Random(layout.layoutInput.text.text.hashCode())
    val text = layout.layoutInput.text.text
    for (i in text.indices) {
        if (text[i].isWhitespace()) continue
        val b = runCatching { layout.getBoundingBox(i) }.getOrNull() ?: continue
        repeat(4) { out += floatArrayOf(b.left + rnd.nextFloat() * b.width, b.top + b.height * (0.25f + rnd.nextFloat() * 0.6f), rnd.nextFloat() - 0.5f, rnd.nextFloat()) }
        if (out.size > 360) break
    }
    return out
}

/**
 * All lyrics modes. Synced lyrics follow the playback position (seek, pause and resume included).
 * Lyrics without timestamps are shown as plain text: nothing pretends to be in sync.
 */
@UnstableApi
@Composable
fun LyricsStage(
    lines: List<LyricLine>?, loading: Boolean, mode: String, accent: Color, mood: Mood?, genre: Genre?,
    center: Boolean, clock: () -> Long, modifier: Modifier = Modifier, big: Boolean = false, scale: Float = 1f,
) {
    if (mode == "none") return
    val hi = lyricHighlight(accent)
    val baseCol = Color.White.copy(alpha = 0.42f)
    val glow = accent.copy(alpha = 0.85f)
    Box(modifier) {
        when {
            loading -> {}
            lines.isNullOrEmpty() -> Text("Chưa có lời cho bài này", style = lyricStyle(mood, 22f, genre), color = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.align(if (center) Alignment.Center else Alignment.CenterStart))
            lines.first().timeMs < 0 -> StaticLyrics(lines, mood, genre, center)
            else -> SyncedLyrics(lines, mode, hi, baseCol, glow, mood, genre, center, clock, big, scale)
        }
    }
}

@Composable
private fun StaticLyrics(lines: List<LyricLine>, mood: Mood?, genre: Genre?, center: Boolean) {
    val st = lyricStyle(mood, 21f, genre)
    LazyColumn(contentPadding = PaddingValues(vertical = 40.dp)) {
        item { Text("Lời này không có mốc thời gian nên hiển thị tĩnh", style = TextStyle(fontSize = 13.sp), color = Color.White.copy(alpha = 0.4f), modifier = Modifier.padding(bottom = 12.dp)) }
        itemsIndexed(lines) { _, l ->
            Text(l.text, style = st.copy(textAlign = if (center) TextAlign.Center else TextAlign.Start), color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp))
        }
    }
}

@UnstableApi
@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>, mode: String, hi: Color, baseCol: Color, glow: Color, mood: Mood?, genre: Genre?,
    center: Boolean, clock: () -> Long, big: Boolean, scale: Float,
) {
    // The current line, checked 12× a second (not every frame: the line list itself does not redraw).
    var cur by remember(lines) { mutableIntStateOf(-1) }
    var gap by remember(lines) { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(lines) {
        while (true) {
            val now = LyricsTiming.now() + 120
            val c = lines.indexOfLast { it.timeMs <= now }
            cur = c
            // Long instrumental gap after the current line.
            gap = c >= 0 && now > LyricsTiming.lineEnd(lines, c) + 2500 && (lines.getOrNull(c + 1)?.timeMs ?: Long.MAX_VALUE) - now > 3000
            kotlinx.coroutines.delay(80)
        }
    }
    val speed = 100f / Prefs.lyricsAnim.coerceIn(50, 150)
    val anim = remember(lines) { Animatable(1f) }
    var prev by remember(lines) { mutableIntStateOf(-1) }
    var shown by remember(lines) { mutableIntStateOf(-1) }
    LaunchedEffect(cur) {
        if (cur == shown) return@LaunchedEffect
        prev = shown; shown = cur
        anim.snapTo(if (instantForTest) 1f else 0f)
        if (!instantForTest) anim.animateTo(1f, tween((if (Fx.lyricsFx == "particles") 1100 else 650 * speed).toInt(), easing = FastOutSlowInEasing))
        prev = -1
    }
    if (mode == "full") { FullLyrics(lines, shown, hi, baseCol, glow, mood, genre, center, clock); return }
    val baseSize = when (mode) { "cinematic" -> 40f; "minimal" -> 22f; "floating" -> 36f; else -> if (big) 38f else 32f }
    val st = lyricStyle(mood, baseSize * scale, genre)
    Box(Modifier.fillMaxSize(), contentAlignment = if (mode == "minimal") Alignment.BottomCenter else Alignment.Center) {
        val p = { anim.value }
        val fx = Fx.lyricsFx
        if (prev >= 0 && anim.value < 1f) Window(lines, prev, mode, st, hi, baseCol, glow, center, clock, outgoing = true, p = p, fx = fx)
        if (shown >= 0) Window(lines, shown, mode, st, hi, baseCol, glow, center, clock, outgoing = false, p = p, fx = fx)
        else if (lines.first().timeMs > 2500) Interlude(hi, clock, Modifier.align(Alignment.Center))
        // Long instrumental gap after the current line: a soft beat-breathing "♪ • • •".
        if (gap) {
            Interlude(hi, clock, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
        }
    }
}

/** The visible group of lines around [idx] for one mode, entering or leaving with the chosen effect. */
@Composable
private fun Window(
    lines: List<LyricLine>, idx: Int, mode: String, st: TextStyle, hi: Color, baseCol: Color, glow: Color,
    center: Boolean, clock: () -> Long, outgoing: Boolean, p: () -> Float, fx: String,
) {
    val blurOk = MusicPerf.blur
    val m = Modifier.graphicsLayer {
        val t = p()
        val k = if (outgoing) t else 1f - t
        alpha = if (outgoing) (1f - t) * (if (fx == "particles") 1f else 1f) else t
        translationY = when {
            fx == "blur" -> 0f
            outgoing -> -k * 42.dp.toPx()
            else -> k * 52.dp.toPx()
        }
        val s = if (fx == "blur") 0.97f + 0.03f * (1f - k) else 1f
        scaleX = s; scaleY = s
        if (blurOk && (fx == "blur" || fx == "fade") && k > 0.01f) {
            val r = (if (fx == "blur") 16f else 6f) * k * density
            renderEffect = androidx.compose.ui.graphics.BlurEffect(r, r, androidx.compose.ui.graphics.TileMode.Decal)
        }
    }
    val wave: Modifier = if (fx == "wave" && !outgoing) Modifier.graphicsLayer { translationY = sin(clock() / 1e9f * 1.3f) * 4.dp.toPx() } else Modifier
    val diss: () -> Float = { if (outgoing && fx == "particles") p() else 0f }
    val wrap = if (outgoing && fx == "particles") Modifier else m
    when (mode) {
        "cinematic" -> Column(wrap.then(wave).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            KaraokeLine(lines[idx], LyricsTiming.lineEnd(lines, idx), st, Color.White.copy(alpha = 0.36f), hi, glow, !outgoing, true, clock, dissolve = diss)
            Translation(lines[idx].text, center = true)
            lines.getOrNull(idx + 1)?.let { n ->
                Spacer(Modifier.height(18.dp))
                KaraokeLine(n, 0, st.copy(fontSize = st.fontSize * 0.6f, lineHeight = st.lineHeight * 0.6f), Color.White.copy(alpha = 0.38f), hi, glow, false, true, clock,
                    Modifier.then(if (blurOk) Modifier.blur(1.5.dp) else Modifier))
            }
        }
        "minimal" -> Column(wrap.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            KaraokeLine(lines[idx], LyricsTiming.lineEnd(lines, idx), st, baseCol, hi, glow, !outgoing, true, clock, dissolve = diss)
        }
        "floating" -> FloatingWindow(lines, idx, st, hi, baseCol, glow, clock, wrap.then(wave), outgoing, diss)
        else -> Column(wrap.then(wave).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
            // Karaoke: one line before (faded), the sung line, three after blurring with distance.
            lines.getOrNull(idx - 1)?.let { KaraokeLine(it, 0, st.copy(fontSize = st.fontSize * 0.78f, lineHeight = st.lineHeight * 0.78f), Color.White.copy(alpha = 0.28f), hi, glow, false, center, clock) }
            KaraokeLine(lines[idx], LyricsTiming.lineEnd(lines, idx), st, Color.White.copy(alpha = 0.36f), hi, glow, !outgoing, center, clock, dissolve = diss)
            Translation(lines[idx].text, center)
            for (d in 1..3) lines.getOrNull(idx + d)?.let { l ->
                KaraokeLine(l, 0, st.copy(fontSize = st.fontSize * 0.78f, lineHeight = st.lineHeight * 0.78f), Color.White.copy(alpha = 0.5f - d * 0.1f), hi, glow, false, center, clock,
                    if (blurOk) Modifier.blur((d * 1.6f).dp) else Modifier)
            }
        }
    }
}

/** Floating: the sung line in the middle; earlier lines drift up and away in their own places. */
@Composable
private fun FloatingWindow(
    lines: List<LyricLine>, idx: Int, st: TextStyle, hi: Color, baseCol: Color, glow: Color, clock: () -> Long,
    m: Modifier, outgoing: Boolean, diss: () -> Float,
) {
    Box(m.fillMaxSize()) {
        for (back in 2 downTo 1) {
            val i = idx - back; if (i < 0) continue
            val side = if (i % 2 == 0) -1f else 1f
            KaraokeLine(lines[i], 0, st.copy(fontSize = st.fontSize * 0.62f, lineHeight = st.lineHeight * 0.62f), Color.White.copy(alpha = 0.22f / back), hi, glow, false, true, clock,
                Modifier.align(Alignment.Center).padding(horizontal = 80.dp).graphicsLayer {
                    val age = (LyricsTiming.now() - lines[idx].timeMs) / 1000f
                    translationY = -(110f * back + age * 6f).dp.toPx(); translationX = side * (60f + back * 30f).dp.toPx()
                })
        }
        Box(Modifier.align(Alignment.Center).padding(horizontal = 60.dp).graphicsLayer {
            if (!outgoing) translationY = -((LyricsTiming.now() - lines[idx].timeMs) / 1000f * 2.5f).coerceAtMost(14f).dp.toPx()
        }) {
            KaraokeLine(lines[idx], LyricsTiming.lineEnd(lines, idx), st, baseCol, hi, glow, !outgoing, true, clock, dissolve = diss)
        }
    }
}

@Composable
private fun Translation(text: String, center: Boolean) {
    if (!Prefs.lyricsBilingual || !vn.songtv.app.data.ViText.looksEnglish(text)) return
    val vi by vn.songtv.app.data.rememberVi(text)
    if (vi != null && vi != text) Text(vi!!, style = TextStyle(fontSize = 18.sp, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Light,
        textAlign = if (center) TextAlign.Center else TextAlign.Start), color = Color.White.copy(alpha = 0.6f), modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
}

@Composable
private fun Interlude(hi: Color, clock: () -> Long, modifier: Modifier) {
    Canvas(modifier.padding(8.dp).height(24.dp).fillMaxWidth(0.2f)) {
        val t = clock() / 1e9f
        val b = AudioSpectrum.beat
        for (k in 0..2) {
            val a = 0.35f + 0.65f * ((sin(t * 2.2f - k * 0.7f) + 1f) / 2f)
            drawCircle(hi, (5f + 2f * b) * density, Offset(size.width / 2 + (k - 1) * 22f * density, size.height / 2), alpha = a)
        }
    }
}

/** Full lyrics: every line, auto-scrolled, nearer lines sharper (blur grows with distance). */
@Composable
private fun FullLyrics(lines: List<LyricLine>, cur: Int, hi: Color, baseCol: Color, glow: Color, mood: Mood?, genre: Genre?, center: Boolean, clock: () -> Long) {
    val st = lyricStyle(mood, 26f, genre)
    val state = rememberLazyListState()
    LaunchedEffect(cur) { if (cur >= 0 && Prefs.lyricsAutoScroll) state.animateScrollToItem((cur - 2).coerceAtLeast(0)) }
    val blurOk = MusicPerf.blur
    LazyColumn(state = state, contentPadding = PaddingValues(top = 90.dp, bottom = 260.dp)) {
        itemsIndexed(lines) { i, l ->
            val d = abs(i - cur)
            KaraokeLine(l, LyricsTiming.lineEnd(lines, i), st, if (i < cur) Color.White.copy(alpha = 0.5f) else baseCol.copy(alpha = (0.55f - d * 0.06f).coerceAtLeast(0.2f)),
                hi, glow, i == cur, center, clock,
                Modifier.padding(vertical = 7.dp).then(if (blurOk && d in 2..6 && i > cur) Modifier.blur(((d - 1) * 0.9f).dp) else Modifier))
        }
    }
}
