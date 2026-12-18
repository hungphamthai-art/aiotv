package vn.songtv.app.ui

import androidx.compose.foundation.layout.widthIn
import vn.aio.core.designsystem.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import androidx.compose.material.icons.rounded.Bookmark
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.data.Library
import vn.songtv.app.player.PlayerManager
import kotlin.math.PI
import kotlin.math.sin

/** The brand mark: gradient circle with three sound waves. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val d = this.size.minDimension
        drawCircle(Brush.linearGradient(listOf(C.Violet, C.Cyan), Offset(0f, d), Offset(d, 0f)))
        listOf(Triple(0.56f, 0.075f, -0.20f), Triple(0.46f, 0.065f, 0f), Triple(0.34f, 0.055f, 0.20f)).forEach { (w, amp, y) ->
            val p = Path()
            val x0 = d / 2 - d * w / 2
            for (k in 0..40) {
                val t = k / 40f
                val x = x0 + d * w * t
                val yy = d / 2 + d * y - d * amp * sin(t * 2 * PI).toFloat()
                if (k == 0) p.moveTo(x, yy) else p.lineTo(x, yy)
            }
            drawPath(p, Color.White, style = Stroke(width = d * 0.075f, cap = StrokeCap.Round))
        }
    }
}

/** Small "now playing" pill shown while browsing. */
@UnstableApi
@Composable
fun MiniPlayer(modifier: Modifier = Modifier) {
    val item by PlayerManager.current.collectAsState()
    val playing by PlayerManager.isPlaying.collectAsState()
    val audio by PlayerManager.audioOnly.collectAsState()
    val it = item ?: return
    if (!audio || !vn.songtv.app.data.Prefs.miniPlayer) return
    val pal by vn.songtv.app.player.MusicTheme.current.collectAsState()
    val accent = androidx.compose.animation.animateColorAsState(pal.accent, androidx.compose.animation.core.tween(900), label = "mp").value
    // Progress (polled; cheap) and a tiny live spectrum (only when real audio is measured).
    var progress by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var frame by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val vis = vn.songtv.app.data.Prefs.visualizer && vn.songtv.app.data.Prefs.perfMode < 2
    androidx.compose.runtime.DisposableEffect(vis) { if (vis) vn.songtv.app.player.AudioSpectrum.acquire(); onDispose { if (vis) vn.songtv.app.player.AudioSpectrum.release() } }
    androidx.compose.runtime.LaunchedEffect(it.key) {
        while (true) {
            val d = PlayerManager.exo.duration
            progress = if (d > 0) (PlayerManager.exo.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            kotlinx.coroutines.delay(500)
        }
    }
    if (vis) androidx.compose.runtime.LaunchedEffect(Unit) { while (true) androidx.compose.runtime.withFrameNanos { t -> vn.songtv.app.player.AudioSpectrum.decay(); frame = t } }
    // Compact "now playing" for the TOP bar: one press Up reaches it. Left part opens the player,
    // the round button pauses / plays; a thin line under it shows the song's progress.
    Row(modifier.height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            onClick = { Nav.openPlayer() },
            modifier = Modifier.height(40.dp),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0x26FFFFFF), contentColor = C.Text, focusedContainerColor = Color.White, focusedContentColor = Color.Black),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        ) {
            Box {
                Row(Modifier.padding(start = 4.dp, end = 12.dp).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(it.thumb ?: thumbFor(it), null, Modifier.size(30.dp).clip(RoundedCornerShape(15.dp)), contentScale = ContentScale.Crop)
                    if (vis) androidx.compose.foundation.Canvas(Modifier.padding(start = 8.dp).size(16.dp, 16.dp)) {
                        frame
                        val b = vn.songtv.app.player.AudioSpectrum.bands
                        for (k in 0 until 4) {
                            val v = maxOf(b[k * 5], 0.08f)
                            val h = size.height * v
                            drawRoundRect(accent, androidx.compose.ui.geometry.Offset(k * 4.2f * density, size.height - h), androidx.compose.ui.geometry.Size(2.8f * density, h), androidx.compose.ui.geometry.CornerRadius(1.4f * density))
                        }
                    }
                    Text(it.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp).widthIn(max = 170.dp))
                }
                Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp).fillMaxWidth().height(2.dp).background(Color(0x22FFFFFF))) {
                    Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(accent))
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        RoundIcon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, { PlayerManager.togglePlay() }, size = 38.dp)
    }
}

