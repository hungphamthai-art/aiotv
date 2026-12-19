package vn.songtv.app.ui.screens

import vn.aio.core.data.Interests
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.tv.material3.Icon
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.border
import vn.aio.core.designsystem.RoundIcon
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlinx.coroutines.launch
import vn.aio.core.designsystem.*
import vn.aio.core.data.Media
import vn.aio.core.provider.Section
import vn.aio.core.provider.SearchScope
import vn.aio.core.model.Episode
import vn.aio.core.model.TitleDetails
import android.os.Build
import android.view.KeyEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import vn.songtv.app.MainActivity
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.data.Library
import vn.aio.core.model.LyricLine
import vn.songtv.app.data.Prefs
import vn.aio.core.model.Row as DataRow
import vn.aio.core.model.formatDuration
import vn.aio.core.model.subtitle
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.ItemRow
import vn.songtv.app.ui.KeyHub
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen

// =====================================================================
// Video player
// =====================================================================

@UnstableApi
@Composable
fun VideoScreen() {
    val ctx = LocalContext.current
    val item by PlayerManager.current.collectAsState()
    val info by PlayerManager.info.collectAsState()
    val error by PlayerManager.error.collectAsState()
    val segment by PlayerManager.activeSegment.collectAsState()
    val quality by PlayerManager.qualityLabel.collectAsState()
    val resize by PlayerManager.resizeMode.collectAsState()
    /**
     * 0 = video only; 1 = minimal controls (time bar, buttons under it); 2 = detailed options
     * (audio, quality…); 3 = what's next, with the videos/episodes watched before. ▼ goes one level
     * deeper, ▲ one level back.
     */
    var level by remember { mutableIntStateOf(0) }
    var seekFocus by remember { mutableStateOf(false) }
    var l3Has by remember { mutableStateOf(false) }
    // Started from "Xem tiếp": load the series' episodes so ⏮ ⏭ and the episode list work.
    LaunchedEffect(item?.key) { PlayerManager.ensureEpisodes() }
    var lastKey by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val controls = level > 0
    val panel = level >= 2
    /** "subs" = Phụ đề & âm thanh, "sources" = Nguồn phát, null = closed */
    var drawer by remember { mutableStateOf<String?>(null) }
    val subMsg by vn.songtv.app.player.Subs.message.collectAsState()
    LaunchedEffect(subMsg) { subMsg?.let { Nav.toast.value = it; vn.songtv.app.player.Subs.message.value = null } }
    val prefsV by Prefs.version.collectAsState()

    val view = remember {
        PlayerView(ctx).apply {
            player = PlayerManager.player
            // Our own Compose controls (levels 1–3) replace Media3's controller.
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            // Never takes focus: keys reach this screen through the activity (KeyHub), and the
            // Compose layers keep focus while they are shown.
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
    }

    LaunchedEffect(resize) {
        view.resizeMode = when (resize) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
    }

    // Keep the screen on, and match the TV refresh rate to the video (AFR)
    DisposableEffect(Unit) {
        val act = MainActivity.current
        act?.keepScreenOn(true)
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                PlayerManager.exo.videoFormat?.frameRate?.let { if (it > 0) act?.matchFrameRate(it) }
            }
        }
        PlayerManager.exo.addListener(listener)
        onDispose {
            PlayerManager.exo.removeListener(listener)
            act?.keepScreenOn(false)
            act?.resetFrameRate()
            view.player = null
        }
    }

    // Remote keys: YouTube-like shortcuts while the controls are hidden
    DisposableEffect(Unit) {
        KeyHub.handler = handler@{ e ->
            if (drawer != null || e.action != KeyEvent.ACTION_DOWN) return@handler false
            // Next-episode countdown on screen: OK = watch now, Back = stay.
            if (PlayerManager.upNext.value != null) when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> { PlayerManager.playUpNextNow(); return@handler true }
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> { PlayerManager.cancelUpNext(); return@handler true }
            }
            lastKey = System.currentTimeMillis()
            // Controls open: the levels handle the keys themselves (▲▼ between levels, Back closes).
            // Layer 3 before its list has focus: ▲ still goes back, ▼ does nothing.
            if (level == 3 && !l3Has && e.keyCode == KeyEvent.KEYCODE_DPAD_UP) { level = 2; return@handler true }
            if (level == 3 && !l3Has && e.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return@handler true
            if (level > 0) return@handler when (e.keyCode) {
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> { PlayerManager.next(); true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> { PlayerManager.previous(); true }
                else -> false
            }
            when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                    if (PlayerManager.activeSegment.value != null) { PlayerManager.skipActiveSegment(); true }
                    else { PlayerManager.togglePlay(); seekFocus = false; level = 1; true }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> { seekFocus = false; level = 1; true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { PlayerManager.exo.seekBack(); seekFocus = true; level = 1; true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { PlayerManager.exo.seekForward(); seekFocus = true; level = 1; true }
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> { level = 2; true }
                KeyEvent.KEYCODE_CAPTIONS -> { drawer = "subs"; true }
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> { PlayerManager.next(); true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> { PlayerManager.previous(); true }
                else -> false
            }
        }
        onDispose { KeyHub.handler = null }
    }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(level, drawer) { if (level == 0 && drawer == null) runCatching { focusManager.clearFocus(true) } }
    // The minimal controls hide by themselves after a few seconds without a key (while playing).
    LaunchedEffect(level, lastKey) {
        if (level == 1) { delay(5000); if (PlayerManager.exo.isPlaying && drawer == null) level = 0 }
    }
    BackHandler(level > 0 && drawer == null) { level = 0 }
    val pick by PlayerManager.pickSource.collectAsState()
    LaunchedEffect(pick) { pick?.let { PlayerManager.pickSource.value = null; Nav.go(Screen.Streams(it)) } }
    BackHandler(drawer != null) { drawer = null }

    // Embedded subtitles (rendered by Media3) follow the same size/background settings.
    LaunchedEffect(prefsV) {
        view.subtitleView?.apply {
            setStyle(androidx.media3.ui.CaptionStyleCompat(
                android.graphics.Color.WHITE,
                if (Prefs.subBg) 0xB3000000.toInt() else android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
                if (Prefs.subBg) androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE else androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                android.graphics.Color.BLACK, null,
            ))
            setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * (0.75f + 0.25f * Prefs.subSize))
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ view }, Modifier.fillMaxSize())
        SubtitleOverlay(Modifier.align(Alignment.BottomCenter).padding(bottom = if (controls) 130.dp else 46.dp))
        TechInfoOverlay(Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 32.dp))

        // Top of the minimal controls: show / episode title, then what is really playing
        // (resolution, HDR, fps, video codec, audio codec + channels, source) and when it ends.
        AnimatedVisibility(level == 1, enter = fadeIn(), exit = fadeOut()) {
            PlayerTopInfo(item, quality)
        }

        // SponsorBlock: skip button (never skips by itself unless enabled in settings)
        AnimatedVisibility(segment != null && level == 0, Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 110.dp),
            enter = fadeIn() + slideInVertically { it }, exit = fadeOut()) {
            Row(
                Modifier.clip(RoundedCornerShape(26.dp)).background(Color.White).padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Bỏ qua ${PlayerManager.categoryName(segment?.category ?: "")}", style = MaterialTheme.typography.titleSmall, color = Color.Black)
                Spacer(Modifier.width(10.dp))
                Text("OK ▸", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = C.Violet)
            }
        }

        if (error != null) {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(20.dp)).background(Color(0xE6000000)).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error ?: "", style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                val f = remember { FocusRequester() }
                LaunchedEffect(error) { delay(100); runCatching { f.requestFocus() } }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pill("Thử lại", { PlayerManager.skipTo(PlayerManager.index.value) }, Modifier.focusRequester(f), primary = true)
                    Pill("Video tiếp", { PlayerManager.next() })
                }
            }
        }

        // Level 1: time bar with the transport buttons under it.
        AnimatedVisibility(level == 1, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it / 2 } + fadeIn(), exit = fadeOut()) {
            MiniControls(seekFocus, onKey = { lastKey = System.currentTimeMillis() }, up = { level = 0 }, down = { level = 2 },
                openDrawer = { d -> level = 0; drawer = d })
        }
        // Level 2: detailed options (audio, subtitles, quality, speed…).
        AnimatedVisibility(level == 2, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it / 2 } + fadeIn(), exit = fadeOut()) {
            VideoOptions(item, openDrawer = { d -> level = 0; drawer = d }, close = { level = 0 }, up = { level = 1 }, down = { level = 3 })
        }
        // Level 3: what's next, with what was watched before.
        AnimatedVisibility(level == 3, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it / 2 } + fadeIn(), exit = fadeOut()) {
            val ver by PlayerManager.episodesVersion.collectAsState()
            val series = remember(item, ver) { PlayerManager.seasonEpisodes().first.isNotEmpty() }
            if (series) SeriesPanel(item, close = { level = 0 }, up = { level = 2 }, onHas = { l3Has = it })
            else VideoPanel(item, remember(info) { PlayerManager.relatedRaw() }, close = { level = 0 }, up = { level = 2 }, onHas = { l3Has = it })
        }
        // "Tập tiếp theo sau 10 giây": thumbnail, title, countdown ring.
        val upNext by PlayerManager.upNext.collectAsState()
        val left by PlayerManager.upNextLeft.collectAsState()
        AnimatedVisibility(upNext != null, Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 60.dp), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut()) {
            val ep = upNext
            Row(Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xE6101019)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(160.dp, 90.dp).clip(RoundedCornerShape(10.dp)).background(C.Surface2)) {
                    AsyncImage(ep?.backdrop ?: ep?.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.width(260.dp)) {
                    Text("Tập tiếp theo sau $left giây", style = MaterialTheme.typography.labelLarge, color = C.Violet2)
                    Text(ep?.title?.substringAfter(" · ") ?: "", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Text("OK xem ngay  •  Back ở lại", style = MaterialTheme.typography.labelMedium, color = C.Text3)
                }
                androidx.compose.foundation.Canvas(Modifier.size(40.dp)) {
                    drawCircle(Color(0x33FFFFFF), style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
                    drawArc(C.Violet, -90f, 360f * left / 10f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                }
            }
        }
        if (drawer == "subs") AvPanel(0) { drawer = null }
        if (drawer == "audio") AvPanel(1) { drawer = null }
        if (drawer == "video") AvPanel(2) { drawer = null }
        if (drawer == "sources") SourcesDrawer { drawer = null }
        if (drawer == "comments") CommentsDrawer { drawer = null }
        if (drawer == "about") AboutDrawer { drawer = null }
    }
}

