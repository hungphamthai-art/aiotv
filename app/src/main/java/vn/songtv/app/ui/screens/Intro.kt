package vn.songtv.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import vn.aio.core.data.Media
import vn.aio.core.designsystem.C
import vn.aio.core.designsystem.NexoraWordmark
import vn.aio.core.designsystem.Nx
import vn.aio.core.designsystem.nexoraEmblem
import vn.aio.core.provider.Section
import vn.songtv.app.ui.KeyHub
import kotlin.random.Random

private const val TOTAL = 2700f

/** 0..1 progress of [t] (ms) through the window [a, b], eased. */
private fun win(t: Float, a: Float, b: Float): Float {
    val x = ((t - a) / (b - a)).coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}

private class Mote(val x: Float, val y: Float, val r: Float, val speed: Float, val ice: Boolean, val a: Float)

/**
 * Cinematic intro (≈2.7 s, cold start only, no sound). Any key skips it.
 * 1 Darkness: black, a faint violet light stream, drifting energy motes.
 * 2 Awakening: the emblem rises from the dark (metal reveal), its ring is drawn, an arc of energy
 *   circles it, a light glint crosses the N.
 * 3 Brand reveal: NEXORA fades up under the emblem, a light band sweeps the letters.
 * 4 Transition: the emblem brightens, the camera pushes in, everything fades into the gateway.
 * Everything animates in the draw / layer phase from one clock: no recomposition per frame.
 */
@Composable
fun SplashScreen(onDone: () -> Unit = {}, previewAt: Float? = null) {
    val done = rememberUpdatedState(onDone)
    val t = remember { Animatable(previewAt ?: 0f) }
    val motes = remember {
        val r = Random(7)
        List(46) { Mote(r.nextFloat(), r.nextFloat(), 0.8f + r.nextFloat() * 1.8f, 0.04f + r.nextFloat() * 0.08f, r.nextFloat() < 0.3f, 0.25f + r.nextFloat() * 0.55f) }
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
        if (Cache.get(key) == null) runCatching { Cache.put(key, Media.section(sec)) }
    }
    DisposableEffect(Unit) {
        KeyHub.handler = { e -> if (e.action == android.view.KeyEvent.ACTION_DOWN) done.value(); true }
        onDispose { KeyHub.handler = null }
    }

    Box(Modifier.fillMaxSize().background(C.Bg), contentAlignment = Alignment.Center) {
        // Atmosphere: light stream + motes.
        Canvas(Modifier.fillMaxSize()) {
            val ms = t.value
            val dark = 1f - win(ms, 2250f, TOTAL)
            val light = win(ms, 0f, 700f) * dark
            val w = size.width; val h = size.height
            drawRect(Brush.radialGradient(listOf(Color(0xFF2A1A5C).copy(alpha = 0.42f * light), Color.Transparent), Offset(w * 0.5f, h * 0.46f), w * 0.55f))
            val sx = w * (0.2f + 0.25f * ms / TOTAL)
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Nx.Violet.copy(alpha = 0.10f * light), Color.Transparent), Offset(sx - w * 0.25f, 0f), Offset(sx + w * 0.25f, h)))
            val motesA = win(ms, 150f, 900f) * dark
            for (m in motes) {
                val y = ((m.y - ms / 1000f * m.speed) % 1f + 1f) % 1f
                val c = if (m.ice) Nx.Ice else Color(0xFFA78BFA)
                drawCircle(c.copy(alpha = m.a * motesA), m.r * density, Offset(m.x * w, y * h))
            }
        }
        // Camera push on a full-screen layer, so the scaled emblem is never cut at its own bounds.
        Box(Modifier.fillMaxSize().graphicsLayer {
                val ms = t.value
                val push = win(ms, 2150f, TOTAL)
                scaleX = 1f + 0.55f * push * push; scaleY = scaleX
                alpha = 1f - win(ms, 2350f, TOTAL)
                // Per-draw alpha: no offscreen buffer, so the push-in is never clipped (and cheaper).
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(190.dp).graphicsLayer {
                val ms = t.value
                val rise = win(ms, 350f, 1250f)
                alpha = rise; translationY = (1f - rise) * 18.dp.toPx()
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                val s = 0.9f + 0.1f * rise; scaleX = s; scaleY = s
            }) {
                val ms = t.value
                nexoraEmblem(
                    glow = win(ms, 500f, 1300f) * (1f + 0.6f * win(ms, 2050f, 2400f)),
                    reveal = win(ms, 450f, 1350f),
                    sheen = if (ms in 1050f..1650f) (ms - 1050f) / 600f else -1f,
                    ring = win(ms, 650f, 1350f),
                    energy = if (ms in 600f..2300f) (ms - 600f) / 1100f else -1f,
                    spark = win(ms, 1250f, 1550f),
                )
            }
            Spacer(Modifier.height(26.dp))
            NexoraWordmark(
                40,
                Modifier.graphicsLayer {
                    val a = win(t.value, 1350f, 1900f)
                    alpha = a; translationY = (1f - a) * 14.dp.toPx()
                },
                shine = { val ms = t.value; if (ms in 1700f..2300f) (ms - 1700f) / 600f else -1f },
            )
        }
        }
    }
}
