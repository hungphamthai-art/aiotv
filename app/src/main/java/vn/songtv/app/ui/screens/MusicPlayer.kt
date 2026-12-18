package vn.songtv.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import vn.aio.core.data.Library
import vn.aio.core.data.Media
import vn.aio.core.designsystem.C
import vn.aio.core.designsystem.Loading
import vn.aio.core.designsystem.thumbFor
import vn.aio.core.designsystem.Pill
import vn.aio.core.model.LyricLine
import vn.aio.core.model.formatDuration
import vn.songtv.app.MainActivity
import vn.songtv.app.data.Prefs
import vn.songtv.app.player.AudioSpectrum
import vn.songtv.app.player.MusicTheme
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * NEXORA Now Playing. Left: the record (artwork sleeve with a vinyl disc that spins up and slows
 * down with play / pause), the title (marquee when it is too long), seek bar, the real-audio
 * spectrum and controls. Right: synced lyrics, the queue, or nothing (artwork mode).
 * Colours follow the artwork (MusicTheme) with a slow crossfade; the background is the blurred
 * artwork plus two slow light fields and drifting motes, pulsed by the measured bass.
 * All motion runs from one frame clock in the draw phase; "Mượt nhất" / settings turn it down.
 */
@UnstableApi
@Composable
fun NowPlayingScreen() {
    val ctx = LocalContext.current
    val item by PlayerManager.current.collectAsState()
    val playing by PlayerManager.isPlaying.collectAsState()
    val loading by PlayerManager.loading.collectAsState()
    val error by PlayerManager.error.collectAsState()
    val repeat by PlayerManager.repeat.collectAsState()
    val favs by Library.favorites.collectAsState()
    val auto by MusicTheme.current.collectAsState()
    val cur = item ?: run { Loading(); return }
    val fav = favs.any { it.key == cur.key }
    val art = cur.thumb ?: thumbFor(cur, true)

    // Theme: from artwork (or fixed / locked), crossfaded slowly.
    LaunchedEffect(art) { MusicTheme.update(ctx, art) }
    val target = remember(auto, Prefs.musicTheme, Prefs.musicLocked?.toList()) { MusicTheme.effective() }
    val accent by animateColorAsState(target.accent, tween(1200), label = "a")
    val second by animateColorAsState(target.second, tween(1200), label = "s")
    val base by animateColorAsState(target.base, tween(1200), label = "b")

    val lite = Prefs.perfMode >= 2
    val motion = !lite && Prefs.musicBgAnim
    val vis = Prefs.visualizer && !lite
    DisposableEffect(vis) { if (vis) AudioSpectrum.acquire(); onDispose { if (vis) AudioSpectrum.release() } }
    DisposableEffect(Unit) { MainActivity.current?.keepScreenOn(true); onDispose { MainActivity.current?.keepScreenOn(false) } }

    // One frame clock for vinyl, background, spectrum.
    var clock by remember { mutableLongStateOf(0L) }
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L; var speed = 0f
        while (true) withFrameNanos { t ->
            val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.1f); last = t
            // Spins up / slows down like a turntable (~1.5 s), 33⅓ rpm = 200°/s.
            val goal = if (PlayerManager.exo.isPlaying && Prefs.vinyl && !lite) 200f else 0f
            speed += (goal - speed) * (dt * 1.6f).coerceAtMost(1f)
            angle = (angle + speed * dt) % 360f
            AudioSpectrum.frame(t, PlayerManager.exo.isPlaying)
            clock = t
        }
    }

    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    LaunchedEffect(cur.key) {
        while (true) {
            pos = PlayerManager.exo.currentPosition
            dur = PlayerManager.exo.duration.takeIf { it > 0 } ?: (cur.duration * 1000)
            delay(200)
        }
    }
    var lyrics by remember(cur.key) { mutableStateOf<List<LyricLine>?>(null) }
    var lyricsLoading by remember(cur.key) { mutableStateOf(true) }
    LaunchedEffect(cur.key) {
        lyricsLoading = true
        lyrics = if (Prefs.lyricsOn) runCatching { Media.lyrics(cur) }.getOrNull() else null
        lyricsLoading = false
        // Fetch the next song's lyrics ahead, so they show at once when it starts.
        if (Prefs.lyricsOn) PlayerManager.queue.value.getOrNull(PlayerManager.index.value + 1)?.let { n ->
            kotlinx.coroutines.delay(3000); runCatching { Media.lyrics(n) }
        }
    }
    var side by remember { mutableStateOf(Prefs.musicScreen) }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { playFocus.requestFocus() } }

    Box(Modifier.fillMaxSize().background(base)) {
        // Background: blurred artwork + light fields + motes (bass-reactive when real audio is measured).
        AsyncImage(art, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(if (android.os.Build.VERSION.SDK_INT >= 31) 0.38f else 0.12f)
                .then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(70.dp) else Modifier))
        val motes = remember { val r = Random(3); List(34) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.6f + r.nextFloat() * 1.8f, 0.01f + r.nextFloat() * 0.03f, r.nextFloat() * 6.28f) } }
        Canvas(Modifier.fillMaxSize()) {
            val t = clock / 1e9f
            val w = size.width; val h = size.height
            val bass = AudioSpectrum.bass
            val drift = if (motion) t else 0f
            val c1 = Offset(w * (0.28f + 0.06f * sin(drift * 0.11f)), h * (0.45f + 0.08f * cos(drift * 0.09f)))
            val c2 = Offset(w * (0.78f + 0.05f * cos(drift * 0.07f)), h * (0.30f + 0.10f * sin(drift * 0.13f)))
            val r1 = w * (0.42f + 0.06f * bass)
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.32f + 0.25f * bass), Color.Transparent), c1, r1), r1, c1)
            drawCircle(Brush.radialGradient(listOf(second.copy(alpha = 0.22f), Color.Transparent), c2, w * 0.38f), w * 0.38f, c2)
            drawRect(Brush.horizontalGradient(listOf(base.copy(alpha = 0.55f), base.copy(alpha = 0.25f), base.copy(alpha = 0.75f))))
            if (motion) for (m in motes) {
                val y = ((m[1] - t * m[3]) % 1f + 1f) % 1f
                val x = m[0] * w + sin(t * 0.6f + m[4]) * 8.dp.toPx()
                drawCircle(if (m[2] > 1.8f) second else accent, m[2] * density * (1f + bass * 0.6f), Offset(x, y * h), alpha = 0.35f)
            }
        }

        Row(Modifier.fillMaxSize().padding(horizontal = 52.dp, vertical = 30.dp), verticalAlignment = Alignment.CenterVertically) {
            val artMode = side == "art"
            Column(Modifier.width(if (artMode) 860.dp else 410.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center,
                horizontalAlignment = if (artMode) Alignment.CenterHorizontally else Alignment.Start) {
                Record(art, accent, { angle }, if (artMode) 230.dp else 196.dp, Prefs.vinyl && !lite)
                Spacer(Modifier.height(16.dp))
                vn.aio.core.designsystem.PingPongText(cur.title, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), Modifier.width(if (artMode) 520.dp else 400.dp), color = Color.White)
                Text(cur.author, style = MaterialTheme.typography.titleMedium, color = C.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                SeekBar(pos, dur, accent, Modifier.width(if (artMode) 520.dp else 390.dp))
                if (vis) Spectrum(accent, second, { clock }, Modifier.width(if (artMode) 520.dp else 390.dp).padding(top = 6.dp))
                Spacer(Modifier.height(10.dp))
                // Big-cover mode: everything on one row, so the buttons (and the way back to lyrics /
                // queue) always stay on screen.
                @Composable fun secondary() {
                    MusicButton(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Thích", accent, { Library.toggleFavorite(cur) }, size = 44.dp, active = fav)
                    MusicButton(Icons.Rounded.Lyrics, "Lời", accent, { side = "lyrics"; Prefs.musicScreen = "lyrics" }, size = 44.dp, active = side == "lyrics")
                    MusicButton(Icons.AutoMirrored.Rounded.QueueMusic, "Hàng chờ", accent, { side = "queue"; Prefs.musicScreen = "queue" }, size = 44.dp, active = side == "queue")
                    MusicButton(Icons.Rounded.Album, "Ảnh bìa", accent, { side = if (side == "art") "lyrics" else "art"; Prefs.musicScreen = side }, size = 44.dp, active = side == "art")
                    MusicButton(Icons.Rounded.Videocam, "Xem video", accent, { PlayerManager.setAudioOnly(false); Nav.go(Screen.Video) }, size = 44.dp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MusicButton(Icons.Rounded.Shuffle, "Trộn", accent, { PlayerManager.shuffleQueue(); Nav.toast.value = "Đã trộn hàng chờ" })
                    MusicButton(Icons.Rounded.SkipPrevious, "Bài trước", accent, { PlayerManager.previous() }, size = 52.dp)
                    MusicButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Tạm dừng" else "Phát", accent,
                        { PlayerManager.togglePlay() }, Modifier.focusRequester(playFocus), size = 66.dp, primary = true)
                    MusicButton(Icons.Rounded.SkipNext, "Bài sau", accent, { PlayerManager.next() }, size = 52.dp)
                    MusicButton(if (repeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Lặp", accent, { PlayerManager.cycleRepeat() }, active = repeat > 0)
                    if (artMode) { Spacer(Modifier.width(18.dp)); secondary() }
                }
                if (!artMode) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { secondary() }
                }
                if (loading || error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error ?: "Đang tải…", style = MaterialTheme.typography.bodySmall, color = if (error != null) C.Live else C.Text2, maxLines = 2)
                }
            }
            if (!artMode) {
                Spacer(Modifier.width(36.dp))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(side, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) }, label = "side") { s ->
                        if (s == "queue") MusicQueue(accent) else MusicLyrics(lyrics, lyricsLoading, pos, accent)
                    }
                }
            }
        }
    }
}

