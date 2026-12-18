package vn.songtv.app.ui.screens

import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import vn.aio.core.data.Library
import vn.aio.core.designsystem.*
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.formatCount
import vn.aio.core.model.formatDuration
import vn.aio.core.model.Row as DataRow
import vn.songtv.app.ui.Nav

/** Where the viewer was on each YouTube page (scroll, row, card), so Back from a video returns there. */
internal object YtPlace {
    data class Spot(val first: Int, val offset: Int, val row: Int, val col: Int, val rowFirst: Int)
    val spots = HashMap<String, Spot>()
}

/** YouTube-app look (not Netflix): no hero, big 16:9 thumbnails, title + channel + views under each. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YouTubeRows(incoming: List<DataRow>, progressRowTitle: String?, header: (@Composable () -> Unit)? = null) {
    val progress by Library.progress.collectAsState()
    // Fresh rows arriving while the viewer is already moving through the saved ones must not pull
    // the rug: the row in focus (and those above it) stay as they are, only rows further down are
    // replaced. Swapping everything lost the focused card (Down did nothing) and re-laid the list.
    var focusedRowRef by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    var rows by remember { mutableStateOf(incoming) }
    LaunchedEffect(incoming) {
        val f = focusedRowRef
        rows = if (f < 0 || rows.isEmpty()) incoming else {
            val keep = rows.take(f + 2)
            val ids = keep.map { it.id }.toHashSet()
            keep + incoming.filter { it.id !in ids }
        }.distinctBy { it.id + "|" + it.title } // list keys must stay unique
    }
    // Same fix as the film rows: the column never scrolls by itself on focus (the default fired for
    // the row AND the card, so rows overshot and bounced); one explicit scroll puts the focused row
    // at the top instead. Moving left / right inside a row never moves the column.
    val placeKey = incoming.firstOrNull()?.id.orEmpty()
    val saved = remember(placeKey) { YtPlace.spots[placeKey] }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(saved?.first ?: 0, saved?.offset ?: 0)
    val scope = rememberCoroutineScope()
    // "Tải thêm video" at the end of each row: what was appended, and which row is loading.
    val extra = remember(placeKey) { androidx.compose.runtime.mutableStateMapOf<String, List<Item>>() }
    var loadingRow by remember { mutableStateOf<String?>(null) }
    var focusedRow by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    LaunchedEffect(Unit) { snapshotFlow { focusedRow }.collect { focusedRowRef = it } }
    LaunchedEffect(Unit) {
        var first = true
        vn.songtv.app.ui.Chrome.toTop.collect { if (first) first = false else { focusedRow = -1; runCatching { listState.animateScrollToItem(0) } } }
    }
    var focusedCol by remember { androidx.compose.runtime.mutableIntStateOf(saved?.col ?: 0) }
    val rowFirsts = remember { HashMap<Int, Int>() }
    val restore = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.DisposableEffect(placeKey) {
        onDispose {
            vn.songtv.app.player.Preview.stop()
            if (focusedRow >= 0) YtPlace.spots[placeKey] = YtPlace.Spot(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset,
                focusedRow, focusedCol, rowFirsts[focusedRow] ?: 0)
        }
    }
    // Back from a video: focus the card that was opened.
    androidx.compose.runtime.LaunchedEffect(placeKey) {
        if (saved == null) return@LaunchedEffect
        repeat(30) {
            // The viewer already moved elsewhere: stop pulling focus back (it ate their key presses).
            if (focusedRow >= 0 && focusedRow != saved.row) return@LaunchedEffect
            if (runCatching { restore.requestFocus(); true }.getOrDefault(false) && focusedRow == saved.row) return@LaunchedEffect
            kotlinx.coroutines.delay(30)
        }
    }
    val leadPx = with(LocalDensity.current) { 8.dp.toPx() }
    androidx.compose.runtime.LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { focusedRow }.collect { r ->
            if (r < 0) return@collect
            // List items = the optional header ("Làm mới đề xuất") + one per row.
            val i = r + if (header != null) 1 else 0
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
            if (info == null) listState.scrollToItem(i)
            else {
                val d = info.offset - leadPx
                if (kotlin.math.abs(d) > 1f) listState.animateScrollBy(d, tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides NoScroll) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(top = 8.dp, bottom = 320.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (header != null) item(key = "header") {
                Box(Modifier.onFocusChanged { if (it.hasFocus) { focusedRow = -1; scope.launch { listState.animateScrollToItem(0) } } }) { header() }
            }
            itemsIndexed(rows, key = { _, r -> r.id + "|" + r.title }) { ri, row ->
                Column(Modifier.onFocusChanged { if (it.hasFocus) focusedRow = ri }) {
                    Text(row.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                        color = C.Text, modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
                    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPivot(48.dp)) {
                        val rowState = androidx.compose.foundation.lazy.rememberLazyListState(if (saved?.row == ri) saved.rowFirst else 0)
                        LaunchedEffect(rowState) { snapshotFlow { rowState.firstVisibleItemIndex }.collect { rowFirsts[ri] = it } }
                        LazyRow(Modifier.focusRestorer(), state = rowState, contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            val rowItems = row.items + extra[row.id].orEmpty()
                            itemsIndexed(rowItems, key = { i, it -> it.url + i }) { i, it ->
                                val p = if (row.title == progressRowTitle) progress[it.key]?.fraction ?: -1f else -1f
                                val m = Modifier.onFocusChanged { f -> if (f.isFocused) focusedCol = i }
                                    .then(if (saved != null && saved.row == ri && saved.col == i) Modifier.focusRequester(restore) else Modifier)
                                val rec = isRecRow(row.id)
                                if (rec) LaunchedEffect(it.key) { vn.aio.core.data.Interests.impression() }
                                if (row.id.endsWith("youtube:shorts")) ShortCard(it, m) {
                                    // Open the Shorts player starting at this one.
                                    Cache.put("shorts", listOf(DataRow("Shorts", row.items.drop(i) + row.items.take(i), id = "youtube:shorts")))
                                    Nav.go(vn.songtv.app.ui.Screen.Shorts)
                                }
                                else if (it.kind == Kind.VIDEO) YtCard(it, p, {
                                    vn.songtv.app.player.Preview.stop()
                                    if (isRecRow(row.id)) { vn.aio.core.data.Interests.click(); vn.songtv.app.player.PlayerManager.fromRecommendation += it.key }
                                    Nav.open(it, rowItems, i)
                                }, { Nav.menuFor.value = it }, m, preview = !it.isLive)
                                else Box(m) { MediaCard(it, onClick = { Nav.open(it, row.items, i) }, onLong = { Nav.menuFor.value = it }) }
                            }
                            if (!row.id.endsWith("youtube:shorts") && rowItems.any { it.kind == Kind.VIDEO }) item(key = "more") {
                                LoadMoreCard(loading = loadingRow == row.id) {
                                    if (loadingRow == null) scope.launch {
                                        loadingRow = row.id
                                        val more = moreLike(rowItems)
                                        if (more.isEmpty()) Nav.toast.value = "Chưa tìm thêm được video mới"
                                        extra[row.id] = extra[row.id].orEmpty() + more
                                        loadingRow = null
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun YtCard(item: Item, progress: Float, onClick: () -> Unit, onLong: () -> Unit, modifier: Modifier = Modifier, preview: Boolean = false) {
    val focused = remember { mutableStateOf(false) }
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val ring = with(LocalDensity.current) { 3.dp.toPx() }
    // While its preview plays the card stays at its normal size: the video surface does not
    // follow the zoom, so a zoomed card showed the picture shifted inside its frame.
    val showing by vn.songtv.app.player.Preview.showing.collectAsState()
    val previewing = preview && showing == item.key
    LaunchedEffect(focused.value, previewing) {
        val t = if (focused.value && !previewing) 1.05f else 1f
        if (Motion.focusMs == 0) scale.snapTo(t) else scale.animateTo(t, tween(Motion.focusMs))
    }
    Column(modifier.width(296.dp)) {
        Surface(
            onClick = onClick, onLongClick = onLong,
            modifier = Modifier.size(296.dp, 166.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .onFocusChanged { if (it.isFocused != focused.value) focused.value = it.isFocused }
                .drawWithContent {
                    drawContent()
                    if (focused.value) drawRoundRect(Color.White, Offset(ring / 2, ring / 2), Size(size.width - ring, size.height - ring), CornerRadius(12.dp.toPx()), style = Stroke(ring))
                },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            colors = ClickableSurfaceDefaults.colors(containerColor = C.Surface2, focusedContainerColor = C.Surface2),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            glow = ClickableSurfaceDefaults.glow(),
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(thumbFor(item, big = true), item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                // Rest on a video for a moment: it plays right in the card (with sound unless turned off).
                if (preview) CardPreview(item, focused.value)
                val badge = if (item.isLive) "TRỰC TIẾP" else formatDuration(item.duration)
                if (badge.isNotBlank()) Text(badge, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(if (item.isLive) C.Red else Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                if (progress > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(C.Accent))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val title by vn.songtv.app.data.rememberViTitle(item.title)
        Text(title ?: item.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 19.sp), color = C.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(item.author, style = MaterialTheme.typography.labelMedium, color = C.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // No "0 lượt xem" (unknown for items from the account API) and no raw ISO dates.
        val meta = listOfNotNull(if (item.views > 0) "${formatCount(item.views)} lượt xem" else null, vn.aio.core.model.uploadedLabel(item.uploaded)).joinToString(" • ")
        if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelMedium, color = C.Text3, maxLines = 1)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun CardPreview(item: Item, focused: Boolean) {
    if (!vn.songtv.app.data.Prefs.heroTrailer) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var active by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) {
            kotlinx.coroutines.delay(2500)
            active = vn.songtv.app.player.Preview.start(ctx, item)
        } else if (active) { active = false; vn.songtv.app.player.Preview.stop() }
    }
    val showing by vn.songtv.app.player.Preview.showing.collectAsState()
    val visible = active && focused && showing == item.key
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (visible) 1f else 0f, tween(400), label = "pv")
    if (active) androidx.compose.ui.viewinterop.AndroidView(
        factory = { c -> android.view.TextureView(c).also { vn.songtv.app.player.Preview.get(c).setVideoTextureView(it) } },
        modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
        onRelease = { tv -> vn.songtv.app.player.Preview.get(tv.context).clearVideoTextureView(tv) },
    )
}

/** Rows built by the recommendation engine (clicks and impressions are counted for them). */
private fun isRecRow(id: String) = listOf("youtube:foryou", "youtube:similar", "youtube:care", "youtube:missed", "youtube:topic:", "youtube:cat:")
    .any { id.contains(it) }

