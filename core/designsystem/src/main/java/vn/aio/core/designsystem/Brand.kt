package vn.aio.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlin.math.cos
import kotlin.math.sin

/** Cinzel SemiBold (SIL OFL 1.1), the NEXORA wordmark face. */
val Cinzel = FontFamily(Font(R.font.cinzel_semibold, FontWeight.SemiBold))

object Nx {
    val Silver1 = Color(0xFFF4F6FA); val Silver = Color(0xFFAEB4C2); val Silver3 = Color(0xFF5A6070)
    val Silver4 = Color(0xFFD5D9E2); val Silver5 = Color(0xFF7D8394)
    val Violet = Color(0xFF8055FF); val Ice = Color(0xFFCFE8FF)
    val Core1 = Color(0xFF3A2470); val Core2 = Color(0xFF171126); val Obsidian = Color(0xFF08090D)
    val metal = listOf(0f to Silver1, 0.38f to Silver, 0.55f to Silver3, 0.78f to Silver4, 1f to Silver5)
}

private fun poly(s: Float, o: Offset, vararg p: Float) = Path().apply {
    moveTo(o.x + p[0] * s, o.y + p[1] * s)
    var i = 2; while (i < p.size) { lineTo(o.x + p[i] * s, o.y + p[i + 1] * s); i += 2 }
    close()
}

/**
 * The NEXORA emblem (200-unit grid): a metal N with 180° symmetry inside a crystal rhombus (the
 * gateway), ringed by a celestial circle with engraved ticks, an ice spark on the top tip.
 * Parameters drive the intro: [reveal] fades the metal in, [sheen] (0..1, <0 off) sweeps a light
 * band across the N, [ring] (0..1) draws the outer ring, [energy] spins an arc of violet energy.
 */
/** Paths and brushes of the emblem for one size: built once, reused every frame (intro, focus glow). */
private class EmblemGeom(w: Float, h: Float) {
    val s = minOf(w, h) / 200f
    val o = Offset((w - 200 * s) / 2, (h - 200 * s) / 2)
    fun pt(x: Float, y: Float) = Offset(o.x + x * s, o.y + y * s)
    val c = pt(100f, 100f)
    val metal = Brush.verticalGradient(*Nx.metal.toTypedArray(), startY = o.y, endY = o.y + 200 * s)
    val dark = Brush.linearGradient(listOf(Color(0xFFC9CED8), Color(0xFF6C7282), Color(0xFF3B4050)), pt(68f, 64f), pt(132f, 136f))
    val L = poly(s, o, 68f, 78f, 82f, 64f, 82f, 140f, 68f, 140f)
    val R = poly(s, o, 132f, 122f, 118f, 136f, 118f, 60f, 132f, 60f)
    val D = poly(s, o, 68f, 78f, 82f, 64f, 132f, 122f, 118f, 136f)
    val gem = poly(s, o, 100f, 8f, 166f, 100f, 100f, 192f, 34f, 100f)
    val inner = poly(s, o, 100f, 24f, 154f, 100f, 100f, 176f, 46f, 100f)
    val core = Brush.radialGradient(listOf(Nx.Core1, Nx.Core2, Nx.Obsidian), c, 92 * s)
    val star = poly(s, o, 100f, 0f, 102.2f, 5.8f, 108f, 8f, 102.2f, 10.2f, 100f, 16f, 97.8f, 10.2f, 92f, 8f, 97.8f, 5.8f)
    val gems = listOf(16f, 184f).map { x -> poly(s, o, x - 4.5f, 100f, x, 95.5f, x + 4.5f, 100f, x, 104.5f) }
    val ticks = listOf(45.0, 135.0, 225.0, 315.0).map { a ->
        val r = Math.toRadians(a); val cs = cos(r).toFloat(); val sn = sin(r).toFloat()
        pt(100 + 78 * cs, 100 + 78 * sn) to pt(100 + 90 * cs, 100 + 90 * sn)
    }
    val dash = PathEffect.dashPathEffect(floatArrayOf(1 * s, 5 * s))
    val energy = Brush.sweepGradient(listOf(Color.Transparent, Nx.Violet, Nx.Ice, Color.Transparent), c)
}

private val geoms = object : LinkedHashMap<Long, EmblemGeom>(8, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, EmblemGeom>?) = size > 8
}
private fun geom(sz: Size): EmblemGeom {
    val k = (sz.width.toRawBits().toLong() shl 32) or (sz.height.toRawBits().toLong() and 0xffffffffL)
    return geoms.getOrPut(k) { EmblemGeom(sz.width, sz.height) }
}

