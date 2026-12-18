package vn.songtv.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import vn.aio.core.data.Media
import vn.aio.core.designsystem.C
import vn.aio.core.designsystem.NexoraWordmark
import vn.aio.core.designsystem.Nx
import vn.aio.core.designsystem.nexoraEmblem
import vn.aio.core.provider.Section
import vn.songtv.app.ui.KeyHub
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val TOTAL = 3600f

/** 0..1 progress of [t] (ms) through [a, b], smoothstep-eased. */
private fun win(t: Float, a: Float, b: Float): Float {
    val x = ((t - a) / (b - a)).coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}

private class Mote(val x: Float, val y: Float, val r: Float, val speed: Float, val ice: Boolean, val a: Float, val drift: Float)

/**
 * Cinematic intro (3.6 s, cold start only, no sound; any key skips it, it can be turned off).
 *  1 Darkness (0–0.9 s): black, mist bands and a violet light stream; energy motes drift up.
 *  2 Sigil (0.4–1.8 s): twelve rune marks spiral in from the dark and lock into a circle.
 *  3 Awakening (1.2–2.4 s): the crystal and metal N rise out of the dark, the ring is engraved,
 *    an arc of energy circles it, a glint crosses the N, the ice star lights, a shockwave rolls out,
 *    slow light rays turn behind the emblem.
 *  4 Brand (2.3–3.3 s): NEXORA is written by light from left to right, then a light band sweeps it.
 *  5 Transition (3.15–3.6 s): a soft flare, the camera pushes into the emblem, fade to the gateway.
 * One clock drives everything in the draw / layer phase (no recomposition per frame); geometry is
 * built once per size, so each frame only draws.
 */
