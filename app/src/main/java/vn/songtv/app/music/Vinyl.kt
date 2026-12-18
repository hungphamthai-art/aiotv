package vn.songtv.app.music

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import vn.songtv.app.data.Prefs
import vn.songtv.app.player.AudioSpectrum

/**
 * The record. The disc (grooves, label = artwork) is recorded once and only rotated per frame
 * ([angle] is read in the layer block), so spinning costs no redraw. On top, fixed light: a soft
 * sheen the grooves turn under (so the reflection seems to move), a slow light ring on the rim,
 * the album halo behind, a contact shadow below, and the tonearm, lowered while playing.
 */
@UnstableApi
@Composable
fun VinylRecord(
    art: String?, accent: Color, second: Color, size: Dp, angle: () -> Float, clock: () -> Long,
    playing: Boolean, ring: Boolean, modifier: Modifier = Modifier,
) {
    val style = Prefs.vinylStyle
    val glow = Prefs.vinylGlow / 100f
    val arm by animateFloatAsState(if (playing) 1f else 0f, tween(900), label = "arm")
    Box(modifier.size(size * 1.22f), contentAlignment = Alignment.Center) {
        // Halo + contact shadow + circular spectrum (behind the disc).
        Canvas(Modifier.fillMaxSize()) {
            clock()
            val c = center; val r = size.toPx() / 2
            val bass = (AudioSpectrum.bass * sensitivity()).coerceIn(0f, 1f)
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = (0.35f + 0.35f * bass) * glow), Color.Transparent), c, r * 1.35f), r * 1.35f, c)
            drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), c + Offset(0f, r * 0.12f), r * 1.08f),
                Offset(c.x - r * 1.05f, c.y - r * 0.9f), Size(r * 2.1f, r * 2.1f))
            if (ring) ringSpectrum(c, r, accent, second)
        }
        // The disc itself, turning.
        Box(Modifier.size(size).graphicsLayer { rotationZ = angle() }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = this.size.minDimension / 2; val c = center
                val (inner, outer) = when (style) {
                    "color" -> accent.copy(alpha = 1f).let { Color(it.red * 0.45f, it.green * 0.45f, it.blue * 0.45f) } to Color(accent.red * 0.18f, accent.green * 0.18f, accent.blue * 0.18f)
                    "clear" -> Color(0x55FFFFFF) to Color(0x22FFFFFF)
                    "gold" -> Color(0xFF6B5320) to Color(0xFF2A2010)
                    else -> Color(0xFF1C1C21) to Color(0xFF060608)
                }
                drawCircle(Brush.radialGradient(listOf(inner, outer), c, r), r, c)
                var g = r * 0.97f; var k = 0
                while (g > r * 0.38f) {
                    drawCircle(Color.White.copy(alpha = if (k % 7 == 0) 0.07f else 0.035f), g, c, style = Stroke(0.7f * density)); g -= 2.4f * density; k++
                }
                // Lead-in and lead-out bands.
                drawCircle(Color.Black.copy(alpha = 0.35f), r * 0.985f, c, style = Stroke(r * 0.02f))
                drawCircle(Color.Black.copy(alpha = 0.3f), r * 0.4f, c, style = Stroke(r * 0.02f))
                // A tiny mark on the label edge so the turning is visible even on a plain cover.
                drawCircle(Color.White.copy(alpha = 0.5f), r * 0.012f, c + Offset(0f, -r * 0.36f))
            }
            Crossfade(art, animationSpec = tween(700), label = "label") { a ->
                AsyncImage(a, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size * 0.62f).clip(CircleShape))
            }
            Box(Modifier.size(size * 0.05f).background(Color(0xFF0A0A0C), CircleShape))
        }
        // Fixed light over the turning grooves, and a slow light ring on the rim.
        Canvas(Modifier.size(size)) {
            val r = this.size.minDimension / 2
            drawCircle(Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.13f), Color.Transparent, Color.Transparent,
                Color.White.copy(alpha = 0.09f), Color.Transparent), center), r)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.05f), Color.Transparent), center + Offset(-r * 0.3f, -r * 0.35f), r * 0.8f), r)
            val t = clock() / 1e9f
            rotate(t * 25f % 360f) {
                drawArc(Brush.sweepGradient(listOf(Color.Transparent, accent.copy(alpha = 0.7f * glow), Color.Transparent), center), 0f, 70f, false,
                    style = Stroke(2f * density, cap = StrokeCap.Round))
            }
        }
        if (Prefs.vinylArm) Canvas(Modifier.fillMaxSize()) {
            // Tonearm: pivot at the top right; rests outside when paused, on the record when playing.
            val r = size.toPx() / 2
            val pivot = Offset(center.x + r * 1.02f, center.y - r * 0.92f)
            val rest = -6f; val onRecord = 20f
            rotate(rest + (onRecord - rest) * arm, pivot) {
                val tip = pivot + Offset(-r * 0.12f, r * 1.25f)
                drawLine(Color(0xFFB8BCC6), pivot, tip, 4.5f * density, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.35f), pivot + Offset(-1.5f * density, 0f), tip + Offset(-1.5f * density, 0f), 1.2f * density)
                drawRoundRect(Color(0xFF2A2C33), tip + Offset(-9f * density, -4f * density), Size(18f * density, 26f * density), androidx.compose.ui.geometry.CornerRadius(4f * density))
            }
            drawCircle(Color(0xFF3A3D46), 15f * density, pivot)
            drawCircle(Color(0xFF8D919C), 7f * density, pivot)
        }
    }
}

/** Degrees per second for the chosen speed (33⅓, 45, or a slow 16 for the relaxed look). */
fun vinylDegPerSec() = when (Prefs.vinylRpm) { 45 -> 270f; 16 -> 96f; else -> 200f }