/** Artwork sleeve with a record sliding out of it; the record spins ([angle] read in draw only). */
@Composable
private fun Record(art: String?, accent: Color, angle: () -> Float, size: androidx.compose.ui.unit.Dp, vinyl: Boolean) {
    Box(Modifier.width(if (vinyl) size * 1.42f else size).height(size)) {
        if (vinyl) Box(Modifier.size(size * 0.96f).offset(x = size * 0.44f, y = size * 0.02f).graphicsLayer { rotationZ = angle() }) {
            Canvas(Modifier.fillMaxSize()) {
                val r = this.size.minDimension / 2; val c = center
                drawCircle(Brush.radialGradient(listOf(Color(0xFF1A1A1E), Color(0xFF08080A)), c, r), r, c)
                var g = r * 0.97f
                while (g > r * 0.36f) { drawCircle(Color.White.copy(alpha = 0.045f), g, c, style = Stroke(0.7f * density)); g -= 2.6f * density }
                drawCircle(accent.copy(alpha = 0.9f), r * 0.34f, c)
            }
            // Label = the artwork, turning with the record.
            AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.align(Alignment.Center).size(size * 0.96f * 0.6f).clip(CircleShape))
            Box(Modifier.align(Alignment.Center).size(size * 0.06f).background(Color(0xFF08080A), CircleShape))
        }
        // Fixed light on the record (does not turn): the sheen of a real turntable.
        if (vinyl) Canvas(Modifier.size(size * 0.96f).offset(x = size * 0.44f, y = size * 0.02f)) {
            val r = this.size.minDimension / 2
            drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.07f), Color.Transparent), center),
                0f, 360f, true, alpha = 1f)
            drawCircle(accent.copy(alpha = 0.18f), r, center, style = Stroke(1.5f * density))
        }
        AsyncImage(art, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(Color.Black))
    }
}