@Composable
fun SplashScreen(onDone: () -> Unit = {}, previewAt: Float? = null) {
    val done = rememberUpdatedState(onDone)
    val t = remember { Animatable(previewAt ?: 0f) }
    val motes = remember {
        val r = Random(7)
        List(64) { Mote(r.nextFloat(), r.nextFloat(), 0.7f + r.nextFloat() * 1.9f, 0.03f + r.nextFloat() * 0.09f, r.nextFloat() < 0.3f, 0.2f + r.nextFloat() * 0.6f, r.nextFloat() * 6.28f) }
    }
    if (previewAt == null) LaunchedEffect(Unit) {
        t.animateTo(TOTAL, tween(TOTAL.toInt(), easing = LinearEasing))
        done.value()
    }
    // Warm the area used last time while the intro plays.
    LaunchedEffect(Unit) {
        val (key, sec) = when (vn.songtv.app.ui.Mode.of(vn.songtv.app.data.Prefs.lastMode)) {
            vn.songtv.app.ui.Mode.YOUTUBE -> "youtube" to Section.YOUTUBE
            else -> "home" to Section.HOME
        }
        // Off the main thread: loading and parsing rows here made the intro stall for a moment.
        if (Cache.get(key) == null) runCatching {
            val rows = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Media.section(sec) }
            Cache.put(key, rows)
        }
    }
    DisposableEffect(Unit) {
        KeyHub.handler = { e -> if (e.action == android.view.KeyEvent.ACTION_DOWN) done.value(); true }
        onDispose { KeyHub.handler = null }
    }

    Box(
        Modifier.fillMaxSize().background(C.Bg).drawWithCache {
            val w = size.width; val h = size.height
            val haze = Brush.radialGradient(listOf(Color(0xFF2A1A5C), Color.Transparent), Offset(w * 0.5f, h * 0.44f), w * 0.55f)
            val mistColors = listOf(Color.Transparent, Color(0xFF1C1534), Color.Transparent)
            val ice = Nx.Ice; val lilac = Color(0xFFA78BFA)
            onDrawBehind {
                val ms = t.value
                val dark = 1f - win(ms, 3250f, TOTAL)
                val light = win(ms, 0f, 900f) * dark
                drawRect(haze, alpha = 0.45f * light)
                // Two slow mist bands crossing the frame.
                for (i in 0..1) {
                    val y = h * (0.28f + 0.42f * i) + (ms / TOTAL) * h * 0.06f * (if (i == 0) 1 else -1)
                    drawRect(Brush.verticalGradient(mistColors, startY = y - h * 0.12f, endY = y + h * 0.12f), Offset(0f, y - h * 0.12f), androidx.compose.ui.geometry.Size(w, h * 0.24f), alpha = 0.55f * light)
                }
                val sx = w * (0.15f + 0.3f * ms / TOTAL)
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Nx.Violet.copy(alpha = 0.09f), Color.Transparent), Offset(sx - w * 0.25f, 0f), Offset(sx + w * 0.25f, h)), alpha = light)
                val motesA = win(ms, 100f, 1000f) * dark
                for (m in motes) {
                    val y = ((m.y - ms / 1000f * m.speed) % 1f + 1f) % 1f
                    val x = m.x * w + sin(ms / 900f + m.drift) * 6.dp.toPx()
                    drawCircle(if (m.ice) ice else lilac, m.r * density, Offset(x, y * h), alpha = m.a * motesA)
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        // Camera push on a full-screen layer, so nothing is cut at its own bounds.
        Box(Modifier.fillMaxSize().graphicsLayer {
            val ms = t.value
            val push = win(ms, 3150f, TOTAL)
            scaleX = 1f + 0.6f * push * push; scaleY = scaleX
            alpha = 1f - win(ms, 3300f, TOTAL)
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(190.dp).drawWithCache {
                        val cx = size.width / 2; val cy = size.height / 2; val r = size.minDimension / 2
                        val center = Offset(cx, cy)
                        val ray = Path().apply { moveTo(cx, cy); lineTo(cx - r * 0.05f, cy - r * 2.6f); lineTo(cx + r * 0.05f, cy - r * 2.6f); close() }
                        val rayBrush = Brush.radialGradient(listOf(Color(0x55A78BFA), Color.Transparent), center, r * 2.6f)
                        val flare = Brush.radialGradient(listOf(Color.White, Nx.Violet.copy(alpha = 0.5f), Color.Transparent), center, r * 1.6f)
                        val rune = Path().apply { moveTo(0f, -r * 0.07f); lineTo(r * 0.035f, 0f); lineTo(0f, r * 0.07f); lineTo(-r * 0.035f, 0f); close() }
                        onDrawBehind {
                            val ms = t.value
                            // Light rays turning slowly behind the emblem.
                            val rays = win(ms, 1700f, 2400f) * (1f - win(ms, 3200f, TOTAL))
                            if (rays > 0f) rotate(ms / 40f, center) {
                                for (i in 0 until 10) rotate(i * 36f, center) { drawPath(ray, rayBrush, alpha = rays * (if (i % 2 == 0) 0.9f else 0.5f)) }
                            }
                            // Sigil: rune marks spiral in and lock on the ring, then hand over to it.
                            val gather = win(ms, 400f, 1550f)
                            val runesA = win(ms, 400f, 900f) * (1f - win(ms, 1700f, 2100f))
                            if (runesA > 0f) for (i in 0 until 12) {
                                val ang = Math.toRadians((i * 30.0) + (1f - gather) * 160.0 - 90.0)
                                val rr = r * (0.9f + 1.5f * (1f - gather))
                                val p = Offset(cx + rr * cos(ang).toFloat(), cy + rr * sin(ang).toFloat())
                                rotate((i * 30f) + (1f - gather) * 160f, p) {
                                    translate(p.x, p.y) { drawPath(rune, if (i % 3 == 0) Nx.Ice else Nx.Silver, alpha = runesA) }
                                }
                            }
                            // Shockwave when the emblem is complete.
                            val wave = win(ms, 2050f, 2650f)
                            if (wave in 0.001f..0.999f) {
                                val wr = r * (0.95f + 2.2f * wave)
                                drawCircle(Nx.Violet, wr, center, alpha = 0.55f * (1f - wave), style = Stroke((1.5f + 3.5f * (1f - wave)) * density))
                                drawCircle(Nx.Ice, wr * 0.96f, center, alpha = 0.35f * (1f - wave), style = Stroke(1.2f * density))
                            }
                            // Sparks thrown out with the shockwave.
                            if (wave in 0.001f..0.999f) for (i in 0 until 28) {
                                val a = i * 12.86f + (i % 3) * 4f
                                val rad = Math.toRadians(a.toDouble())
                                val d = r * (1.0f + (2.0f + (i % 5) * 0.25f) * wave)
                                val p = Offset(cx + d * cos(rad).toFloat(), cy + d * sin(rad).toFloat())
                                drawCircle(if (i % 4 == 0) Nx.Ice else Color(0xFFC4B5FD), (2.2f - 1.6f * wave) * density, p, alpha = 0.9f * (1f - wave))
                            }
                            // Light orbiting the ring while the emblem wakes.
                            val orbit = win(ms, 1500f, 1900f) * (1f - win(ms, 3100f, 3400f))
                            if (orbit > 0f) for (k in 0 until 3) {
                                val a = Math.toRadians((ms / 6f + k * 120f).toDouble())
                                val p = Offset(cx + r * 0.88f * cos(a).toFloat(), cy + r * 0.88f * sin(a).toFloat())
                                drawCircle(Brush.radialGradient(listOf(Nx.Ice, Color.Transparent), p, 9f * density), 9f * density, p, alpha = orbit)
                                drawCircle(Color.White, 1.6f * density, p, alpha = orbit)
                            }
                            // Pool of light under the emblem.
                            val floor = win(ms, 1600f, 2300f) * (1f - win(ms, 3200f, TOTAL))
                            if (floor > 0f) scale(2.6f, 0.5f, Offset(cx, cy + r * 1.15f)) {
                                drawCircle(Brush.radialGradient(listOf(Nx.Violet.copy(alpha = 0.5f), Color.Transparent), Offset(cx, cy + r * 1.15f), r * 0.55f), r * 0.55f, Offset(cx, cy + r * 1.15f), alpha = floor)
                            }
                            val ms2 = ms
                            nexoraEmblem(
                                glow = win(ms2, 1300f, 2100f) * (1f + 0.7f * win(ms2, 3000f, 3350f)),
                                reveal = win(ms2, 1200f, 2050f),
                                sheen = if (ms2 in 1800f..2400f) (ms2 - 1800f) / 600f else -1f,
                                ring = win(ms2, 1450f, 2100f),
                                energy = if (ms2 in 1250f..3150f) (ms2 - 1250f) / 1250f else -1f,
                                spark = win(ms2, 1950f, 2250f),
                            )
                            // Final flare before the push-in.
                            val f = win(ms, 3050f, 3250f) * (1f - win(ms, 3250f, 3500f))
                            if (f > 0f) drawCircle(flare, r * 1.6f, center, alpha = 0.55f * f)
                        }
                    }.graphicsLayer {
                        val rise = win(t.value, 1150f, 2050f)
                        translationY = (1f - rise) * 16.dp.toPx()
                        val s = 0.92f + 0.08f * rise; scaleX = s; scaleY = s
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                )
                Spacer(Modifier.height(26.dp))
                NexoraWordmark(
                    40,
                    Modifier.graphicsLayer {
                        val a = win(t.value, 2300f, 2600f)
                        alpha = a; translationY = (1f - win(t.value, 2300f, 2900f)) * 10.dp.toPx()
                    },
                    shine = { val ms = t.value; if (ms in 2800f..3350f) (ms - 2800f) / 550f else -1f },
                    wipe = { win(t.value, 2300f, 2950f) },
                )
            }
        }
    }
}