@UnstableApi
@Composable
private fun VideoPanel(item: Item?, related: List<Item>, close: () -> Unit, up: () -> Unit, onHas: (Boolean) -> Unit) {
    val nextFocus = remember { FocusRequester() }
    // Three rows, each its own logic: what plays next (the up-next mix), what YouTube relates to
    // this video, and picks for the viewer from their taste profile. Videos already watched stay out.
    val raw = remember(item) { PlayerManager.relatedRaw() }
    // Built once per video and kept: a new video gets new rows, going back to one shows its rows again.
    val rows = remember(item, related, raw) {
        item?.key?.let { k -> PlayerManager.panelCache[k] }?.let { return@remember it }
        val seen = (Library.history.value.take(200) + Library.googleHistory.value.take(400)).map { it.key }.toHashSet()
        item?.let { seen += it.key }
        fun ok(i: Item) = i.key !in seen && i.isStream && !i.isLive && i.duration !in 1..61 && !vn.aio.core.data.Interests.isBlocked(i)
        val taken = HashSet<String>()
        fun pick(l: List<Item>, n: Int = 30) = l.filter { ok(it) && it.key !in taken }.take(n).also { r -> taken += r.map { it.key } }
        // A few from the same channel are fine in "Tiếp theo"; the rest get their own row.
        val sameCh = item?.let { cur -> raw.filter { Interests.channelKey(it) == Interests.channelKey(cur) }.drop(2) }.orEmpty()
        // "Tiếp theo" = what autoplay plays (the most related first), then the rest of the related list.
        val next = pick(related.filter { it !in sameCh }, 12)
        val rel = pick(raw.filter { it !in sameCh })
        val mine = pick(vn.aio.provider.youtube.YouTubeApi.lastForYou.sortedByDescending { Interests.score(it) })
        val channel = pick(sameCh)
        val discover = pick(vn.aio.provider.youtube.YouTubeApi.lastDiscovery)
        val out = listOf(
            "Tiếp theo" to next, "Video liên quan" to rel, "Dành cho bạn" to mine,
            "Thêm từ ${item?.author.orEmpty()}" to channel, "Khám phá nội dung mới" to discover,
        ).filter { it.second.size >= 2 }
        if (related.isNotEmpty() && item != null) PlayerManager.panelCache[item.key] = out
        out
    }
    var row by remember { mutableIntStateOf(0) }
    var has by remember { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(Unit) { grabFocus(nextFocus) { has } }
    LaunchedEffect(row) { runCatching { listState.animateScrollToItem(row) } }
    Column(
        Modifier.fillMaxWidth().fillMaxHeight(0.92f).onFocusChanged { has = it.hasFocus; onHas(it.hasFocus) }
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color(0xE608090D), 1f to C.Bg))
            .padding(top = 36.dp)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when (e.key) {
                    Key.DirectionUp -> if (row == 0) { up(); true } else false
                    Key.DirectionDown -> row >= rows.lastIndex
                    else -> false
                }
            }
    ) {
        Column(Modifier.padding(start = 48.dp, end = 48.dp)) {
            Text(item?.title ?: "", style = MaterialTheme.typography.headlineSmall.copy(lineHeight = 30.sp), color = C.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(item?.subtitle() ?: "", style = MaterialTheme.typography.bodyMedium, color = C.Text2, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        if (rows.isEmpty()) Text("Chưa có video tiếp theo", style = MaterialTheme.typography.bodyMedium, color = C.Text2,
            modifier = Modifier.padding(start = 48.dp).focusRequester(nextFocus).focusable())
        CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides NoScroll) {
            androidx.compose.foundation.lazy.LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 300.dp)) {
                items(rows.size, key = { rows[it].first }) { r ->
                    val (title, list) = rows[r]
                    Column(Modifier.onFocusChanged { if (it.hasFocus) row = r }.padding(bottom = 8.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = C.Text, modifier = Modifier.padding(start = 48.dp, bottom = 8.dp))
                        CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rememberPivot(48.dp)) {
                            androidx.compose.foundation.lazy.LazyRow(
                                Modifier.focusRestorer(),
                                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                items(list.size, key = { i -> list[i].url + i }) { i ->
                                    val it = list[i]
                                    YtCard(it, -1f, {
                                        close()
                                        if (r > 0) PlayerManager.fromRecommendation += it.key
                                        PlayerManager.playOne(it, audio = false)
                                    }, { Nav.menuFor.value = it }, if (r == 0 && i == 0) Modifier.focusRequester(nextFocus) else Modifier)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Puts focus on [target] as soon as the layer is laid out, retrying for a short while (a single
 * early request can fail while the layer is still entering — the next key would then be spent
 * only on giving focus, which felt like a missed press).
 */
private suspend fun grabFocus(target: FocusRequester, has: () -> Boolean) {
    repeat(40) {
        if (has()) return
        runCatching { target.requestFocus() }
        // next frame: by then a lazy row has laid out the card the requester sits on
        androidx.compose.runtime.withFrameNanos { }
        delay(16)
    }
}

@UnstableApi
@Composable
private fun PlayerTopInfo(item: Item?, quality: String) {
    val F = vn.songtv.app.player.Formats
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(2000); tick++ } }
    val v = remember(tick) { PlayerManager.exo.videoFormat }
    val a = remember(tick) { PlayerManager.exo.audioFormat }
    val title = item?.title ?: ""
    // "Better Call Saul · S5:E3 The Guy for This" → show name big, episode under it.
    val show = title.substringBefore(" · ")
    val episode = title.substringAfter(" · ", "")
    val res = v?.let { if (it.height >= 2000 || it.width >= 3800) "4K" else if (it.height >= 1400) "1440p" else if (it.height >= 1000) "1080p" else if (it.height > 0) "${it.height}p" else null }
    val hdr = v?.let { F.hdr(it) }?.takeIf { it.isNotBlank() }
    val badges = listOfNotNull(res, hdr)
    val details = listOfNotNull(
        v?.frameRate?.takeIf { it > 0 }?.let { if (kotlin.math.abs(it - Math.round(it)) < 0.01f) "${Math.round(it)} fps" else "%.3f fps".format(it) },
        v?.let { F.codec(it.sampleMimeType) }?.takeIf { it.isNotBlank() },
        a?.let { listOf(F.codec(it.sampleMimeType), F.channels(it.channelCount)).filter { x -> x.isNotBlank() }.joinToString(" ") }?.takeIf { it.isNotBlank() },
        quality.ifBlank { null },
    )
    val dur = PlayerManager.exo.duration
    val endsAt = remember(tick) {
        if (dur > 0) java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(System.currentTimeMillis() + ((dur - PlayerManager.exo.currentPosition).coerceAtLeast(0) / PlayerManager.exo.playbackParameters.speed.coerceAtLeast(0.1f)).toLong()))
        else null
    }
    val clock = remember(tick) { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()) }
    val shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC000000), offset = androidx.compose.ui.geometry.Offset(0f, 1.5f), blurRadius = 3f)
    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xD9000000), Color(0x66000000), Color.Transparent)))) {
        Row(Modifier.padding(start = 48.dp, top = 30.dp, end = 48.dp, bottom = 56.dp), verticalAlignment = Alignment.Top) {
            // accent bar
            Box(Modifier.padding(top = 6.dp).width(4.dp).height(if (episode.isNotEmpty()) 58.dp else 34.dp).clip(RoundedCornerShape(2.dp)).background(C.brand))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(show, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp, shadow = shadow),
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (episode.isNotEmpty()) Text(episode, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium, shadow = shadow),
                    color = Color(0xFFD8D8E0), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    badges.forEach { b ->
                        Text(b, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White,
                            modifier = Modifier.border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(details.joinToString("  ·  "), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium, shadow = shadow),
                        color = Color(0xFFB9B9C6), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(24.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(clock, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, shadow = shadow), color = Color.White)
                if (endsAt != null) Text("Kết thúc lúc $endsAt", style = MaterialTheme.typography.labelMedium.copy(shadow = shadow), color = Color(0xFFB9B9C6))
            }
        }
    }
}

