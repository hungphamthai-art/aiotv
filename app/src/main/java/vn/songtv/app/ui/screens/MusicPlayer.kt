package vn.songtv.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import vn.aio.core.model.Item
import vn.aio.core.model.LyricLine
import vn.aio.core.model.formatDuration
import vn.songtv.app.MainActivity
import vn.songtv.app.data.Prefs
import vn.songtv.app.music.AlbumStory
import vn.songtv.app.music.AmbientBackdrop
import vn.songtv.app.music.AmbientClock
import vn.songtv.app.music.ArtworkAnalyzer
import vn.songtv.app.music.Fx
import vn.songtv.app.music.LyricsStage
import vn.songtv.app.music.MusicMood
import vn.songtv.app.music.QueuePanel
import vn.songtv.app.music.SceneLibrary
import vn.songtv.app.music.SettingsCenter
import vn.songtv.app.music.VinylRecord
import vn.songtv.app.music.Visualizer
import vn.songtv.app.music.layoutName
import vn.songtv.app.music.modeName
import vn.songtv.app.music.vinylDegPerSec
import vn.songtv.app.player.AudioSpectrum
import vn.songtv.app.player.MusicTheme
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen

/**
 * NEXORA Now Playing — a cinematic listening space.
 *
 * Layers, back to front: the GPU ambient scene chosen for the song (mood from title / artist /
 * artwork labels / measured tempo, or the viewer's pick), artwork light, particles; then the
 * layout (record, title, lyrics, visualizer); then the controls, which hide after a few seconds
 * of playing (any key brings them back); panels (settings, scenes, info, queue) on top.
 *
 * Remote, with the controls hidden: OK shows them, hold OK opens the settings, ◄/► seek 10 s,
 * ▲/▼ show the controls. Back closes a panel first, then leaves. After some minutes without a
 * key the ambient screensaver (clock + small artwork) takes over; any key returns.
 *
 * All motion runs off one frame clock read only while drawing, so the layout itself is not
 * recomposed every frame; the scene renders on its own thread.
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
    val sleepAt by PlayerManager.sleepAt.collectAsState()
    val cur = item ?: run { Loading(); return }
    val fav = favs.any { it.key == cur.key }
    val art = cur.thumb ?: thumbFor(cur, true)

    // Colours from the artwork, crossfaded slowly.
    LaunchedEffect(art) { MusicTheme.update(ctx, art) }
    val target = remember(auto, Prefs.musicTheme, Prefs.musicLocked?.toList()) { MusicTheme.effective() }
    val accent by animateColorAsState(target.accent, tween(1400), label = "a")
    val second by animateColorAsState(target.second, tween(1400), label = "s")
    val base by animateColorAsState(target.base, tween(1400), label = "b")

    val lite = Prefs.perfMode >= 2
    DisposableEffect(Unit) { AudioSpectrum.acquire(); onDispose { AudioSpectrum.release() } }
    DisposableEffect(Unit) { MainActivity.current?.keepScreenOn(true); onDispose { MainActivity.current?.keepScreenOn(false) } }

    // One frame clock (read only in draw blocks) and the record's angle: it spins up and slows
    // down like a turntable.
    var clock by remember { mutableLongStateOf(0L) }
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L; var speed = 0f
        while (true) withFrameNanos { t ->
            val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.1f); last = t
            val goal = if (PlayerManager.exo.isPlaying && Prefs.vinyl) vinylDegPerSec() else 0f
            speed += (goal - speed) * (dt * 1.4f).coerceAtMost(1f)
            angle = (angle + speed * dt) % 360f
            AudioSpectrum.frame(t, PlayerManager.exo.isPlaying)
            vn.songtv.app.music.MusicPerf.onFrame(dt, t)
            clock = t
        }
    }
    val clockFn = { clock }

    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    LaunchedEffect(cur.key) {
        AudioSpectrum.resetTempo()
        vn.songtv.app.music.LyricsTiming.loadOffset(cur.key)
        while (true) {
            pos = PlayerManager.exo.currentPosition
            dur = PlayerManager.exo.duration.takeIf { it > 0 } ?: (cur.duration * 1000)
            delay(250)
        }
    }
    var lyrics by remember(cur.key) { mutableStateOf<List<LyricLine>?>(null) }
    var lyricsLoading by remember(cur.key) { mutableStateOf(true) }
    LaunchedEffect(cur.key) {
        lyricsLoading = true
        lyrics = lyricsForTest?.invoke(cur) ?: if (Prefs.lyricsOn) runCatching { Media.lyrics(cur) }.getOrNull() else null
        lyricsLoading = false
        if (Prefs.lyricsOn) PlayerManager.queue.value.getOrNull(PlayerManager.index.value + 1)?.let { n -> delay(3000); runCatching { Media.lyrics(n) } }
    }
    // What the artwork shows (on-device), then the song's mood and scene.
    var labels by remember(art) { mutableStateOf<List<Pair<String, Float>>>(emptyList()) }
    LaunchedEffect(art) { labels = ArtworkAnalyzer.labels(ctx, art) }
    val reading = remember(cur.key, labels, Prefs.sceneMode, Prefs.chillMode, Prefs.sceneFavs, Prefs.moodOverrides, auto) {
        MusicMood.read(cur, labels, AudioSpectrum.bpm)
    }
    var previewScene by remember { mutableStateOf<String?>(null) }
    // Sleep: the last five minutes dim the screen and slow everything down.
    var dim by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(sleepAt) {
        while (sleepAt != null) {
            val left = (sleepAt!! - System.currentTimeMillis()).coerceAtLeast(0)
            dim = if (left < 300_000) 0.35f + 0.65f * left / 300_000f else 1f
            delay(1000)
        }
        dim = 1f
    }
    val sceneId = previewScene ?: if (dim < 0.7f) "galaxy" else if (vn.songtv.app.music.MusicPerf.oled) "oled" else reading.sceneId

    // ---- screen state ----
    val layout = Prefs.npLayout
    var controls by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<String?>(panelForTest) }
    var saver by remember { mutableStateOf(false) }
    var lastInput by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var seekHint by remember { mutableLongStateOf(0L) }
    val playFocus = remember { FocusRequester() }
    val stage = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { playFocus.requestFocus() } }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            val idle = System.currentTimeMillis() - lastInput
            if (controls && panel == null && PlayerManager.exo.isPlaying && idle > 7000) { controls = false; runCatching { stage.requestFocus() } }
            if (!saver && panel == null && Prefs.screensaverMin > 0 && idle > Prefs.screensaverMin * 60_000L) { saver = true; controls = false; runCatching { stage.requestFocus() } }
        }
    }
    LaunchedEffect(controls) { if (controls) { delay(60); runCatching { playFocus.requestFocus() } } }
    // Back, step by step: close a panel → hide the controls → (nothing open) leave the screen.
    // The music keeps playing in every case.
    androidx.activity.compose.BackHandler(panel != null) { panel = null; previewScene = null; controls = true }
    androidx.activity.compose.BackHandler(panel == null && controls) { controls = false; runCatching { stage.requestFocus() } }
    var okDown by remember { mutableStateOf(false) }
    var longFired by remember { mutableStateOf(false) }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { e ->
                lastInput = System.currentTimeMillis()
                if (saver) { if (e.type == KeyEventType.KeyUp) { saver = false; controls = true }; return@onPreviewKeyEvent true }
                if (controls || panel != null) return@onPreviewKeyEvent false
                val center = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                when {
                    center && e.type == KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.repeatCount == 0) { okDown = true; longFired = false }
                        else if (!longFired && e.nativeKeyEvent.repeatCount >= 1) { longFired = true; panel = "settings" }
                        true
                    }
                    center && e.type == KeyEventType.KeyUp -> { if (okDown && !longFired) controls = true; okDown = false; true }
                    e.type != KeyEventType.KeyDown -> false
                    e.key == Key.DirectionLeft -> { PlayerManager.exo.seekBack(); seekHint = System.currentTimeMillis(); true }
                    e.key == Key.DirectionRight -> { PlayerManager.exo.seekForward(); seekHint = System.currentTimeMillis(); true }
                    e.key == Key.DirectionUp || e.key == Key.DirectionDown -> { controls = true; true }
                    else -> false
                }
            },
    ) {
        AmbientBackdrop(sceneId, art, accent, second, base, clockFn, if (saver) 0.75f * dim else dim, lite)
        if (Fx.vis == "glow") Visualizer("glow", accent, second, clockFn, Modifier.fillMaxSize())
        // Focus sink while the controls are hidden.
        Box(Modifier.size(1.dp).focusRequester(stage).focusable())

        if (saver) { Screensaver(cur, art, accent); return@Box }

        val bottomPad by animateDpAsState(if (controls) 132.dp else 28.dp, tween(400), label = "bp")
        val center = layout == "center"
        // Under the record there is room for two lines; with the controls up, one.
        val effMode = Prefs.lyricsMode.let { m -> if (center && m != "none") (if (controls) "minimal" else if (m == "karaoke" || m == "full") "cinematic" else m) else m }
        val vinylSize = when (Prefs.vinylSize) { 0 -> 0.8f; 2 -> 1.15f; else -> 1f }
        val ring = Fx.vis == "ring"
        @Composable fun strip(w: Dp) { if (Fx.vis != "ring" && Fx.vis != "glow" && Fx.vis != "off") Visualizer(Fx.vis, accent, second, clockFn, Modifier.width(w).height(54.dp)) }
        @Composable fun record(s: Dp) {
            if (Prefs.vinyl) VinylRecord(art, accent, second, s * vinylSize, { angle }, clockFn, playing, ring)
            else Cover(art, accent, s * vinylSize)
        }

        // Browsing scenes: the layout steps aside so the scene itself can be seen.
        val layoutAlpha by animateFloatAsState(if (panel == "scenes") 0f else 1f, tween(350), label = "la")
        AnimatedContent(layout, Modifier.graphicsLayer { alpha = layoutAlpha }, transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(300)) }, label = "layout") { lay ->
            when (lay) {
                "split" -> Row(Modifier.fillMaxSize().padding(start = 44.dp, end = 36.dp, top = 24.dp, bottom = bottomPad), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(380.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        record(230.dp)
                        Spacer(Modifier.height(6.dp))
                        TitleBlock(cur, reading, accent, true, 360.dp)
                        strip(320.dp)
                    }
                    Spacer(Modifier.width(30.dp))
                    LyricsStage(lyrics, lyricsLoading, Prefs.lyricsMode, accent, reading.mood, reading.genre, false, clockFn, Modifier.weight(1f).fillMaxHeight())
                }
                "floating" -> Box(Modifier.fillMaxSize().padding(bottom = bottomPad)) {
                    Row(Modifier.align(Alignment.TopStart).padding(start = 44.dp, top = 30.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
                        Column(Modifier.padding(start = 14.dp)) { TitleBlock(cur, reading, accent, false, 420.dp, small = true) }
                    }
                    if (Prefs.ambientClock) AmbientClock(Modifier.align(Alignment.TopEnd).padding(end = 44.dp, top = 26.dp), big = false)
                    LyricsStage(lyrics, lyricsLoading, if (Prefs.lyricsMode == "full") "karaoke" else Prefs.lyricsMode, accent, reading.mood, reading.genre, true, clockFn,
                        Modifier.fillMaxSize().padding(horizontal = 90.dp, vertical = 90.dp), big = true, scale = 1.12f)
                    Box(Modifier.align(Alignment.BottomCenter)) { strip(520.dp) }
                }
                "gallery" -> Row(Modifier.fillMaxSize().padding(start = 60.dp, end = 48.dp, top = 24.dp, bottom = bottomPad), verticalAlignment = Alignment.CenterVertically) {
                    GalleryArt(art, accent, clockFn)
                    Spacer(Modifier.width(44.dp))
                    Column(Modifier.weight(1f)) {
                        TitleBlock(cur, reading, accent, false, 460.dp)
                        Spacer(Modifier.height(10.dp))
                        strip(420.dp)
                        LyricsStage(lyrics, lyricsLoading, if (Prefs.lyricsMode == "none") "none" else "minimal", accent, reading.mood, reading.genre, false, clockFn,
                            Modifier.fillMaxWidth().height(110.dp), scale = 1.1f)
                    }
                }
                "artwork" -> Box(Modifier.fillMaxSize()) {
                    // Full-screen artwork: cropped to fill (never stretched), darkened at the bottom for the text.
                    androidx.compose.animation.Crossfade(art, animationSpec = tween(900), label = "fs") { a ->
                        AsyncImage(a, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                            .graphicsLayer { val t = clock / 1e9f; val k = if (Prefs.parallax) 1.04f + 0.02f * kotlin.math.sin(t * 0.05f) else 1f; scaleX = k; scaleY = k })
                    }
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xE6000000))))
                    Column(Modifier.align(Alignment.BottomStart).padding(start = 56.dp, bottom = bottomPad + 8.dp)) {
                        if (Prefs.lyricsMode != "none") LyricsStage(lyrics, lyricsLoading, "minimal", accent, reading.mood, reading.genre, false, clockFn,
                            Modifier.width(820.dp).height(70.dp), scale = 1.05f)
                        TitleBlock(cur, reading, accent, false, 640.dp)
                    }
                }
                "ambient" -> Box(Modifier.fillMaxSize().padding(bottom = bottomPad)) {
                    if (Prefs.ambientClock) AmbientClock(Modifier.align(Alignment.TopEnd).padding(end = 52.dp, top = 34.dp), big = false)
                    Row(Modifier.align(Alignment.BottomStart).padding(start = 52.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
                        Column(Modifier.padding(start = 12.dp)) { TitleBlock(cur, reading, accent, false, 420.dp, small = true) }
                    }
                    if (Prefs.lyricsMode != "none") LyricsStage(lyrics, lyricsLoading, "minimal", accent, reading.mood, reading.genre, true, clockFn,
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp).padding(horizontal = 160.dp, vertical = 8.dp).offset(y = (-70).dp))
                }
                else -> Column(Modifier.fillMaxSize().padding(top = 18.dp, bottom = bottomPad), horizontalAlignment = Alignment.CenterHorizontally) {
                    record(205.dp)
                    TitleBlock(cur, reading, accent, true, 620.dp)
                    strip(440.dp)
                    LyricsStage(lyrics, lyricsLoading, effMode, accent, reading.mood, reading.genre, true, clockFn,
                        Modifier.fillMaxWidth(0.84f).weight(1f), scale = 0.72f)
                }
            }
        }

        // Seek hint while the controls are hidden.
        val showSeek = !controls && System.currentTimeMillis() - seekHint < 1500
        LaunchedEffect(seekHint) { if (seekHint > 0) delay(1600) }
        if (showSeek) Text("${formatDuration(PlayerManager.exo.currentPosition / 1000).ifEmpty { "0:00" }} / ${formatDuration(dur / 1000)}",
            style = MaterialTheme.typography.titleMedium, color = Color.White,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).background(Color(0x99000000), RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 6.dp))

        AnimatedVisibility(controls && panel == null, Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(300)) + slideInVertically(tween(400)) { it / 2 }, exit = fadeOut(tween(400)) + slideOutVertically(tween(450)) { it / 2 }) {
            Controls(cur, playing, fav, repeat, accent, pos, dur, loading, error, sleepAt, playFocus, onPanel = { panel = it })
        }

        AnimatedVisibility(panel != null, enter = fadeIn(tween(250)) + slideInHorizontally(tween(320)) { it / 6 }, exit = fadeOut(tween(200)) + slideOutHorizontally(tween(250)) { it / 6 }) {
            when (panel) {
                "settings" -> SettingsCenter(openScenes = { panel = "scenes" })
                "scenes" -> SceneLibrary(if (Prefs.sceneMode == "auto" || Prefs.sceneMode == "random") Prefs.sceneMode else Prefs.sceneMode, { previewScene = it }, { panel = null; previewScene = null; controls = true })
                "story" -> AlbumStory(cur, reading, labels)
                "queue" -> QueuePanel(accent)
                "sync" -> vn.songtv.app.music.LyricsSync(cur, lyrics, accent, reading.mood, reading.genre, clockFn)
                else -> {}
            }
        }
    }
}

/** Screenshot tests only: open this panel at start. */
internal var panelForTest: String? = null