fun DrawScope.nexoraEmblem(
    glow: Float = 1f, reveal: Float = 1f, sheen: Float = -1f, ring: Float = 1f, energy: Float = -1f,
    spark: Float = 1f, detail: Boolean = true, mono: Color? = null,
) {
    val g = geom(size)
    val s = g.s; val c = g.c
    fun pt(x: Float, y: Float) = g.pt(x, y)
    val metal = g.metal; val dark = g.dark; val L = g.L; val R = g.R; val D = g.D; val gem = g.gem
    if (mono != null) {
        drawCircle(mono, 84 * s, c, style = Stroke(3 * s))
        drawPath(gem, mono, style = Stroke(4 * s))
        drawPath(L, mono); drawPath(D, mono); drawPath(R, mono)
        return
    }
    if (glow > 0f) drawCircle(Brush.radialGradient(listOf(Nx.Violet.copy(alpha = 0.42f * glow), Color.Transparent), c, 96 * s), 96 * s, c)
    if (ring > 0f) {
        drawArc(metal, -90f, 360f * ring, false, pt(16f, 16f), Size(168 * s, 168 * s), style = Stroke(1.6f * s), alpha = ring.coerceAtMost(1f))
        if (detail) {
            drawCircle(Nx.Silver.copy(alpha = 0.35f * ring), 76 * s, c, style = Stroke(0.9f * s, pathEffect = g.dash))
            for ((a, b) in g.ticks) drawLine(metal, a, b, 1.6f * s, StrokeCap.Round, alpha = ring)
            for (p in g.gems) drawPath(p, metal, alpha = ring)
        }
    }
    if (energy >= 0f) {
        val sweep = 70f
        drawArc(g.energy, energy * 360f - 90f, sweep, false,
            pt(10f, 10f), Size(180 * s, 180 * s), style = Stroke(3.2f * s, cap = StrokeCap.Round))
    }
    drawPath(gem, g.core, alpha = reveal.coerceIn(0f, 1f))
    drawPath(gem, metal, alpha = reveal, style = Stroke(2.4f * s))
    if (detail) drawPath(g.inner, Nx.Silver.copy(alpha = 0.28f * reveal), style = Stroke(0.9f * s))
    drawPath(D, dark, alpha = reveal); drawPath(L, metal, alpha = reveal); drawPath(R, metal, alpha = reveal)
    drawLine(Nx.Violet.copy(alpha = 0.9f * reveal), pt(82f, 64f), pt(132f, 122f), 1.2f * s)
    if (sheen in 0f..1f) {
        val x = -60f + 320f * sheen
        val band = Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.75f), Color.Transparent), pt(x - 30, 40f), pt(x + 30, 160f))
        drawPath(L, band); drawPath(D, band); drawPath(R, band)
    }
    if (spark > 0f) {
        drawCircle(Brush.radialGradient(listOf(Nx.Ice.copy(alpha = 0.55f * spark), Color.Transparent), pt(100f, 8f), 14 * s), 14 * s, pt(100f, 8f))
        drawPath(g.star, Nx.Ice, alpha = spark)
    }
}

@Composable
fun NexoraEmblem(size: Dp, modifier: Modifier = Modifier, glow: Float = 1f, detail: Boolean = size >= 40.dp, mono: Color? = null) {
    Canvas(modifier.size(size)) { nexoraEmblem(glow = glow, detail = detail, mono = mono) }
}

/** The custom X of the wordmark: a silver blade crossing a violet energy stroke at a small diamond. */
fun DrawScope.nexoraX(mono: Color? = null) {
    val s = size.height / 100f; val o = Offset.Zero
    val a = poly(s, o, 94f, 0f, 100f, 0f, 6f, 100f, 0f, 100f)
    val b = poly(s, o, 0f, 0f, 13f, 0f, 100f, 100f, 87f, 100f)
    val d = poly(s, o, 50f, 38f, 62f, 50f, 50f, 62f, 38f, 50f)
    if (mono != null) { drawPath(a, mono); drawPath(b, mono); drawPath(d, mono); return }
    drawPath(a, Brush.linearGradient(listOf(Color(0xFFB9A3FF), Color(0xFF5B34E0)), Offset(100 * s, 0f), Offset(0f, 100 * s)))
    drawPath(b, Brush.verticalGradient(*Nx.metal.toTypedArray(), startY = 0f, endY = 100 * s))
    drawPath(d, Nx.Silver1); drawPath(d, Nx.Obsidian, style = Stroke(3 * s))
}

/**
 * NEXORA wordmark: Cinzel capitals, wide tracking, metallic fill, custom X. [shine] (0..1, <0 off)
 * sweeps a light band across the letters (intro).
 */
@Composable
fun NexoraWordmark(size: Int, modifier: Modifier = Modifier, mono: Color? = null, shine: () -> Float = { -1f }, wipe: () -> Float = { 1f }) {
    val style = MaterialTheme.typography.headlineLarge.copy(
        fontFamily = Cinzel, fontWeight = FontWeight.SemiBold, fontSize = size.sp, letterSpacing = (size * 0.2f).sp,
        lineHeight = (size * 1.15f).sp,
    ).let { if (mono != null) it.copy(color = mono) else it.copy(brush = Brush.verticalGradient(listOf(Nx.Silver1, Nx.Silver, Color(0xFF646A7A), Nx.Silver4, Color(0xFF9097A6)))) }
    val cap = (size * 0.70f).dp
    Row(
        modifier.graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen).drawWithContent {
            drawContent()
            // Written by light, left to right (intro): a soft-edged mask over the letters.
            val w = wipe()
            if (w < 1f) {
                val edge = this.size.width * 0.18f
                val x = -edge + (this.size.width + edge) * w.coerceIn(0f, 1f)
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = x, endX = x + edge),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            }
            val t = shine()
            if (t in 0f..1f) {
                val x = -0.3f * this.size.width + 1.6f * this.size.width * t
                drawRect(
                    Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent), Offset(x - this.size.height, 0f), Offset(x + this.size.height, this.size.height)),
                    blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop,
                )
            }
        },
    ) {
        Text("NE", Modifier.alignByBaseline(), style = style, maxLines = 1, softWrap = false)
        Canvas(Modifier.alignBy { it.measuredHeight }.size(cap * 0.98f, cap)) { nexoraX(mono) }
        Spacer(Modifier.width((size * 0.2f).dp))
        Text("ORA", Modifier.alignByBaseline(), style = style, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(0.dp))
    }
}

/** Emblem + wordmark, horizontal (top bar, gateway). */
@Composable
fun NexoraLogo(size: Int = 24, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        NexoraEmblem((size * 1.7f).dp, glow = 0.8f)
        Spacer(Modifier.width((size * 0.45f).dp))
        NexoraWordmark(size)
    }
}

/** Old name kept so existing call sites show the new brand. */
@Composable
fun AioWordmark(size: Int = 24) = NexoraLogo(size)