/**
 * Layer 3 for a series: season tabs (when there are several) and the episodes of the chosen season
 * as cards with their own still, number, title, synopsis, air date, watched / watching state and
 * progress. Focus starts on the next episode; ◄ goes back to earlier ones.
 */
@UnstableApi
@Composable
private fun SeriesPanel(item: Item?, close: () -> Unit, up: () -> Unit, onHas: (Boolean) -> Unit) {
    val ver by PlayerManager.episodesVersion.collectAsState()
    val seasons = remember(ver) { PlayerManager.allSeasons() }
    val curSeason = remember(item) { PlayerManager.seasonOf(item) }
    var season by remember(ver) { mutableIntStateOf(curSeason ?: seasons.keys.firstOrNull() ?: 1) }
    val eps = seasons[season].orEmpty()
    val progress by Library.progress.collectAsState()
    val curIdx = eps.indexOfFirst { it.key == item?.key }
    val focusIdx = if (curIdx >= 0) (curIdx + 1).coerceAtMost(eps.lastIndex) else 0
    val nextFocus = remember { FocusRequester() }
    var row by remember { mutableIntStateOf(1) }
    var has by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { grabFocus(nextFocus) { has } }
    val rowState = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (focusIdx - 1).coerceAtLeast(0))
    LaunchedEffect(season) { if (season != curSeason) rowState.scrollToItem(0) }
    val showName = item?.title?.substringBefore(" · ").orEmpty()
    Column(
        Modifier.fillMaxWidth().onFocusChanged { has = it.hasFocus; onHas(it.hasFocus) }
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.16f to Color(0xE608090D), 1f to C.Bg))
            .padding(top = 40.dp, bottom = 26.dp)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when (e.key) {
                    Key.DirectionUp -> if (row == 0 || seasons.size < 2) { up(); true } else false
                    Key.DirectionDown -> row == 1
                    else -> false
                }
            }
    ) {
        Row(Modifier.padding(horizontal = 48.dp), verticalAlignment = Alignment.Bottom) {
            Text(showName, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold), color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(14.dp))
            Text("Mùa $season · ${eps.size} tập", style = MaterialTheme.typography.titleSmall, color = C.Text2, modifier = Modifier.padding(bottom = 3.dp))
        }
        Spacer(Modifier.height(10.dp))
        if (seasons.size > 1) {
            Row(
                Modifier.onFocusChanged { if (it.hasFocus) row = 0 }.horizontalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = 48.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                seasons.keys.forEach { s ->
                    Pill(if (s == 0) "Đặc biệt" else "Mùa $s", { season = s },
                        Modifier.onFocusChanged { if (it.isFocused) season = s }, selected = s == season,
                        icon = if (s == season) Icons.Rounded.Check else null)
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rememberPivot(48.dp)) {
            androidx.compose.foundation.lazy.LazyRow(
                Modifier.onFocusChanged { if (it.hasFocus) row = 1 }.focusRestorer(), state = rowState,
                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(eps.size, key = { i -> eps[i].key }) { i ->
                    val ep = eps[i]
                    EpisodeCard(
                        ep, PlayerManager.episodeMeta[ep.key], current = ep.key == item?.key, progress = progress[ep.key],
                        onClick = { close(); if (ep.key != item?.key) PlayerManager.playEpisode(ep) },
                        modifier = if (season == (curSeason ?: season) && i == focusIdx || season != curSeason && i == 0) Modifier.focusRequester(nextFocus) else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeCard(ep: Item, meta: vn.aio.core.model.Episode?, current: Boolean, progress: vn.aio.core.model.Progress?, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val watched = !current && progress != null && progress.fraction >= 0.9f
    val num = meta?.episode ?: PlayerManager.episodeNumber(ep)
    val name = meta?.title ?: ep.title.substringAfter(" · ").substringAfter(" ", "")
    Column(modifier.width(304.dp)) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(304.dp, 171.dp).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            colors = ClickableSurfaceDefaults.colors(containerColor = C.Surface2, focusedContainerColor = C.Surface2),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(12.dp))),
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(meta?.thumb ?: ep.backdrop ?: ep.thumb, name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xCC000000))))
                when {
                    current -> Text("Đang xem", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White,
                        modifier = Modifier.padding(10.dp).background(C.Accent, RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 2.dp))
                    watched -> Row(Modifier.padding(10.dp).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = Color.White)
                        Spacer(Modifier.width(4.dp))
                        Text("Đã xem", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    }
                }
                if (num != null) Text("TẬP $num", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black, letterSpacing = 1.sp), color = Color.White,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp))
                val f = progress?.fraction ?: 0f
                if (f > 0.01f && !watched) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x55FFFFFF))) {
                    Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).fillMaxHeight().background(C.Accent))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(listOfNotNull(num?.let { "$it." }, name.ifBlank { null }).joinToString(" "),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = if (focused) Color.White else C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val sub = listOfNotNull(
            meta?.released?.let { r -> runCatching { java.time.LocalDate.parse(r).let { "%02d/%02d/%d".format(it.dayOfMonth, it.monthValue, it.year) } }.getOrNull() },
            progress?.takeIf { !watched && it.fraction > 0.01f && it.dur > 0 }?.let { "còn ${((it.dur - it.pos) / 60_000).coerceAtLeast(1)} phút" },
        ).joinToString("  ·  ")
        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelMedium, color = C.Text3, maxLines = 1)
        val ov by vn.songtv.app.data.rememberVi(meta?.overview ?: ep.description)
        if (!ov.isNullOrBlank()) Text(ov!!, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp), color = C.Text2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp))
    }
}