/** Screenshot tests only: lyrics without the network. */
internal var lyricsForTest: ((Item) -> List<LyricLine>?)? = null

/** Title (fades + slides in on a new song), artist, and a small line of what is really known. */
@UnstableApi
@Composable
private fun TitleBlock(cur: Item, reading: MusicMood.Reading, accent: Color, centered: Boolean, width: Dp, small: Boolean = false) {
    AnimatedContent(cur.key, transitionSpec = {
        (fadeIn(tween(600, 150)) + slideInVertically(tween(600, 150)) { it / 3 }) togetherWith (fadeOut(tween(300)) + slideOutVertically(tween(300)) { -it / 4 })
    }, label = "title") { _ ->
        Column(Modifier.width(width), horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
            val fam = when (reading.genre) { vn.songtv.app.music.Genre.JAZZ, vn.songtv.app.music.Genre.BALLAD -> FontFamily.Serif; else -> FontFamily.SansSerif }
            val wt = when (reading.mood) { vn.songtv.app.music.Mood.ENERGETIC, vn.songtv.app.music.Mood.DARK -> FontWeight.Bold; vn.songtv.app.music.Mood.CHILL, vn.songtv.app.music.Mood.DREAMY, vn.songtv.app.music.Mood.PEACEFUL -> FontWeight.Medium; else -> FontWeight.SemiBold }
            val title = TextStyle(fontFamily = fam, fontWeight = wt, fontSize = if (small) 19.sp else 28.sp, color = Color(0xFFFFFBF4),
                shadow = Shadow(accent.copy(alpha = 0.55f), Offset(0f, 0f), 22f), textAlign = if (centered) TextAlign.Center else TextAlign.Start)
            Box(Modifier.fillMaxWidth(), contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
                vn.aio.core.designsystem.PingPongText(cur.title, title, Modifier, color = Color(0xFFFFFBF4))
            }
            Text(cur.author, style = TextStyle(fontSize = if (small) 14.sp else 17.sp, fontWeight = FontWeight.Normal), color = Color.White.copy(alpha = 0.72f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!small) {
                // Real audio facts only (codec, bitrate, rate), then genre and length. No platform name.
                var tech by remember { mutableStateOf("AUDIO") }
                LaunchedEffect(cur.key) { repeat(20) { tech = vn.songtv.app.music.audioTechLine(); delay(1500) } }
                val meta = listOfNotNull(
                    if (Prefs.showTech) tech else null,
                    (cur.genres?.split(",")?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: reading.genre?.vi),
                    cur.year,
                    if (cur.duration > 0) formatDuration(cur.duration) else null,
                ).joinToString("  ·  ")
                Text(meta.uppercase(), style = TextStyle(fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.padding(top = 4.dp), maxLines = 1)
            }
        }
    }
}

/** Plain artwork when the record is turned off. */
@Composable
private fun Cover(art: String?, accent: Color, size: Dp) {
    Box(Modifier.size(size * 1.1f), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).background(Brush.radialGradient(listOf(accent.copy(alpha = 0.45f), Color.Transparent)), CircleShape))
        androidx.compose.animation.Crossfade(art, animationSpec = tween(700), label = "cover") { a ->
            AsyncImage(a, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(RoundedCornerShape(16.dp)))
        }
    }
}

