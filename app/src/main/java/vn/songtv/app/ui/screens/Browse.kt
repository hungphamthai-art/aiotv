package vn.songtv.app.ui.screens

import vn.songtv.app.data.Prefs
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.border
import vn.aio.core.designsystem.*
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.animateScrollBy
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.data.Library
import vn.aio.core.data.Media
import vn.aio.core.provider.Section
import vn.aio.core.provider.SearchScope
import vn.aio.core.model.Row as DataRow
import vn.aio.core.model.formatCount
import vn.aio.core.model.formatDuration
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.Chrome
import vn.songtv.app.ui.ContentRow
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen

/** In-memory cache so going back to a tab doesn't reload it. */
object Cache {
    private val rows = HashMap<String, Pair<Long, List<DataRow>>>()
    private val pages = HashMap<String, Int>()
    fun get(key: String) = rows[key]?.takeIf { System.currentTimeMillis() - it.first < 20 * 60_000 }?.second
    fun put(key: String, v: List<DataRow>, nextPage: Int = 1) { rows[key] = System.currentTimeMillis() to v; pages[key] = nextPage }
    fun nextPage(key: String) = if (get(key) == null) 1 else pages[key] ?: 1
    fun clear() { rows.clear(); pages.clear() }
    /** Bumped when outside data changed (e.g. Stremio history imported): open screens reload. */
    val generation = kotlinx.coroutines.flow.MutableStateFlow(0)
    fun invalidate() { clear(); generation.value++ }
}

@Composable
fun SplashScreen() {
    var start by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        start = true
        // Warm the area used last time, so it opens instantly after the start screen.
        val (key, sec) = when (vn.songtv.app.ui.Mode.of(vn.songtv.app.data.Prefs.lastMode)) {
            vn.songtv.app.ui.Mode.CINEMA -> "home" to Section.HOME
            vn.songtv.app.ui.Mode.YOUTUBE -> "youtube" to Section.YOUTUBE
            vn.songtv.app.ui.Mode.LIVE -> "live" to Section.LIVE_TV
        }
        if (Cache.get(key) == null) runCatching { Cache.put(key, Media.section(sec)) }
    }
    val s by animateFloatAsState(if (start) 1f else 0.82f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessVeryLow), label = "s")
    val a by animateFloatAsState(if (start) 1f else 0f, tween(600), label = "a")
    Box(
        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF2A0A10), C.Bg), radius = 1200f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.graphicsLayer { scaleX = s; scaleY = s; alpha = a }, horizontalAlignment = Alignment.CenterHorizontally) {
            AioWordmark(72)
            Spacer(Modifier.height(10.dp))
            Text("ONE APP. ALL ENTERTAINMENT.", style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp), color = C.Text2)
        }
    }
}

/** What the hero shows; read only by the hero, so focus changes never recompose the rows. */
@Stable
class HeroState {
    var item by mutableStateOf<Item?>(null)
    var pending by mutableStateOf<Item?>(null)
    /** true while focus is on the top bar or the hero buttons (big hero, rows pushed down). */
    var atTop by mutableStateOf(true)
}