/** Thích, Chỉ nghe, Theo dõi, Kênh, quality, speed — shared by the quick bar and the full panel. */
@UnstableApi
@Composable
private fun ActionPills(item: Item?, firstModifier: Modifier, close: () -> Unit) {
    val favs by Library.favorites.collectAsState()
    val chans by Library.channels.collectAsState()
    val fav = item != null && favs.any { it.key == item.key }
    val following = item?.authorUrl != null && chans.any { it.url == item.authorUrl }
    Pill(if (fav) "Đã thích" else "Thích", { item?.let { Library.toggleFavorite(it) } }, firstModifier,
        icon = if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, selected = fav)
    Pill("Chỉ nghe", { PlayerManager.setAudioOnly(true); close(); Nav.go(Screen.NowPlaying) }, icon = Icons.Rounded.Headphones)
    val authorUrl = item?.authorUrl
    if (item != null && authorUrl != null) {
        Pill(if (following) "Đã theo dõi" else "Theo dõi", {
            val ch = Item(authorUrl, item.author, kind = Kind.CHANNEL)
            val wasFollowing = Library.isFollowing(authorUrl)
            Library.toggleFollow(ch)
            // Signed in with Google: following also subscribes on YouTube (unfollow stays local).
            val acc = vn.songtv.app.App.youtubeAccount
            val cid = Regex("/channel/(UC[\\w-]{20,})").find(authorUrl)?.groupValues?.get(1)
            if (!wasFollowing && acc.signedIn && cid != null) PlayerManager.scope.launch {
                runCatching { acc.subscribe(cid) }.onSuccess { Nav.toast.value = "Đã đăng ký kênh trên YouTube" }
            }
        }, icon = Icons.Rounded.Subscriptions, selected = following)
        Pill("Kênh", { close(); Nav.go(Screen.Channel(Item(authorUrl, item.author, kind = Kind.CHANNEL))) }, icon = Icons.Rounded.Person)
    }
    val qs = listOf(480, 720, 1080, 1440, 2160)
    Pill("${Prefs.maxHeight}p", {
        Prefs.maxHeight = qs[(qs.indexOf(Prefs.maxHeight) + 1) % qs.size]
        PlayerManager.reloadQuality(); Nav.toast.value = "Chất lượng tối đa: ${Prefs.maxHeight}p"
    }, icon = Icons.Rounded.HighQuality)
    val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
    Pill("${Prefs.speed}x", { PlayerManager.setSpeed(speeds[(speeds.indexOf(Prefs.speed) + 1) % speeds.size]) }, icon = Icons.Rounded.Speed)
}

