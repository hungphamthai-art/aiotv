package vn.songtv.app.ui.screens

import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import vn.aio.core.data.Library
import vn.aio.core.data.Media
import vn.aio.core.designsystem.C
import vn.aio.core.designsystem.Nx
import vn.aio.core.model.Item
import vn.aio.core.provider.Section
import vn.songtv.app.MainActivity
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.KeyHub
import vn.songtv.app.ui.Nav

/**
 * Shorts, TikTok-style on a TV: one vertical video in the middle, looping; ▲ / ▼ (or channel
 * up / down) move to the previous / next one with a vertical slide; OK pauses; ► likes (on the
 * YouTube account when signed in); ◄ opens the channel. The feed comes from the account's
 * subscriptions and the channels it watches most.
 */
@UnstableApi
@Composable
fun ShortsScreen() {
    val ctx = LocalContext.current
    var feed by remember { mutableStateOf<List<Item>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var idx by remember { mutableIntStateOf(0) }
    var dir by remember { mutableIntStateOf(1) }
    var paused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cur by PlayerManager.current.collectAsState()
    val loading by PlayerManager.loading.collectAsState()
    val favs by Library.favorites.collectAsState()

    LaunchedEffect(Unit) {
        val cached = Cache.get("shorts")?.firstOrNull()?.items
        feed = cached ?: runCatching { Media.section(Section.SHORTS).firstOrNull()?.items.orEmpty().also { l ->
            if (l.isNotEmpty()) Cache.put("shorts", listOf(vn.aio.core.model.Row("Shorts", l, id = "youtube:shorts")))
        } }.onFailure { err = it.message }.getOrNull()
        feed?.takeIf { it.isNotEmpty() }?.let { PlayerManager.play(it, 0, audio = false) }
    }
    val view = remember {
        PlayerView(ctx).apply {
            player = PlayerManager.player; useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
        }
    }
    DisposableEffect(Unit) {
        val before = PlayerManager.repeat.value
        PlayerManager.repeat.value = 2 // each short loops, like TikTok
        MainActivity.current?.keepScreenOn(true)
        fun move(d: Int) {
            val l = feed ?: return
            val n = (idx + d).coerceIn(0, l.lastIndex)
            if (n == idx) return
            dir = d; idx = n; paused = false
            PlayerManager.skipTo(n)
        }
        KeyHub.handler = h@{ e ->
            if (e.action != KeyEvent.ACTION_DOWN) return@h false
            when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT -> { move(1); true }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { move(-1); true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    val p = PlayerManager.exo; if (p.isPlaying) { p.pause(); paused = true } else { p.play(); paused = false }; true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val it = feed?.getOrNull(idx) ?: return@h true
                    val liked = !Library.isFavorite(it)
                    Library.toggleFavorite(it)
                    val acc = vn.songtv.app.App.youtubeAccount
                    val vid = it.videoId
                    if (acc.signedIn && vid != null) scope.launch { runCatching { acc.rate(vid, if (liked) "like" else "none") } }
                    Nav.toast.value = if (liked) "Đã thích" else "Đã bỏ thích"
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    feed?.getOrNull(idx)?.authorUrl?.let { u -> Nav.go(vn.songtv.app.ui.Screen.Channel(Item(u, feed!![idx].author, kind = vn.aio.core.model.Kind.CHANNEL))) }
                    true
                }
                else -> false
            }
        }
        onDispose {
            KeyHub.handler = null; PlayerManager.repeat.value = before
            PlayerManager.stop(); view.player = null; MainActivity.current?.keepScreenOn(false)
        }
    }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        val l = feed
        when {
            l == null -> Text("Đang tải Shorts…", Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium, color = C.Text2)
            l.isEmpty() -> Text(err ?: "Chưa có Shorts. Đăng nhập YouTube hoặc đăng ký thêm kênh để có gợi ý.",
                Modifier.align(Alignment.Center).padding(48.dp), style = MaterialTheme.typography.titleMedium, color = C.Text2)
            else -> Box(Modifier.fillMaxSize()) {
                val it = l.getOrNull(idx)
                val liked = it != null && favs.any { f -> f.key == it.key }
                Row(Modifier.align(Alignment.Center).fillMaxHeight().padding(vertical = 20.dp), verticalAlignment = Alignment.Bottom) {
                    // The short: 9:16, full height, slides up / down when changing; channel and title on it.
                    Box(Modifier.fillMaxHeight().aspectRatio(9f / 16f).clip(RoundedCornerShape(20.dp)).background(Color.Black)) {
                        AndroidView({ view }, Modifier.fillMaxSize())
                        AnimatedContent(
                            targetState = idx,
                            transitionSpec = {
                                (slideInVertically(tween(320)) { h -> h * dir } + fadeIn(tween(200))) togetherWith
                                    (slideOutVertically(tween(320)) { h -> -h * dir } + fadeOut(tween(220)))
                            }, label = "short",
                        ) { i ->
                            // The cover shows while the next video loads, then fades to the video.
                            val showCover = loading || cur?.key != l.getOrNull(i)?.key
                            if (showCover) AsyncImage(l.getOrNull(i)?.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Box(Modifier.fillMaxSize())
                        }
                        if (paused) Icon(Icons.Rounded.PlayArrow, "Tiếp tục", Modifier.align(Alignment.Center).size(76.dp)
                            .background(Color(0x80000000), CircleShape).padding(14.dp), tint = Color.White)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.62f to Color.Transparent, 1f to Color(0xD9000000))))
                        // Channel + title over the bottom of the video, like the YouTube app.
                        Column(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, bottom = 22.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(32.dp).clip(CircleShape).background(Nx.Violet), contentAlignment = Alignment.Center) {
                                    Text(it?.author?.trim()?.firstOrNull()?.uppercase() ?: "", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
                                }
                                Spacer(Modifier.width(10.dp))
                                Text("@" + (it?.author ?: "").replace(" ", ""), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(it?.title ?: "", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = Color.White,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        // Playback progress along the bottom edge.
                        var frac by remember { mutableStateOf(0f) }
                        LaunchedEffect(idx) { while (true) { val p = PlayerManager.exo; frac = if (p.duration > 0) p.currentPosition.toFloat() / p.duration else 0f; kotlinx.coroutines.delay(200) } }
                        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x40FFFFFF))) {
                            Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
                        }
                    }
                    // Right rail: round actions with their names, like YouTube Shorts.
                    Column(Modifier.padding(start = 20.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        ShortAction(if (liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt, if (liked) "Đã thích" else "Thích", active = liked)
                        ShortAction(Icons.Rounded.Person, "Kênh")
                        ShortAction(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (paused) "Phát" else "Dừng")
                    }
                }
                // Far right: previous / next, as on YouTube for TV.
                Column(Modifier.align(Alignment.CenterEnd).padding(end = 48.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowUp, "Trước", Modifier.size(52.dp).background(Color(if (idx > 0) 0x33FFFFFF else 0x14FFFFFF), CircleShape).padding(10.dp),
                        tint = if (idx > 0) Color.White else Color(0x55FFFFFF))
                    Icon(Icons.Rounded.KeyboardArrowDown, "Tiếp", Modifier.size(52.dp).background(Color(if (idx < l.lastIndex) 0x33FFFFFF else 0x14FFFFFF), CircleShape).padding(10.dp),
                        tint = if (idx < l.lastIndex) Color.White else Color(0x55FFFFFF))
                }
            }
        }
    }
}

/** One round button of the Shorts rail (remote: ► like, ◄ channel, OK pause / play). */
@Composable
private fun ShortAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, Modifier.size(56.dp).background(if (active) Color.White else Color(0x2EFFFFFF), CircleShape).padding(14.dp),
            tint = if (active) Color.Black else Color.White)
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = C.Text)
    }
}