/**
 * Netflix-style browse page: a full-screen backdrop of the focused title, its title, details and
 * actions on the left, and rows of artwork underneath with the focused row pinned in place.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Browse(
    cacheKey: String,
    load: suspend (page: Int) -> List<DataRow>,
    empty: String = "Chưa có nội dung",
    progressRowTitle: String? = null,
    /** false = YouTube-app look (no hero) */
    hero: Boolean = true,
) {
    var reload by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(Cache.get(cacheKey)) }
    val gen by Cache.generation.collectAsState()
    var seenGen by remember { mutableIntStateOf(gen) }
    LaunchedEffect(gen) { if (gen != seenGen) { seenGen = gen; reload++ } }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) {
        if (rows == null || reload > 0) {
            error = null
            runCatching { load(0) }.onSuccess { rows = it; Cache.put(cacheKey, it) }.onFailure { error = it.message ?: "Lỗi mạng" }
        }
        // Later pages: appended underneath while the viewer looks at the first rows.
        var page = Cache.nextPage(cacheKey)
        while (rows != null && page <= minOf(Media.MAX_PAGES, vn.aio.core.designsystem.Motion.extraPages)) {
            val more = runCatching { load(page) }.getOrDefault(emptyList())
            page++
            val cur = rows ?: break
            val fresh = more.filter { m -> cur.none { it.id == m.id || it.title == m.title } }
            if (fresh.isNotEmpty()) rows = cur + fresh
            Cache.put(cacheKey, rows!!, page)
        }
    }
    val r = rows
    when {
        r == null && error != null -> Box(Modifier.padding(top = 76.dp)) { Message("Không tải được", error, "Thử lại" to { reload++ }) }
        r == null -> Loading()
        r.isEmpty() -> Box(Modifier.padding(top = 76.dp)) { Message(empty) }
        else -> if (hero) HeroBrowse(r, progressRowTitle) else YouTubeRows(r, progressRowTitle)
    }
}