/** Album Gallery: big artwork with a halo that breathes with the bass and a soft reflection. */
@UnstableApi
@Composable
private fun GalleryArt(art: String?, accent: Color, clock: () -> Long) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(360.dp)) {
                clock()
                val b = AudioSpectrum.bass
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f + 0.3f * b), Color.Transparent)), size.minDimension / 2)
            }
            androidx.compose.animation.Crossfade(art, animationSpec = tween(700), label = "gal") { a ->
                AsyncImage(a, null, contentScale = ContentScale.Crop, modifier = Modifier.size(290.dp).clip(RoundedCornerShape(18.dp)))
            }
        }
        // Reflection: the cover mirrored, fading out downwards.
        Box(Modifier.padding(top = 6.dp).size(290.dp, 80.dp).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.32f), Color.Transparent)), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            }) {
            AsyncImage(art, null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(290.dp).clip(RoundedCornerShape(18.dp)).graphicsLayer { scaleY = -1f })
        }
    }
}

@UnstableApi
@Composable
private fun Screensaver(cur: Item, art: String?, accent: Color) {
    Box(Modifier.fillMaxSize()) {
        AmbientClock(Modifier.align(Alignment.CenterStart).padding(start = 70.dp), big = true)
        Row(Modifier.align(Alignment.BottomStart).padding(start = 70.dp, bottom = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
            Column(Modifier.padding(start = 14.dp)) {
                Text(cur.title, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.85f), maxLines = 1)
                Text(cur.author, style = TextStyle(fontSize = 14.sp), color = accent.copy(alpha = 0.8f), maxLines = 1)
            }
        }
    }
}