/** A Short in the YouTube home: tall 9:16 card with its title underneath, like the YouTube app. */
@Composable
private fun ShortCard(item: Item, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(176.dp)) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(176.dp, 313.dp).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
            colors = ClickableSurfaceDefaults.colors(containerColor = C.Surface2, focusedContainerColor = C.Surface2),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(14.dp))),
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(item.thumb ?: thumbFor(item, big = true), item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                // Rest on a Short: it plays in the card too.
                CardPreview(item, focused)
            }
        }
        Spacer(Modifier.height(8.dp))
        val title by vn.songtv.app.data.rememberViTitle(item.title)
        Text(title ?: item.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 18.sp),
            color = if (focused) Color.White else C.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** One row of YouTube videos with the YouTube look (translated titles, views, upload time, preview). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun YtVideoRow(title: String, items: List<Item>, more: (suspend () -> List<Item>)? = null) {
    var list by remember(items) { mutableStateOf(items) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
            color = C.Text, modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPivot(48.dp)) {
            LazyRow(Modifier.focusRestorer(), contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                itemsIndexed(list, key = { i, it -> it.url + i }) { i, it ->
                    if (it.kind == Kind.VIDEO) YtCard(it, -1f, { vn.songtv.app.player.Preview.stop(); Nav.open(it, list, i) }, { Nav.menuFor.value = it }, preview = !it.isLive)
                    else MediaCard(it, onClick = { Nav.open(it, list, i) }, onLong = { Nav.menuFor.value = it })
                }
                item(key = "more") {
                    LoadMoreCard(loading) {
                        if (!loading) scope.launch {
                            loading = true
                            val got = runCatching { more?.invoke() ?: moreLike(list) }.getOrDefault(emptyList())
                            val have = list.map { it.key }.toHashSet()
                            val add = got.filter { it.key !in have }
                            if (add.isEmpty()) Nav.toast.value = "Chưa tìm thêm được video mới"
                            list = list + add; loading = false
                        }
                    }
                }
            }
        }
    }
}

/** More videos in the spirit of a row: around its last videos, ranked for the viewer, no repeats. */
internal suspend fun moreLike(row: List<Item>): List<Item> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    val have = row.map { it.key }.toHashSet()
    val seeds = row.filter { it.kind == Kind.VIDEO }.takeLast(3)
    val pool = seeds.flatMapIndexed { si, s ->
        runCatching { vn.aio.provider.youtube.YouTubeApi.related(s.url) }.getOrDefault(emptyList())
            .mapIndexed { i, it -> vn.aio.core.data.Ranker.Candidate(it, (1.0 - i / 30.0) * (1.0 - si * 0.1), s.title) }
    }
    vn.aio.core.data.Ranker.rank(pool, limit = 20, perChannel = 3, discoveryShare = 0.1, exclude = have).map { it.item }
}

/** The last card of a row: loads more videos into it. */
@Composable
internal fun LoadMoreCard(loading: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(200.dp, 166.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = C.Surface2, focusedContainerColor = Color.White, contentColor = C.Text, focusedContentColor = Color.Black),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.tv.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Refresh, null, Modifier.size(34.dp))
            Spacer(Modifier.height(10.dp))
            Text(if (loading) "Đang tải…" else "Tải thêm video", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        }
    }
}
