package vn.songtv.app.ui.screens

import androidx.compose.ui.focus.onFocusChanged
import vn.aio.core.designsystem.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.aio.core.model.ChannelData
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.data.Library
import vn.aio.core.model.Paged
import vn.aio.core.model.PlaylistData
import vn.aio.core.data.Media
import vn.aio.core.provider.Section
import vn.aio.core.provider.SearchScope
import vn.aio.core.model.Row as DataRow
import vn.aio.core.model.formatCount
import vn.aio.core.model.formatDuration
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.ItemRow
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen

@UnstableApi
@Composable
fun PlaylistScreen(item: Item) {
    val music = item.kind == Kind.ALBUM || item.url.contains("music.youtube.com")
    var data by remember { mutableStateOf<PlaylistData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(item.url, retry) {
        error = null
        runCatching { Media.playlist(item) }.onSuccess { data = it }.onFailure { error = it.message }
    }
    val d = data
    if (d == null) { if (error != null) Message("Không tải được danh sách", error, "Thử lại" to { retry++ }) else Loading(); return }

    var items by remember(d) { mutableStateOf(d.items.items) }
    var more by remember(d) { mutableStateOf(d.items.more) }
    val scope = rememberCoroutineScope()
    val songs = items.filter { it.isStream }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(d) { delay(100); runCatching { playFocus.requestFocus() } }
    val saved by Library.playlists.collectAsState()
    val isSaved = saved.any { it.url == d.item.url }

    Row(Modifier.fillMaxSize()) {
        // Left: cover + actions
        Column(Modifier.width(320.dp).padding(start = 48.dp, top = 36.dp, end = 20.dp)) {
            AsyncImage(
                d.item.thumb ?: songs.firstOrNull()?.let { thumbFor(it) }, null,
                Modifier.size(200.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop
            )
            Spacer(Modifier.height(22.dp))
            Text(d.item.title, style = MaterialTheme.typography.headlineMedium, color = C.Text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(listOf(if (music) "Album" else "Playlist", d.item.author, if (d.item.count > 0) "${d.item.count} bài" else "")
                .filter { it.isNotBlank() }.joinToString(" • "), style = MaterialTheme.typography.bodyMedium, color = C.Text2)
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Phát", { if (songs.isNotEmpty()) { PlayerManager.play(songs, 0, audio = music); Nav.go(if (music) Screen.NowPlaying else Screen.Video) } else Nav.toast.value = "Danh sách này chưa có video phát được" },
                    Modifier.focusRequester(playFocus), icon = Icons.Rounded.PlayArrow, primary = true)
                Pill("", { if (songs.isNotEmpty()) { PlayerManager.play(songs.shuffled(), 0, audio = music); Nav.go(if (music) Screen.NowPlaying else Screen.Video) } }, icon = Icons.Rounded.Shuffle)
                Pill("", { Library.toggleSaved(d.item); Nav.toast.value = if (!isSaved) "Đã lưu vào thư viện" else "Đã xoá khỏi thư viện" },
                    icon = if (isSaved) Icons.Rounded.Check else Icons.Rounded.LibraryAdd)
            }
        }
        // Right: track list
        LazyColumn(Modifier.weight(1f).fillMaxSize(), contentPadding = PaddingValues(top = 40.dp, bottom = 120.dp, end = 48.dp)) {
            itemsIndexed(items, key = { i, it -> "${it.url}#$i" }) { i, it ->
                TrackRow(i + 1, it) {
                    val idx = songs.indexOf(it).coerceAtLeast(0)
                    PlayerManager.play(songs, idx, audio = music)
                    Nav.go(if (music) Screen.NowPlaying else Screen.Video)
                }
                if (i >= items.size - 6) {
                    val m = more
                    if (m != null) LaunchedEffect(items.size) {
                        more = null
                        scope.launch {
                            runCatching { m() }.onSuccess { p: Paged -> items = items + p.items; more = p.more }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrackRow(n: Int, item: Item, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        onLongClick = { Nav.menuFor.value = item },
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = C.Text,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$n", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(36.dp).alpha(0.6f))
            AsyncImage(
                if (item.kind == Kind.VIDEO) thumbFor(item) else item.thumb, null,
                Modifier.size(if (item.kind == Kind.VIDEO) 96.dp else 54.dp, 54.dp).clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop,
            )
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.author, style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.alpha(0.65f))
            }
            Text(formatDuration(item.duration), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.alpha(0.6f))
        }
    }
}

@UnstableApi
@Composable
fun ChannelScreen(item: Item) {
    val music = item.kind == Kind.ARTIST
    var data by remember { mutableStateOf<ChannelData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(item.url, retry) {
        error = null
        runCatching { Media.channel(item) }.onSuccess { data = it }.onFailure { error = it.message }
    }
    val d = data
    if (d == null) { if (error != null) Message("Không tải được kênh", error, "Thử lại" to { retry++ }) else Loading(); return }
    val channels by Library.channels.collectAsState()
    val following = channels.any { it.url == d.item.url }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(d) { delay(100); runCatching { firstFocus.requestFocus() } }
    val videos = d.videos.items
    // Back while browsing the channel's rows: first back to the top (its header and buttons),
    // only then out of the channel.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = rememberCoroutineScope()
    var atTop by remember { mutableStateOf(true) }
    androidx.activity.compose.BackHandler(enabled = !atTop) {
        scope.launch { listState.animateScrollToItem(0); runCatching { firstFocus.requestFocus() }; atTop = true }
    }

    LazyColumn(Modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40 },
        state = listState, contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            Box(Modifier.fillMaxWidth().height(300.dp)) {
                if (d.banner != null) {
                    AsyncImage(d.banner, null, Modifier.fillMaxSize().alpha(0.55f), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, C.Bg))))
                }
                Row(Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(d.item.thumb, null, Modifier.size(120.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                    Column(Modifier.padding(start = 28.dp)) {
                        Text(d.item.title, style = MaterialTheme.typography.displaySmall, color = C.Text)
                        if (d.item.count > 0) Text("${formatCount(d.item.count)} người đăng ký", style = MaterialTheme.typography.bodyLarge, color = C.Text2)
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (videos.isNotEmpty()) Pill(if (music) "Phát ngẫu nhiên" else "Phát tất cả", {
                                val list = if (music) videos.shuffled() else videos
                                PlayerManager.play(list, 0, audio = music)
                                Nav.go(if (music) Screen.NowPlaying else Screen.Video)
                            }, Modifier.focusRequester(firstFocus), icon = if (music) Icons.Rounded.Shuffle else Icons.Rounded.PlayArrow, primary = true)
                            Pill(if (following) "Đã theo dõi" else "Theo dõi", { Library.toggleFollow(d.item) },
                                icon = if (following) Icons.Rounded.Check else Icons.Rounded.Subscriptions, selected = following)
                        }
                    }
                }
            }
        }
        if (videos.isNotEmpty()) item {
            // YouTube channels: same cards as the YouTube home (titles in Vietnamese, views, time).
            if (music) ItemRow(DataRow("Bài hát & video", videos), onOpen = { it, list, i -> Nav.open(it, list, i) }, onLong = { Nav.menuFor.value = it })
            else {
                // "Tải thêm video": the channel's older uploads, page by page.
                val pager = remember(d) { arrayOf(d.videos.more) }
                fun fill(l: List<vn.aio.core.model.Item>) = l.map { v -> if (v.author.isBlank()) v.copy(author = d.item.title, authorUrl = d.item.url) else v }
                YtVideoRow("Video mới nhất", fill(videos), more = pager[0]?.let { _ ->
                    suspend {
                        val p = pager[0]?.invoke()
                        pager[0] = p?.more
                        fill(p?.items.orEmpty())
                    }
                })
            }
        }
        if (d.playlists.isNotEmpty()) item { ItemRow(DataRow(if (music) "Album & đĩa đơn" else "Danh sách phát", d.playlists), onOpen = { it, _, _ -> Nav.open(it) }, onLong = { Nav.menuFor.value = it }) }
        if (videos.isEmpty() && d.playlists.isEmpty()) item { Box(Modifier.height(300.dp)) { Message("Kênh chưa có nội dung") } }
    }
}