@UnstableApi
@Composable
private fun Controls(
    cur: Item, playing: Boolean, fav: Boolean, repeat: Int, accent: Color, pos: Long, dur: Long, loading: Boolean, error: String?,
    sleepAt: Long?, playFocus: FocusRequester, onPanel: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000), Color(0xDD000000))))
            .padding(start = 48.dp, end = 48.dp, top = 26.dp, bottom = 16.dp),
    ) {
        SeekBar(pos, dur, accent, Modifier.fillMaxWidth())
        if (loading || error != null) Text(error ?: "Đang tải…", style = MaterialTheme.typography.bodySmall, color = if (error != null) C.Live else C.Text2, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            MusicButton(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Thích", accent, { Library.toggleFavorite(cur) }, active = fav)
            MusicButton(Icons.Rounded.Shuffle, "Trộn", accent, { PlayerManager.shuffleQueue(); Nav.toast.value = "Đã trộn hàng chờ" })
            MusicButton(Icons.Rounded.SkipPrevious, "Bài trước", accent, { PlayerManager.previous() }, size = 50.dp)
            MusicButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Tạm dừng" else "Phát", accent,
                { PlayerManager.togglePlay() }, Modifier.focusRequester(playFocus), size = 62.dp, primary = true)
            MusicButton(Icons.Rounded.SkipNext, "Bài sau", accent, { PlayerManager.next() }, size = 50.dp)
            MusicButton(if (repeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, when (repeat) { 1 -> "Lặp tất cả"; 2 -> "Lặp một bài"; else -> "Lặp" }, accent, { PlayerManager.cycleRepeat() }, active = repeat > 0)
            Spacer(Modifier.weight(1f))
            MusicButton(Icons.Rounded.Lyrics, "Lời: ${modeName(Prefs.lyricsMode)}", accent, {
                val l = listOf("karaoke", "cinematic", "floating", "full", "minimal", "none")
                Prefs.lyricsMode = l[(l.indexOf(Prefs.lyricsMode) + 1) % l.size]; Nav.toast.value = "Lời: ${modeName(Prefs.lyricsMode)} · giữ OK để chỉnh đồng bộ"
            }, onLongClick = { onPanel("sync") })
            MusicButton(Icons.Rounded.Dashboard, "Bố cục", accent, {
                val l = listOf("center", "split", "floating", "gallery", "artwork", "ambient")
                Prefs.npLayout = l[(l.indexOf(Prefs.npLayout) + 1) % l.size]; Nav.toast.value = "Bố cục: ${layoutName(Prefs.npLayout)}"
            })
            MusicButton(Icons.Rounded.Landscape, "Cảnh nền", accent, { onPanel("scenes") })
            MusicButton(Icons.Rounded.SelfImprovement, "Chill", accent, {
                Prefs.chillMode = !Prefs.chillMode; Nav.toast.value = if (Prefs.chillMode) "Đã bật Chill: cảnh dịu, hiệu ứng nhẹ, chữ mềm" else "Đã tắt Chill"
            }, active = Prefs.chillMode)
            val left = sleepAt?.let { ((it - System.currentTimeMillis()) / 60_000).coerceAtLeast(1) }
            MusicButton(Icons.Rounded.Bedtime, if (left != null) "Còn $left phút" else "Hẹn giờ ngủ", accent, {
                val steps = listOf(0, 15, 30, 45, 60, 90)
                val next = steps.firstOrNull { it > (left ?: 0) } ?: 0
                PlayerManager.setSleep(next)
                Nav.toast.value = if (next == 0) "Đã tắt hẹn giờ" else "Tắt nhạc sau $next phút (giảm dần âm lượng và độ sáng)"
            }, active = left != null)
            MusicButton(Icons.AutoMirrored.Rounded.QueueMusic, "Hàng chờ", accent, { onPanel("queue") })
            MusicButton(Icons.Rounded.Info, "Thông tin", accent, { onPanel("story") })
            MusicButton(Icons.Rounded.Tune, "Tùy chỉnh", accent, { onPanel("settings") })
            MusicButton(Icons.Rounded.Videocam, "Xem video", accent, { PlayerManager.setAudioOnly(false); Nav.go(Screen.Video) })
        }
    }
}