/** Title that scrolls only when it does not fit, with soft fades at both edges. */
@Composable
private fun MarqueeText(text: String, style: TextStyle, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val measurer = rememberTextMeasurer()
        val maxPx = with(LocalDensity.current) { maxWidth.toPx() }
        val overflow = remember(text, style, maxPx) { measurer.measure(text, style, maxLines = 1).size.width > maxPx }
        if (!overflow) Text(text, style = style, maxLines = 1)
        else Text(
            text, style = style, maxLines = 1,
            modifier = Modifier.fillMaxWidth()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val f = 24.dp.toPx() / size.width
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, f to Color.Black, 1f - f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }
                // Stable key: recomposition does not restart it; same text keeps its position.
                .basicMarquee(iterations = Int.MAX_VALUE, animationMode = MarqueeAnimationMode.Immediately, initialDelayMillis = 1500, repeatDelayMillis = 2000, velocity = 36.dp),
        )
    }
}

/** Seek bar: focus it and press ◄ / ► to seek 10 s; it thickens and shows a knob while focused. */
@UnstableApi
@Composable
private fun SeekBar(pos: Long, dur: Long, accent: Color, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val f = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val thick by animateFloatAsState(if (focused) 8f else 4f, tween(160), label = "t")
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().height(22.dp).onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionLeft -> { PlayerManager.exo.seekBack(); true }
                        Key.DirectionRight -> { PlayerManager.exo.seekForward(); true }
                        else -> false
                    }
                }.focusable(),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val h = thick * density; val y = size.height / 2
                drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
                drawRoundRect(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.8f), accent)), Offset(0f, y - h / 2), Size(size.width * f, h), CornerRadius(h / 2))
                if (focused) {
                    drawCircle(accent.copy(alpha = 0.35f), 12 * density, Offset(size.width * f, y))
                    drawCircle(Color.White, 6.5f * density, Offset(size.width * f, y))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration(pos / 1000).ifEmpty { "0:00" }, style = MaterialTheme.typography.labelSmall, color = C.Text2)
            Spacer(Modifier.weight(1f))

            Spacer(Modifier.weight(1f))
            Text(formatDuration(dur / 1000), style = MaterialTheme.typography.labelSmall, color = C.Text2)
        }
    }
}