/** Long-press menu for an item. */
@UnstableApi
@Composable
fun ItemMenu() {
    val item = Nav.menuFor.value ?: return
    val close = { Nav.menuFor.value = null }
    Dialog(onDismissRequest = close) {
        Column(
            Modifier.width(460.dp).clip(RoundedCornerShape(20.dp)).background(C.Surface).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(item.thumb ?: thumbFor(item), null, Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = C.Text)
                    Text(item.author, style = MaterialTheme.typography.bodySmall, color = C.Text2, maxLines = 1)
                }
            }
            Spacer(Modifier.height(6.dp))
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
            if (item.isTitle) {
                MenuEntry(Icons.Rounded.PlayArrow, "Thông tin", Modifier.focusRequester(first)) { close(); Nav.open(item) }
                val wl = Library.inWatchlist(item)
                MenuEntry(Icons.Rounded.Bookmark, if (wl) "Xoá khỏi Danh sách của tôi" else "Thêm vào Danh sách của tôi") { Library.toggleWatchlist(item); close() }
            } else if (item.isStream) {
                MenuEntry(Icons.Rounded.PlaylistPlay, "Phát tiếp theo", Modifier.focusRequester(first)) { PlayerManager.playNext(item); Nav.toast.value = "Sẽ phát tiếp theo"; close() }
                MenuEntry(Icons.AutoMirrored.Rounded.PlaylistAdd, "Thêm vào hàng chờ") { PlayerManager.addToQueue(item); Nav.toast.value = "Đã thêm vào hàng chờ"; close() }
                if (item.kind == Kind.VIDEO) MenuEntry(Icons.Rounded.Headphones, "Chỉ nghe âm thanh") { PlayerManager.play(listOf(item), 0, audio = true); close(); Nav.go(Screen.NowPlaying) }
                else MenuEntry(Icons.Rounded.Videocam, "Xem video") { PlayerManager.play(listOf(item), 0, audio = false); close(); Nav.go(Screen.Video) }
                MenuEntry(Icons.AutoMirrored.Rounded.QueueMusic, "Bắt đầu radio") { PlayerManager.play(listOf(item.copy(kind = Kind.SONG)), 0, audio = true, radio = true); close(); Nav.go(Screen.NowPlaying) }
                val fav = Library.isFavorite(item)
                MenuEntry(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (fav) "Bỏ thích" else "Thích") { Library.toggleFavorite(item); close() }
                if (item.kind == Kind.VIDEO) {
                    val wl = Library.inWatchlist(item)
                    MenuEntry(Icons.Rounded.Bookmark, if (wl) "Xoá khỏi Xem sau" else "Lưu vào Xem sau") { Library.toggleWatchlist(item); close() }
                }
                item.authorUrl?.let { au ->
                    MenuEntry(Icons.Rounded.Person, "Đi tới kênh") {
                        close(); Nav.go(Screen.Channel(Item(au, item.author, kind = if (item.kind == Kind.SONG) Kind.ARTIST else Kind.CHANNEL)))
                    }
                }
            } else {
                MenuEntry(Icons.Rounded.PlayArrow, "Mở", Modifier.focusRequester(first)) { close(); Nav.open(item) }
                if (item.kind == Kind.PLAYLIST || item.kind == Kind.ALBUM) {
                    val saved = Library.isSaved(item)
                    MenuEntry(Icons.Rounded.LibraryMusic, if (saved) "Xoá khỏi thư viện" else "Lưu vào thư viện") { Library.toggleSaved(item); close() }
                } else {
                    val f = Library.isFollowing(item.url)
                    MenuEntry(Icons.Rounded.Subscriptions, if (f) "Bỏ theo dõi" else "Theo dõi") { Library.toggleFollow(item); close() }
                }
            }
        }
    }
}

@Composable
private fun MenuEntry(icon: ImageVector, text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = C.Text,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(22.dp)); Spacer(Modifier.width(16.dp))
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@UnstableApi
@Composable
fun Toast(modifier: Modifier = Modifier) {
    val sb by PlayerManager.skippedToast.collectAsState()
    LaunchedEffect(sb) { if (sb != null) { Nav.toast.value = sb; PlayerManager.skippedToast.value = null } }
    val msg = Nav.toast.value
    LaunchedEffect(msg) { if (msg != null) { delay(2500); Nav.toast.value = null } }
    AnimatedVisibility(msg != null, modifier, enter = fadeIn() + slideInVertically(), exit = fadeOut() + slideOutVertically()) {
        Text(
            msg ?: "", style = MaterialTheme.typography.titleSmall, color = Color.Black,
            modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White).padding(horizontal = 22.dp, vertical = 12.dp)
        )
    }
}

@Suppress("unused")
private val unusedFill = Modifier.fillMaxWidth()