/**
 * Level 2: full title, then two rows — actions (Thích, Chỉ nghe, Theo dõi, chất lượng, tốc độ) and
 * player options (phụ đề, âm thanh, hình ảnh…). ▲ on the first row goes back to the time bar,
 * ▼ on the last row shows what's next.
 */
@UnstableApi
@Composable
private fun VideoOptions(item: Item?, openDrawer: (String) -> Unit, close: () -> Unit, up: () -> Unit, down: () -> Unit) {
    val first = remember { FocusRequester() }
    var row by remember { mutableIntStateOf(0) }
    var has by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { grabFocus(first) { has } }
    Column(
        Modifier.fillMaxWidth().onFocusChanged { has = it.hasFocus }.background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color(0xD908090D), 1f to Color(0xF508090D)))
            .padding(top = 48.dp, bottom = 26.dp)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when (e.key) {
                    Key.DirectionUp -> if (row == 0) { up(); true } else false
                    Key.DirectionDown -> if (row == 1) { down(); true } else false
                    else -> false
                }
            }
    ) {
        Text(item?.title ?: "", style = MaterialTheme.typography.headlineSmall.copy(lineHeight = 30.sp), color = C.Text, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 48.dp))
        Spacer(Modifier.height(4.dp))
        Text(item?.subtitle() ?: "", style = MaterialTheme.typography.bodyMedium, color = C.Text2, maxLines = 1, modifier = Modifier.padding(horizontal = 48.dp))
        Spacer(Modifier.height(14.dp))
        Text("PHÁT", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp), color = C.Text3, modifier = Modifier.padding(horizontal = 48.dp))
        Spacer(Modifier.height(2.dp))
        Row(Modifier.onFocusChanged { if (it.hasFocus) row = 0 }.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 48.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionPills(item, Modifier.focusRequester(first), close)
            var auto by remember { mutableStateOf(Prefs.autoplay) }
            Pill(if (auto) "Tự phát tiếp: Bật" else "Tự phát tiếp: Tắt", { Prefs.autoplay = !Prefs.autoplay; auto = Prefs.autoplay },
                icon = Icons.Rounded.SkipNext, selected = auto)
        }
        Spacer(Modifier.height(14.dp))
        Text("ÂM THANH · PHỤ ĐỀ · HÌNH ẢNH", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp), color = C.Text3, modifier = Modifier.padding(horizontal = 48.dp))
        Spacer(Modifier.height(2.dp))
        Row(Modifier.onFocusChanged { if (it.hasFocus) row = 1 }.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 48.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlayerOptionPills(openDrawer)
        }
    }
}