/**
 * Bars from the measured spectrum (AudioSpectrum, synced to what is heard and eased every frame),
 * with a faint reflection. Flat when no real audio is measured.
 */
@UnstableApi
@Composable
private fun Spectrum(accent: Color, second: Color, clock: () -> Long, modifier: Modifier) {
    Canvas(modifier.height(40.dp)) {
        clock() // redraw every frame
        val n = AudioSpectrum.BANDS; val gap = 3 * density
        val bw = (size.width - gap * (n - 1)) / n
        val floor = size.height * 0.72f            // bars above, reflection below
        val barH = floor
        val brush = Brush.verticalGradient(listOf(second, accent), 0f, floor)
        val refl = Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent), floor, size.height)
        for (i in 0 until n) {
            val v = AudioSpectrum.bands[i].coerceIn(0f, 1f)
            val h = (barH * v).coerceAtLeast(2 * density)
            val x = i * (bw + gap)
            drawRoundRect(brush, Offset(x, floor - h), Size(bw, h), CornerRadius(bw / 2), alpha = 0.6f + 0.4f * v)
            drawRoundRect(refl, Offset(x, floor + 1.5f * density), Size(bw, (h * 0.35f).coerceAtMost(size.height - floor)), CornerRadius(bw / 2))
        }
    }
}

@Composable
private fun MusicButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, accent: Color, onClick: () -> Unit,
    modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 46.dp, primary: Boolean = false, active: Boolean = false,
) {
    Surface(
        onClick = onClick, modifier = modifier.size(size),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) accent else if (active) accent.copy(alpha = 0.28f) else Color(0x1FFFFFFF),
            contentColor = if (primary) Color.Black else if (active) accent else Color.White,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
            pressedContainerColor = accent, pressedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f, pressedScale = 0.92f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = androidx.tv.material3.Glow(accent.copy(alpha = 0.6f), 14.dp)),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(size * 0.46f)) }
    }
}