@OptIn(ExperimentalFoundationApi::class, kotlinx.coroutines.FlowPreview::class)
@Composable
private fun HeroBrowse(rows: List<DataRow>, progressRowTitle: String?) {
    val hero = remember { HeroState().apply { item = rows.firstOrNull { r -> r.items.any { it.isTitle } }?.items?.firstOrNull { it.isTitle } ?: rows.first().items.first() } }
    // Debounce: fast D-pad movement doesn't reload the backdrop for every card passed over.
    LaunchedEffect(Unit) {
        snapshotFlow { hero.pending }.debounce(220).collect { if (it != null) hero.item = it }
    }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(120); runCatching { playFocus.requestFocus() } }
    LaunchedEffect(Unit) { snapshotFlow { hero.atTop }.collect { Chrome.navHidden.value = !it } }
    // Titles from a watch history (e.g. Stremio) often lack description/backdrop: fill them in.
    LaunchedEffect(Unit) {
        snapshotFlow { hero.item }.collectLatest { it ->
            if (it != null && it.isTitle && (it.description == null || it.backdrop == null)) {
                val full = Media.enrich(it)
                if (hero.item?.key == full.key && full != it) hero.item = full
            }
        }
    }

    // Hero slots have FIXED heights (see HeroInfo): description ends at 216 dp, buttons at 268 dp.
    val rowsTop by animateDpAsState(if (hero.atTop) 288.dp else 232.dp, tween(320), label = "rows")
    // Vertical movement is driven by ONE explicit scroll to the focused row (row title 24 dp below
    // the hero edge). The default bring-into-view is switched off for the column: it fired twice
    // per move (row + card) and made rows overshoot and bounce back.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var focusedRow by remember { mutableIntStateOf(-1) }
    val leadPx = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.toPx() }
    LaunchedEffect(listState) {
        snapshotFlow { focusedRow }.collectLatest { i ->
            if (i < 0) return@collectLatest
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
            if (info == null) listState.scrollToItem(i)
            else {
                val d = info.offset - leadPx
                if (kotlin.math.abs(d) > 1f) listState.animateScrollBy(d, tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            }
        }
    }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        // Backdrop + scrims are cached in one offscreen layer: one texture per frame instead of a
        // full-screen image and two full-screen gradients (matters at 4K).
        Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
            HeroBackdrop(hero)
        }
        val trailerOn = HeroTrailer(hero)
        HeroInfo(hero, playFocus)
        HeroCorner(hero, trailerOn, Modifier.align(Alignment.TopEnd).padding(top = rowsTop - 46.dp, end = 48.dp))
        Box(
            Modifier.fillMaxSize()
                .offset { IntOffset(0, rowsTop.roundToPx()) }
                .onFocusChanged { if (it.hasFocus) hero.atTop = false }
        ) {
            androidx.compose.runtime.CompositionLocalProvider(LocalBringIntoViewSpec provides NoScroll) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 420.dp),
                    // room for the focused card's zoom, so it never covers the next row's title
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    itemsIndexed(rows, key = { _, r -> r.id + "|" + r.title }) { idx, row ->
                        Box(Modifier.onFocusChanged { if (it.hasFocus) focusedRow = idx }) {
                            ContentRow(
                                row,
                                onOpen = { item, list, i -> Nav.open(item, list, i) },
                                onFocusItem = { hero.pending = it },
                                showProgress = row.title == progressRowTitle,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Netflix-style moving hero: when a title with a trailer stays in the hero for 2.5 s, its trailer
 * plays muted over the backdrop (720p at most, second player, released when leaving the screen).
 * Off in "Mượt nhất" mode or when disabled in Settings. Returns true while it is visible.
 */
@UnstableApi
@Composable
private fun HeroTrailer(hero: HeroState): Boolean {
    val ctx = LocalContext.current
    val item = hero.item
    var showing by remember { mutableStateOf(false) }
    val enabled = Prefs.heroTrailer && vn.aio.core.designsystem.Motion.level != 3
    val player = remember {
        androidx.media3.exoplayer.ExoPlayer.Builder(ctx).build().apply { volume = 0f; repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF }
    }
    DisposableEffect(Unit) {
        val l = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() { showing = true }
            override fun onPlaybackStateChanged(state: Int) { if (state == androidx.media3.common.Player.STATE_ENDED) showing = false }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { showing = false }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    LaunchedEffect(item?.key, enabled) {
        showing = false
        player.stop(); player.clearMediaItems()
        if (!enabled || item == null || !item.isTitle) return@LaunchedEffect
        delay(2500)
        // Catalog entries rarely carry the trailer; the title's details (Cinemeta meta) usually do.
        val yt = item.trailerYt ?: runCatching { Media.details(item).let { d -> d.item.trailerYt ?: d.trailers.firstOrNull() } }.getOrNull()
            ?: return@LaunchedEffect
        runCatching {
            val si = vn.aio.provider.youtube.YouTubeApi.stream("https://www.youtube.com/watch?v=$yt")
            val md = androidx.media3.common.MediaItem.Builder().setMediaId(yt).build()
            val choice = vn.songtv.app.player.Resolver.build(si, false, 720, md)
            player.setMediaSource(choice.source)
            player.prepare(); player.playWhenReady = true
        }
    }
    val alpha by animateFloatAsState(if (showing) 1f else 0f, tween(700), label = "trailer")
    if (enabled) androidx.compose.ui.viewinterop.AndroidView(
        factory = { c -> android.view.TextureView(c).also { player.setVideoTextureView(it) } },
        modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.drawWithCache {
            // same scrims over the moving picture so the text stays readable
            val left = Brush.horizontalGradient(0f to C.Bg, 0.30f to C.Bg.copy(alpha = 0.85f), 0.60f to Color.Transparent)
            val bottom = Brush.verticalGradient(0.5f to Color.Transparent, 0.8f to C.Bg.copy(alpha = 0.92f), 1f to C.Bg)
            onDrawWithContent { drawContent(); drawRect(left); drawRect(bottom) }
        },
    )
    return showing
}

/** Column does not scroll by itself on focus; HeroBrowse scrolls it explicitly. */
@OptIn(ExperimentalFoundationApi::class)
private object NoScroll : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

@Composable
private fun HeroBackdrop(hero: HeroState) {
    val ctx = LocalContext.current
    val item = hero.item
    val url = item?.let { backdropOf(it) }
    Crossfade(url, animationSpec = tween(vn.aio.core.designsystem.Motion.backdropFadeMs), label = "bd", modifier = Modifier.fillMaxSize()) { u ->
        if (u != null) AsyncImage(
            // Decoded at 1280×720 whatever the TV resolution: plenty behind scrims, 4× less memory than 4K.
            model = remember(u) { ImageRequest.Builder(ctx).data(u).size(vn.aio.core.designsystem.Motion.backdropW, vn.aio.core.designsystem.Motion.backdropH).crossfade(false).build() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
        )
    }
    // Scrims: left→right and bottom→top, so text and rows always read clearly.
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val left = Brush.horizontalGradient(0f to C.Bg, 0.32f to C.Bg.copy(alpha = 0.88f), 0.62f to C.Bg.copy(alpha = 0.15f), 1f to Color.Transparent)
            val bottom = Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Transparent, 0.72f to C.Bg.copy(alpha = 0.92f), 1f to C.Bg)
            onDrawBehind { drawRect(left); drawRect(bottom) }
        }
    )
}

private fun backdropOf(it: Item): String? = when {
    it.url.startsWith("iptv:") -> null
    it.isTitle -> it.backdrop ?: it.thumb
    it.kind == Kind.VIDEO -> thumbFor(it, big = true)
    else -> it.thumb ?: thumbFor(it, big = true)
}

@UnstableApi
@Composable
private fun HeroInfo(hero: HeroState, playFocus: FocusRequester) {
    val item = hero.item ?: return
    val buttonsAlpha by animateFloatAsState(if (hero.atTop) 1f else 0f, tween(260), label = "btn")
    val favs by Library.watchlist.collectAsState()
    val inList = favs.any { it.key == item.key }
    // Compact hero (v1.7): 72 top + 60 title + 8 + 26 chips + 8 + 42 description (2 lines) + 12 + 40 buttons.
    Column(Modifier.padding(start = 48.dp, top = 72.dp).width(460.dp)) {
        Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.BottomStart) {
            var logoOk by remember(item.logo) { mutableStateOf(item.logo != null) }
            if (item.isTitle && item.logo != null && logoOk) {
                AsyncImage(
                    model = item.logo, contentDescription = item.title,
                    contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
                    onError = { logoOk = false },
                    modifier = Modifier.fillMaxSize().padding(end = 120.dp),
                )
            } else {
                Text(
                    item.title,
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Black),
                    color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.height(26.dp), contentAlignment = Alignment.CenterStart) { MetaChips(item) }
        Spacer(Modifier.height(8.dp))
        val desc = when {
            item.isTitle -> item.description
            item.kind == Kind.SONG -> listOfNotNull(item.author.ifBlank { null }, formatDuration(item.duration).ifBlank { null }).joinToString(" • ")
            else -> listOfNotNull(
                item.author.ifBlank { null },
                if (item.views >= 0) "${formatCount(item.views)} lượt xem" else null,
                item.uploaded,
            ).joinToString(" • ")
        }
        Box(Modifier.fillMaxWidth().height(42.dp), contentAlignment = Alignment.TopStart) {
            if (!desc.isNullOrBlank()) Text(
                desc, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = Color(0xD9FFFFFF), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.height(40.dp).graphicsLayer { alpha = buttonsAlpha }
                .onFocusChanged { if (it.hasFocus) hero.atTop = true },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                // Films: "Phát" goes straight to the sources (Stremio add-ons, Jellyfin…); series open
                // their page to pick or resume the episode.
                item.isTitle -> {
                    Pill(if (item.kind == Kind.MOVIE) "Phát" else "Xem phim", {
                        if (item.kind == Kind.MOVIE) Nav.go(Screen.Streams(item)) else Nav.open(item)
                    }, Modifier.focusRequester(playFocus), icon = Icons.Rounded.PlayArrow, primary = true)
                    if (item.trailerYt != null) Pill("Trailer", { playTrailer(item) }, icon = Icons.Rounded.Movie)
                    Pill("Thông tin", { Nav.open(item) }, icon = Icons.Rounded.Info)
                }
                else -> Pill(if (item.isLive) "Xem kênh" else "Phát ngay", { Nav.open(item) }, Modifier.focusRequester(playFocus), icon = Icons.Rounded.PlayArrow, primary = true)
            }
            Pill(
                if (inList) "Trong danh sách" else "Danh sách",
                { Library.toggleWatchlist(item) },
                icon = if (inList) Icons.Rounded.Check else Icons.Rounded.Add,
            )
        }
    }
}

/** Genre → colour theme for its chip (muted, translucent; never neon). */
private fun genreTint(g: String?): Color {
    val x = g?.lowercase() ?: return Color(0xFF9AA3B5)
    return when {
        "action" in x || "hành động" in x || "war" in x -> Color(0xFFFF7A59)
        "horror" in x || "kinh dị" in x || "thriller" in x -> Color(0xFFB58CFF)
        "comedy" in x || "hài" in x || "family" in x -> Color(0xFFFFC94D)
        "romance" in x || "tình cảm" in x -> Color(0xFFFF8FB3)
        "sci" in x || "fantasy" in x || "viễn tưởng" in x -> Color(0xFF5FD0FF)
        "animation" in x || "hoạt hình" in x || "anime" in x -> Color(0xFF6BE3A4)
        "crime" in x || "mystery" in x || "hình sự" in x -> Color(0xFF8FB0FF)
        "documentary" in x || "history" in x || "tài liệu" in x -> Color(0xFFC9B48A)
        else -> Color(0xFFB7C0D4)
    }
}

@Composable
private fun Chip(text: String, tint: Color) {
    Text(
        text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = tint, maxLines = 1,
        modifier = Modifier.background(tint.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Year, type, genres, runtime as small translucent chips coloured by meaning / film theme. */
@Composable
private fun MetaChips(item: Item) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (item.isTitle) {
            item.year?.let { Chip(it, Color(0xFFDDE3EE)) }
            Chip(if (item.kind == Kind.SERIES) "Phim bộ" else "Phim lẻ", Color(0xFFDDE3EE))
            item.genres?.split(", ")?.take(2)?.forEach { Chip(it, genreTint(it)) }
            item.runtime?.let { Chip(it, Color(0xFF9FD3C7)) }
        } else {
            when {
                item.isLive -> Chip("● Trực tiếp", C.Red)
                item.kind == Kind.SONG -> Chip("Bài hát", Color(0xFF6BE3A4))
                else -> Chip("Video", Color(0xFFDDE3EE))
            }
            if (item.kind == Kind.VIDEO && item.duration > 0) Chip(formatDuration(item.duration), Color(0xFF9FD3C7))
        }
    }
}

/** Bottom-right of the hero: rating and the trailer state, so the right side is not empty. */
@Composable
private fun HeroCorner(hero: HeroState, trailerOn: Boolean, modifier: Modifier) {
    val item = hero.item ?: return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (trailerOn) Chip("Đang phát trailer (tắt tiếng)", Color(0xFFDDE3EE))
        item.rating?.takeIf { item.isTitle }?.let { r ->
            Row(
                Modifier.background(Color(0x99000000), RoundedCornerShape(8.dp)).border(1.dp, Color(0x40F5C518), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("★ $r", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color(0xFFF5C518))
                Text("  điểm IMDb", style = MaterialTheme.typography.labelMedium, color = Color(0xB3FFFFFF))
            }
        }
    }
}

@UnstableApi
fun playTrailer(item: Item) {
    val yt = item.trailerYt ?: return
    PlayerManager.playOne(
        Item("https://www.youtube.com/watch?v=$yt", "Trailer: ${item.title}", author = item.year ?: "", thumb = item.backdrop, kind = Kind.VIDEO),
        audio = false,
    )
    Nav.go(Screen.Video)
}

@Suppress("unused")
private val keep = listOf(Modifier.width(1.dp), Modifier.background(Color.Black, RoundedCornerShape(1.dp)), Modifier.fillMaxWidth())