/**
 * Level 1: the time bar, and under it ⏮ ⟲10 ⏯ ⟳10 ⏭. On the time bar ◄ ► seek 10 s.
 * ▲ on the time bar hides everything, ▼ on the buttons opens the detailed options.
 */
@UnstableApi
@Composable
private fun MiniControls(focusSeek: Boolean, onKey: () -> Unit, up: () -> Unit, down: () -> Unit, openDrawer: (String) -> Unit) {
    val seekF = remember { FocusRequester() }
    val playF = remember { FocusRequester() }
    var row by remember { mutableIntStateOf(if (focusSeek) 0 else 1) }
    var pos by remember { mutableLongStateOf(PlayerManager.exo.currentPosition) }
    var dur by remember { mutableLongStateOf(PlayerManager.exo.duration.coerceAtLeast(0)) }
    var buf by remember { mutableLongStateOf(PlayerManager.exo.bufferedPosition) }
    val playing by PlayerManager.isPlaying.collectAsState()
    var seekFocused by remember { mutableStateOf(false) }
    var has by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        grabFocus(if (focusSeek) seekF else playF) { has }
        while (true) {
            val e = PlayerManager.exo
            pos = e.currentPosition; dur = e.duration.coerceAtLeast(0); buf = e.bufferedPosition
            delay(250)
        }
    }
    Column(
        Modifier.fillMaxWidth().onFocusChanged { has = it.hasFocus }.background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color(0xB3000000), 1f to Color(0xE6000000)))
            .padding(start = 48.dp, end = 48.dp, top = 60.dp, bottom = 24.dp)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                onKey()
                when (e.key) {
                    Key.DirectionUp -> if (row == 0) { up(); true } else false
                    Key.DirectionDown -> if (row == 1) { down(); true } else false
                    else -> false
                }
            }
    ) {
        // Time bar (focusable: ◄ ► seek, OK play/pause), the time right beside it: "12:35 / 24:10".
        Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f).height(28.dp)
                .focusRequester(seekF)
                .onFocusChanged { seekFocused = it.isFocused; if (it.isFocused) row = 0 }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) false
                    else when (e.key) {
                        Key.DirectionLeft -> { PlayerManager.exo.seekBack(); pos = PlayerManager.exo.currentPosition; true }
                        Key.DirectionRight -> { PlayerManager.exo.seekForward(); pos = PlayerManager.exo.currentPosition; true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { PlayerManager.togglePlay(); true }
                        else -> false
                    }
                }
                .focusable(),
            contentAlignment = Alignment.CenterStart,
        ) {
            val f = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val b = if (dur > 0) (buf.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val h = if (seekFocused) 8.dp else 5.dp
            Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(4.dp)).background(Color(0x33FFFFFF))) {
                Box(Modifier.fillMaxWidth(b).fillMaxHeight().background(Color(0x40FFFFFF)))
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(C.brand))
            }
            // Thumb
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val d = if (seekFocused) 18.dp else 12.dp
                Box(Modifier.padding(start = (maxWidth - d) * f).size(d).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White))
            }
        }
        Spacer(Modifier.width(18.dp))
        Text(
            (formatDuration(pos / 1000).ifEmpty { "0:00" }) + (if (dur > 0) " / " + formatDuration(dur / 1000) else ""),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium), color = Color(0xFFE8E8EE),
        )
        }
        Spacer(Modifier.height(10.dp))
        // Buttons at the bottom left, the time right next to them (never in the middle of the picture).
        Row(
            Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) row = 1 },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: ⟲10  ⏯  ⟳10 — the main controls, compact.
            RoundIcon(Icons.Rounded.Replay10, { PlayerManager.exo.seekBack(); pos = PlayerManager.exo.currentPosition }, size = 44.dp)
            RoundIcon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, { PlayerManager.togglePlay() }, Modifier.focusRequester(playF), size = 50.dp, big = true)
            RoundIcon(Icons.Rounded.Forward10, { PlayerManager.exo.seekForward(); pos = PlayerManager.exo.currentPosition }, size = 44.dp)
            Spacer(Modifier.width(18.dp))
            // Middle: what is chosen right now — subtitles, audio, source — one press to change.
            // It has its own lane (scrolls if it ever gets long) so the buttons on the right are
            // never pushed off screen, and changing labels never shift anything outside it.
            Box(Modifier.weight(1f).clipToBounds()) {
                Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) { QuickChoices(openDrawer) }
            }
            Spacer(Modifier.width(12.dp))
            // Right: previous / next (episode for series, video otherwise) — fixed, always visible.
            val series = remember(PlayerManager.current.collectAsState().value) { PlayerManager.seasonEpisodes().first.isNotEmpty() }
            if (series) {
                Pill("Tập trước", { PlayerManager.previous() }, icon = Icons.Rounded.SkipPrevious)
                Pill("Tập tiếp", { PlayerManager.next() }, icon = Icons.Rounded.SkipNext)
            } else {
                RoundIcon(Icons.Rounded.SkipPrevious, { PlayerManager.previous() }, size = 44.dp)
                RoundIcon(Icons.Rounded.SkipNext, { PlayerManager.next() }, size = 44.dp)
            }
        }
    }
}