/** Seek bar: focus it and press ◄ / ► to seek 10 s. */
@UnstableApi
@Composable
private fun SeekBar(pos: Long, dur: Long, accent: Color, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val f = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val thick by animateFloatAsState(if (focused) 7f else 3.5f, tween(160), label = "t")
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(formatDuration(pos / 1000).ifEmpty { "0:00" }, style = MaterialTheme.typography.labelMedium, color = C.Text2, modifier = Modifier.width(52.dp))
        Box(
            Modifier.weight(1f).height(22.dp).onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) { Key.DirectionLeft -> { PlayerManager.exo.seekBack(); true }; Key.DirectionRight -> { PlayerManager.exo.seekForward(); true }; else -> false }
                }.focusable(),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val h = thick * density; val y = size.height / 2
                drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
                drawRoundRect(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.7f), accent)), Offset(0f, y - h / 2), Size(size.width * f, h), CornerRadius(h / 2))
                if (focused) { drawCircle(accent.copy(alpha = 0.35f), 12 * density, Offset(size.width * f, y)); drawCircle(Color.White, 6.5f * density, Offset(size.width * f, y)) }
            }
        }
        Text(formatDuration(dur / 1000), style = MaterialTheme.typography.labelMedium, color = C.Text2, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
    }
}

@Composable
private fun MusicButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, accent: Color, onClick: () -> Unit,
    modifier: Modifier = Modifier, size: Dp = 42.dp, primary: Boolean = false, active: Boolean = false, onLongClick: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    // Fixed footprint: the button never changes size, and its label floats above it without
    // taking any room, so nothing in the row moves when the focus moves.
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick, onLongClick = onLongClick, modifier = modifier.size(size).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (primary) accent else if (active) accent.copy(alpha = 0.28f) else Color(0x1FFFFFFF),
                contentColor = if (primary) Color.Black else if (active) accent else Color.White,
                focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                pressedContainerColor = accent, pressedContentColor = Color.Black,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.14f, pressedScale = 0.92f),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = androidx.tv.material3.Glow(accent.copy(alpha = 0.6f), 14.dp)),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(size * 0.48f)) }
        }
        // The label appears above the focused button (so every button explains itself).
        if (focused) Box(Modifier.align(Alignment.TopCenter).wrapContentSize(unbounded = true).offset(y = -(30).dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, softWrap = false,
                modifier = Modifier.background(Color(0xCC000000), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
        }
    }
}