/** Lyrics: the sung line bright and larger, neighbours fading with distance, smooth auto-scroll. */
@Composable
private fun MusicLyrics(lines: List<LyricLine>?, loading: Boolean, posMs: Long, accent: Color) {
    when {
        loading -> Loading()
        lines.isNullOrEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Chưa có lời cho bài này", style = MaterialTheme.typography.titleLarge, color = C.Text3)
        }
        else -> {
            val synced = lines.first().timeMs >= 0
            val current = if (synced) lines.indexOfLast { it.timeMs <= posMs + 250 }.coerceAtLeast(0) else -1
            val state = rememberLazyListState()
            LaunchedEffect(current) { if (current >= 0 && Prefs.lyricsAutoScroll) state.animateScrollToItem((current - 2).coerceAtLeast(0)) }
            LazyColumn(state = state, userScrollEnabled = !Prefs.lyricsAutoScroll || !synced, contentPadding = PaddingValues(top = 110.dp, bottom = 260.dp)) {
                itemsIndexed(lines) { i, l ->
                    val d = if (synced) kotlin.math.abs(i - current) else 0
                    val active = synced && i == current
                    val a by animateFloatAsState(when { !synced -> 0.9f; active -> 1f; d == 1 -> 0.55f; d == 2 -> 0.38f; else -> 0.24f }, tween(380), label = "la")
                    val sc by animateFloatAsState(if (active) 1.06f else 1f, tween(380), label = "ls")
                    Text(
                        l.text.ifBlank { "♪" },
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp),
                        color = if (active) Color.White else C.Text,
                        modifier = Modifier.padding(vertical = 8.dp).graphicsLayer { alpha = a; scaleX = sc; scaleY = sc; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
                            .then(if (active) Modifier.drawWithContent { drawRect(accent, Offset(-14.dp.toPx(), 4.dp.toPx()), Size(4.dp.toPx(), size.height - 8.dp.toPx())); drawContent() } else Modifier),
                    )
                }
            }
        }
    }
}

/** Queue: OK plays it; long-press opens Phát tiếp theo / Lên / Xuống / Xoá for that song. */
@UnstableApi
@Composable
private fun MusicQueue(accent: Color) {
    val q by PlayerManager.queue.collectAsState()
    val idx by PlayerManager.index.collectAsState()
    var actionsFor by remember { mutableIntStateOf(-1) }
    val state = rememberLazyListState()
    LaunchedEffect(Unit) { state.scrollToItem((idx - 1).coerceAtLeast(0)) }
    androidx.activity.compose.BackHandler(actionsFor >= 0) { actionsFor = -1 }
    Column {
        Text("Hàng chờ · ${q.size} bài", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = C.Text, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp))
        Text("OK để phát · giữ OK để sắp xếp / xoá", style = MaterialTheme.typography.labelMedium, color = C.Text3, modifier = Modifier.padding(start = 12.dp, bottom = 10.dp))
        if (q.size <= idx + 1) Text("Đang tìm bài tiếp theo từ radio YouTube Music…", style = MaterialTheme.typography.bodyMedium, color = C.Text2, modifier = Modifier.padding(start = 12.dp, bottom = 10.dp))
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = 80.dp)) {
            itemsIndexed(q, key = { i, it -> "${it.key}#$i" }) { i, it ->
                Column {
                    Surface(
                        onClick = { actionsFor = -1; PlayerManager.skipTo(i) }, onLongClick = { actionsFor = if (actionsFor == i) -1 else i },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                        colors = ClickableSurfaceDefaults.colors(containerColor = if (i == idx) accent.copy(alpha = 0.18f) else Color.Transparent, focusedContainerColor = Color(0x33FFFFFF)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(it.thumb ?: thumbFor(it), null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(it.title, style = MaterialTheme.typography.titleSmall, color = if (i == idx) accent else C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(it.author, style = MaterialTheme.typography.labelMedium, color = C.Text3, maxLines = 1)
                            }
                            if (i == idx) Text("Đang phát", style = MaterialTheme.typography.labelMedium, color = accent)
                        }
                    }
                    if (actionsFor == i) Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (i != idx) Pill("Phát tiếp theo", { PlayerManager.playNextFromQueue(i); actionsFor = -1 })
                        if (i > 0) Pill("▲ Lên", { PlayerManager.moveInQueue(i, -1); actionsFor = i - 1 })
                        if (i < q.lastIndex) Pill("▼ Xuống", { PlayerManager.moveInQueue(i, 1); actionsFor = i + 1 })
                        if (i != idx) Pill("Xoá", { PlayerManager.removeFromQueue(i); actionsFor = -1 })
                    }
                }
            }
        }
    }
}