/**
 * Like, dislike, subscribe and comments for the YouTube video playing. Signed in with Google they
 * act on the YouTube account (rating, subscription); either way they teach the taste profile.
 */
@UnstableApi
@Composable
private fun YtActions(cur: Item, openDrawer: (String) -> Unit) {
    val acc = vn.songtv.app.App.youtubeAccount
    val st by acc.state.collectAsState()
    val signed = st is vn.aio.core.provider.AuthState.SignedIn
    val vid = cur.videoId
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var rating by remember(vid) { mutableStateOf(if (Library.isFavorite(cur)) "like" else "none") }
    LaunchedEffect(vid, signed) { if (signed && vid != null) runCatching { acc.rating(vid) }.getOrNull()?.let { rating = it } }
    val chans by Library.channels.collectAsState()
    val subscribed = cur.authorUrl != null && chans.any { it.url == cur.authorUrl }
    fun rate(next: String) {
        val before = rating; rating = next
        val fav = Library.isFavorite(cur)
        if ((next == "like") != fav) Library.toggleFavorite(cur)
        if (next == "dislike") vn.aio.core.data.Interests.notInterested(cur)
        if (signed && vid != null) scope.launch { runCatching { acc.rate(vid, next) }.onFailure { rating = before; Nav.toast.value = it.message } }
    }
    RoundIcon(if (rating == "like") Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt, { rate(if (rating == "like") "none" else "like") }, size = 44.dp, active = rating == "like")
    RoundIcon(if (rating == "dislike") Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt, { rate(if (rating == "dislike") "none" else "dislike") }, size = 44.dp, active = rating == "dislike")
    RoundIcon(Icons.Rounded.Comment, { openDrawer("comments") }, size = 44.dp)
    val authorUrl = cur.authorUrl
    if (authorUrl != null) Pill(if (subscribed) "Đã đăng ký" else "Đăng ký", {
        val ch = Item(authorUrl, cur.author, kind = Kind.CHANNEL)
        val was = Library.isFollowing(authorUrl)
        Library.toggleFollow(ch)
        val cid = Regex("/channel/(UC[\\w-]{20,})").find(authorUrl)?.groupValues?.get(1)
        if (!was && signed && cid != null) scope.launch { runCatching { acc.subscribe(cid) }.onSuccess { Nav.toast.value = "Đã đăng ký kênh trên YouTube" } }
    }, icon = Icons.Rounded.Subscriptions, selected = subscribed)
}

/** Keeps a pill label short so the row keeps its shape (the drawer shows the full name). */
private fun String.short(max: Int = 16) = if (length <= max) this else take(max - 1).trimEnd() + "…"

/** Layer 1: current subtitles / audio / source as small pills (the drawers change them). */
@UnstableApi
@Composable
private fun QuickChoices(openDrawer: (String) -> Unit) {
    val sub by vn.songtv.app.player.Subs.selected.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }
    val audio = remember(tick) {
        val a = PlayerManager.exo.audioFormat
        if (a == null) null else listOfNotNull(
            a.language?.let { vn.songtv.app.player.Lang.name(it) }?.ifBlank { null },
            vn.songtv.app.player.Formats.channels(a.channelCount).ifBlank { null },
        ).joinToString(" ").ifBlank { "Mặc định" }
    }
    val stream = remember(tick) { PlayerManager.currentStream() }
    val cur = PlayerManager.current.collectAsState().value
    val yt = cur != null && PlayerManager.isYouTube(cur.url)
    val audioTracks = remember(tick) { PlayerManager.tracks(androidx.media3.common.C.TRACK_TYPE_AUDIO).size }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        // YouTube: like / dislike / subscribe / comments, like the YouTube app.
        if (yt) { YtActions(cur!!, openDrawer); Spacer(Modifier.width(6.dp)) }
        Pill((if (yt) (if (sub is vn.songtv.app.player.SubChoice.Off) "Phụ đề" else vn.songtv.app.player.Lang.name(sub.lang))
            else "Phụ đề: " + (if (sub is vn.songtv.app.player.SubChoice.Off) "tắt" else vn.songtv.app.player.Lang.name(sub.lang))).short(),
            { openDrawer("subs") }, icon = Icons.Rounded.Subtitles)
        if (audio != null && (!yt || audioTracks > 1)) Pill(audio.short(), { openDrawer("audio") }, icon = Icons.Rounded.Headphones)
        if (stream != null) {
            val t = vn.aio.core.model.StreamTags.parse(stream.title)
            Pill(listOf(t.qualityLabel.takeIf { it != "?" } ?: "", t.hdr).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Nguồn" }.short(),
                { openDrawer("sources") }, icon = Icons.Rounded.SwapHoriz)
        }
    }
}

/** P4: audio track, subtitles, picture size and sleep timer — only what the current media offers. */
@UnstableApi
@Composable
private fun PlayerOptionsRow(openDrawer: (String) -> Unit) {
    Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlayerOptionPills(openDrawer)
    }
}

