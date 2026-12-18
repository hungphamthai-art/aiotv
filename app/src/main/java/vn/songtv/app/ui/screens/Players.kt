package vn.songtv.app.ui.screens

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
    var controls by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(false) }
    /** false = the quick bar (one row of buttons, video stays visible); true = full panel with up next. */
    var panelFull by remember { mutableStateOf(false) }
    /** "subs" = Phụ đề & âm thanh, "sources" = Nguồn phát, null = closed */
    var drawer by remember { mutableStateOf<String?>(null) }
    val subMsg by vn.songtv.app.player.Subs.message.collectAsState()
    LaunchedEffect(subMsg) { subMsg?.let { Nav.toast.value = it; vn.songtv.app.player.Subs.message.value = null } }
    val prefsV by Prefs.version.collectAsState()

    val view = remember {
        PlayerView(ctx).apply {
            player = PlayerManager.player
            useController = true
            controllerShowTimeoutMs = 3500
            controllerAutoShow = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setShowNextButton(true)
            setShowPreviousButton(true)
            setShowSubtitleButton(true)
            setShowFastForwardButton(true)
            setShowRewindButton(true)
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
            setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> controls = v == View.VISIBLE })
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
            // Quick bar open: Down again expands it to the full panel (up next, all options).
            if (panel) return@handler if (!panelFull && e.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { panelFull = true; true } else false
            when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                    if (PlayerManager.activeSegment.value != null && !controls) { PlayerManager.skipActiveSegment(); true } else false
                // Up = what's next (thumbnails, full titles); Down = actions. Works with or without the controls.
                // Up / Down = the quick bar; press Down once more for the full panel.
                KeyEvent.KEYCODE_DPAD_UP -> { view.hideController(); panelFull = false; panel = true; true }
                KeyEvent.KEYCODE_DPAD_DOWN -> if (!controls) { panelFull = false; panel = true; true } else false
                KeyEvent.KEYCODE_DPAD_LEFT -> if (!controls) { PlayerManager.exo.seekBack(); view.showController(); true } else false
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (!controls) { PlayerManager.exo.seekForward(); view.showController(); true } else false
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> { panelFull = true; panel = true; true }
                KeyEvent.KEYCODE_CAPTIONS -> { drawer = "subs"; true }
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> if (controls) { view.hideController(); true } else false
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> { PlayerManager.next(); true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> { PlayerManager.previous(); true }
                else -> false
            }
        }
        onDispose { KeyHub.handler = null }
    }

    LaunchedEffect(panel, drawer) { if (!panel && drawer == null) { delay(50); view.requestFocus() } }
    BackHandler(panel && drawer == null) { panel = false }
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

        // Title while controls are visible
        AnimatedVisibility(controls && !panel, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))) {
                Column(Modifier.padding(start = 48.dp, top = 32.dp, end = 48.dp, bottom = 48.dp)) {
                    Text(item?.title ?: "", style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(item?.author, quality.ifBlank { null }, "▲ Tiếp theo   ▼ Tuỳ chọn").joinToString("  •  "),
                        style = MaterialTheme.typography.bodyMedium, color = Color(0xCCFFFFFF))
                }
            }
        }

        // SponsorBlock: skip button (never skips by itself unless enabled in settings)
        AnimatedVisibility(segment != null && !panel, Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 110.dp),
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

        // "More" panel: actions + up next
        AnimatedVisibility(panel && !panelFull, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            VideoQuickBar(item, openDrawer = { d -> panel = false; drawer = d }) { panel = false }
        }
        AnimatedVisibility(panel && panelFull, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            VideoPanel(item, PlayerManager.related(info), true, openDrawer = { d -> panel = false; drawer = d }) { panel = false }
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
private fun VideoPanel(item: Item?, related: List<Item>, focusNext: Boolean, openDrawer: (String) -> Unit, close: () -> Unit) {
    val first = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    // YouTube: what YouTube lists next. Films: the next episodes of the series.
    val episodes = remember(item) { if (related.isEmpty()) PlayerManager.upNextEpisodes() else emptyList() }
    val upNext = related.ifEmpty { episodes }
    LaunchedEffect(focusNext) {
        delay(120)
        runCatching { if (focusNext && upNext.isNotEmpty()) nextFocus.requestFocus() else first.requestFocus() }
    }
    Column(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, 0.18f to Color(0xE608090D), 1f to C.Bg))
            .padding(top = 44.dp)
    ) {
        // Full title (up to three lines), then channel and stats.
        Column(Modifier.padding(start = 48.dp, end = 48.dp)) {
            Text(item?.title ?: "", style = MaterialTheme.typography.headlineSmall.copy(lineHeight = 30.sp), color = C.Text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(item?.subtitle() ?: "", style = MaterialTheme.typography.bodyMedium, color = C.Text2, maxLines = 1)
        }
        Spacer(Modifier.height(14.dp))
        // Up next: big thumbnails with full titles, first so Up lands here.
        if (upNext.isNotEmpty()) {
            Text(if (related.isNotEmpty()) "Tiếp theo" else "Tập tiếp theo", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = C.Text, modifier = Modifier.padding(start = 48.dp, bottom = 8.dp))
            CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rememberPivot(48.dp)) {
                androidx.compose.foundation.lazy.LazyRow(
                    Modifier.focusRestorer(nextFocus),
                    contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(upNext.size, key = { i -> upNext[i].url + i }) { i ->
                        val it = upNext[i]
                        YtCard(it, -1f, {
                            close()
                            if (related.isNotEmpty()) PlayerManager.playOne(it, audio = false) else PlayerManager.playEpisode(it)
                        }, { Nav.menuFor.value = it }, if (i == 0) Modifier.focusRequester(nextFocus) else Modifier)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Column(Modifier.padding(start = 48.dp, end = 48.dp, bottom = 22.dp)) {
            Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionPills(item, Modifier.focusRequester(first), close)
            }
            Spacer(Modifier.height(10.dp))
            PlayerOptionsRow(openDrawer)
        }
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
 * Quick bar (Up / Down while watching): one line of title and one row of buttons at the bottom,
 * so most of the video stays visible. Down once more opens the full panel with what's next.
 */
@UnstableApi
@Composable
private fun VideoQuickBar(item: Item?, openDrawer: (String) -> Unit, close: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { first.requestFocus() } }
    Column(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color(0xCC08090D), 1f to Color(0xF208090D)))
            .padding(start = 48.dp, end = 48.dp, top = 40.dp, bottom = 22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item?.title ?: "", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            Text("▼ Tiếp theo & thêm tuỳ chọn", style = MaterialTheme.typography.labelMedium, color = C.Text3)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionPills(item, Modifier.focusRequester(first), close)
            PlayerOptionPills(openDrawer)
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

@UnstableApi
@Composable
fun NowPlayingScreen() {
    val item by PlayerManager.current.collectAsState()
    val playing by PlayerManager.isPlaying.collectAsState()
    val loading by PlayerManager.loading.collectAsState()
    val error by PlayerManager.error.collectAsState()
    val repeat by PlayerManager.repeat.collectAsState()
    val favs by Library.favorites.collectAsState()
    val cur = item ?: run { Loading(); return }
    val fav = favs.any { it.key == cur.key }
    var showQueue by remember { mutableStateOf(false) }

    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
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
        lyrics = if (Prefs.lyricsOn) Media.lyrics(cur) else null
        lyricsLoading = false
    }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { playFocus.requestFocus() } }
    DisposableEffect(Unit) { MainActivity.current?.keepScreenOn(true); onDispose { MainActivity.current?.keepScreenOn(false) } }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        // Backdrop: blurred artwork
        AsyncImage(
            cur.thumb ?: thumbFor(cur, true), null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(if (Build.VERSION.SDK_INT >= 31) 0.55f else 0.18f)
                .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(60.dp) else Modifier)
        )
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xCC0B0B0F), Color(0x990B0B0F), Color(0xE60B0B0F)))))

        Row(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 36.dp)) {
            // Left: artwork + controls
            Column(Modifier.width(380.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                AsyncImage(
                    cur.thumb ?: thumbFor(cur), null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(210.dp).clip(RoundedCornerShape(18.dp))
                )
                Spacer(Modifier.height(18.dp))
                Text(cur.title, style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(cur.author, style = MaterialTheme.typography.titleMedium, color = C.Text2, maxLines = 1)
                Spacer(Modifier.height(14.dp))
                Progress(pos, dur)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RoundIcon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, { Library.toggleFavorite(cur) }, size = 46.dp, active = fav)
                    RoundIcon(Icons.Rounded.SkipPrevious, { PlayerManager.previous() }, size = 52.dp)
                    RoundIcon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, { PlayerManager.togglePlay() },
                        Modifier.focusRequester(playFocus), size = 68.dp, big = true)
                    RoundIcon(Icons.Rounded.SkipNext, { PlayerManager.next() }, size = 52.dp)
                    RoundIcon(if (repeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, { PlayerManager.cycleRepeat() }, size = 46.dp, active = repeat > 0)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoundIcon(Icons.Rounded.Shuffle, { PlayerManager.shuffleQueue(); Nav.toast.value = "Đã trộn hàng chờ" }, size = 42.dp)
                    RoundIcon(if (showQueue) Icons.Rounded.Lyrics else Icons.AutoMirrored.Rounded.QueueMusic, { showQueue = !showQueue }, size = 42.dp, active = showQueue)
                    RoundIcon(Icons.Rounded.Videocam, { PlayerManager.setAudioOnly(false); Nav.go(Screen.Video) }, size = 42.dp)
                }
                if (loading || error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error ?: "Đang tải…", style = MaterialTheme.typography.bodySmall, color = if (error != null) C.Live else C.Text2, maxLines = 2)
                }
            }
            Spacer(Modifier.width(40.dp))
            // Right: lyrics or queue
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (showQueue) QueueList()
                else LyricsView(lyrics, lyricsLoading, pos)
            }
        }
    }
}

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