@UnstableApi
@Composable
private fun PlayerOptionPills(openDrawer: (String) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    val resize by PlayerManager.resizeMode.collectAsState()
    val sleepAt by PlayerManager.sleepAt.collectAsState()
    val T = androidx.media3.common.C.TRACK_TYPE_AUDIO
    val S = androidx.media3.common.C.TRACK_TYPE_TEXT
    val audios = remember(tick) { PlayerManager.tracks(T) }
    val subs = remember(tick) { PlayerManager.tracks(S) }
    val curA = remember(tick) { PlayerManager.selectedTrack(T) }
    val curS = remember(tick) { PlayerManager.selectedTrack(S) }
    // Laid out by the caller's scrolling row (the last buttons were once crushed to a dot).
    run {
        val sel by vn.songtv.app.player.Subs.selected.collectAsState()
        Pill("Phụ đề: ${sel.let { if (it is vn.songtv.app.player.SubChoice.Off) "tắt" else vn.songtv.app.player.Lang.name(it.lang) }}",
            { openDrawer("subs") }, icon = Icons.Rounded.Subtitles)
        Pill("Âm thanh", { openDrawer("audio") }, icon = Icons.Rounded.Headphones)
        Pill("Hình ảnh", { openDrawer("video") }, icon = Icons.Rounded.AspectRatio)
        if (PlayerManager.currentStream() != null) Pill("Nguồn phát", { openDrawer("sources") }, icon = Icons.Rounded.SwapHoriz)
        YouTubeLike()
        val cur = PlayerManager.current.value
        if (cur != null && PlayerManager.isYouTube(cur.url)) {
            Pill("Mô tả & chương", { openDrawer("about") }, icon = Icons.Rounded.Info)
            Pill("Bình luận", { openDrawer("comments") }, icon = Icons.Rounded.Comment)
        }
        val left = sleepAt?.let { ((it - System.currentTimeMillis()) / 60_000).coerceAtLeast(1) }
        Pill(if (left != null) "Hẹn giờ: còn $left phút" else "Hẹn giờ tắt", {
            val steps = listOf(0, 15, 30, 60, 90, 120)
            val next = steps.firstOrNull { it > (left ?: 0) } ?: 0
            PlayerManager.setSleep(next)
            Nav.toast.value = if (next == 0) "Đã tắt hẹn giờ" else "Tạm dừng sau $next phút"
        }, icon = Icons.Rounded.Bedtime)
    }
}

// =====================================================================
// Music "Now playing"
// =====================================================================

@Composable
private fun Progress(pos: Long, dur: Long) {
    val f = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    Column(Modifier.width(360.dp)) {
        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(C.brand))
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(formatDuration(pos / 1000).ifEmpty { "0:00" }, style = MaterialTheme.typography.labelSmall, color = C.Text2)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(dur / 1000), style = MaterialTheme.typography.labelSmall, color = C.Text2)
        }
    }
}

@Composable
private fun LyricsView(lines: List<LyricLine>?, loading: Boolean, posMs: Long) {
    when {
        loading -> Loading()
        lines.isNullOrEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Chưa có lời cho bài này", style = MaterialTheme.typography.titleLarge, color = C.Text3)
        }
        else -> {
            val synced = lines.first().timeMs >= 0
            val current = if (synced) lines.indexOfLast { it.timeMs <= posMs + 250 }.coerceAtLeast(0) else -1
            val state = rememberLazyListState()
            LaunchedEffect(current) { if (current >= 0) state.animateScrollToItem((current - 2).coerceAtLeast(0)) }
            LazyColumn(state = state, userScrollEnabled = false, contentPadding = PaddingValues(top = 120.dp, bottom = 260.dp)) {
                itemsIndexed(lines) { i, l ->
                    val active = i == current
                    Text(
                        l.text.ifBlank { "♪" },
                        style = if (active) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = when {
                            !synced -> C.Text
                            active -> Color.White
                            i < current -> C.Text3
                            else -> Color(0x99FFFFFF)
                        },
                        modifier = Modifier.padding(vertical = 9.dp),
                    )
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun QueueList() {
    val q by PlayerManager.queue.collectAsState()
    val idx by PlayerManager.index.collectAsState()
    val state = rememberLazyListState()
    LaunchedEffect(Unit) { state.scrollToItem((idx - 1).coerceAtLeast(0)) }
    Column {
        Text("Tiếp theo", style = MaterialTheme.typography.headlineSmall, color = C.Text, modifier = Modifier.padding(bottom = 10.dp, start = 12.dp))
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = 80.dp)) {
            itemsIndexed(q, key = { i, it -> "${it.url}#$i" }) { i, it ->
                Surface(
                    onClick = { PlayerManager.skipTo(i) },
                    onLongClick = { Nav.menuFor.value = it },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (i == idx) Color(0x26FFFFFF) else Color.Transparent, contentColor = C.Text,
                        focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(it.thumb ?: thumbFor(it), null, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(it.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(it.author, style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.alpha(0.65f))
                        }
                        if (i == idx) Text("Đang phát", style = MaterialTheme.typography.labelSmall, color = C.Cyan)
                        else Text(formatDuration(it.duration), style = MaterialTheme.typography.labelSmall, modifier = Modifier.alpha(0.6f))
                    }
                }
            }
        }
    }
}


/** Like on YouTube itself (only when signed in with Google). */
@Composable
private fun YouTubeLike() {
    val acc = vn.songtv.app.App.youtubeAccount
    val st by acc.state.collectAsState()
    val cur = PlayerManager.current.value
    val vid = cur?.videoId
    if (st !is vn.aio.core.provider.AuthState.SignedIn || vid == null || !PlayerManager.isYouTube(cur.url)) return
    var rating by remember(vid) { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(vid) { rating = runCatching { acc.rating(vid) }.getOrNull() }
    Pill(if (rating == "like") "Đã thích trên YouTube" else "Thích trên YouTube", {
        scope.launch {
            val next = if (rating == "like") "none" else "like"
            runCatching { acc.rate(vid, next) }.onSuccess { rating = next }.onFailure { Nav.toast.value = it.message }
        }
    }, icon = Icons.Rounded.ThumbUp, selected = rating == "like")
}
