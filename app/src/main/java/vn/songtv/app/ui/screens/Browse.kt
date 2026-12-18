package vn.songtv.app.ui.screens

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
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
import androidx.compose.material.icons.rounded.Refresh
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

/**
 * Rows cache: in memory (fresh for 20 min) and on disk, so the app opens on what was there last time
 * at once and refreshes it in the background. Disk copies older than 3 days are deleted; images of
 * the first rows are fetched ahead into Coil's disk cache.
 */
object Cache {
    private val rows = HashMap<String, Pair<Long, List<DataRow>>>()
    private val disk = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<DataRow>>>()
    private val pages = HashMap<String, Int>()
    private var dir: java.io.File? = null
    private var ctx: android.content.Context? = null
    private const val KEEP_MS = 3 * 24 * 3600_000L

    /** Loads the saved rows (background thread) and deletes old ones. */
    fun init(context: android.content.Context) {
        ctx = context.applicationContext
        val d = java.io.File(context.filesDir, "rows_cache").apply { mkdirs() }; dir = d
        Thread({
            d.listFiles()?.forEach { f ->
                if (System.currentTimeMillis() - f.lastModified() > KEEP_MS) { f.delete(); return@forEach }
                runCatching {
                    val o = org.json.JSONObject(f.readText())
                    val a = o.getJSONArray("rows")
                    val list = (0 until a.length()).map { i ->
                        val r = a.getJSONObject(i); val it = r.getJSONArray("items")
                        DataRow(r.getString("title"), (0 until it.length()).map { j -> Item.fromJson(it.getJSONObject(j)) },
                            r.optBoolean("big"), r.optString("id"), r.optString("source"))
                    }
                    disk[o.getString("key")] = o.getLong("at") to list
                }.onFailure { f.delete() }
            }
        }, "rows-cache-load").start()
    }

    private fun save(key: String, at: Long, v: List<DataRow>) {
        val d = dir ?: return
        Thread({
            runCatching {
                val a = org.json.JSONArray()
                v.take(30).forEach { r ->
                    a.put(org.json.JSONObject().put("title", r.title).put("big", r.big).put("id", r.id).put("source", r.source)
                        .put("items", org.json.JSONArray().also { ia -> r.items.take(40).forEach { ia.put(it.toJson()) } }))
                }
                java.io.File(d, key.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")
                    .writeText(org.json.JSONObject().put("key", key).put("at", at).put("rows", a).toString())
            }
        }, "rows-cache-save").start()
    }

    /** Images of the first rows into the disk cache, so they show at once. */
    private fun prefetch(v: List<DataRow>) {
        val c = ctx ?: return
        val loader = coil3.SingletonImageLoader.get(c)
        v.take(4).flatMap { it.items.take(8) }.forEach { i ->
            val url = (if (i.isTitle) i.backdrop ?: i.thumb else vn.aio.core.designsystem.thumbFor(i, big = true)) ?: return@forEach
            loader.enqueue(coil3.request.ImageRequest.Builder(c).data(url).size(640, 360).build())
        }
    }

    fun get(key: String) = rows[key]?.takeIf { System.currentTimeMillis() - it.first < 20 * 60_000 }?.second
    /** What was shown last time (memory or disk, up to 3 days): shown at once while fresh rows load. */
    fun stale(key: String) = (rows[key] ?: disk[key])?.takeIf { System.currentTimeMillis() - it.first < KEEP_MS }?.second
    fun put(key: String, v: List<DataRow>, nextPage: Int = 1) {
        val now = System.currentTimeMillis()
        rows[key] = now to v; pages[key] = nextPage; disk[key] = now to v
        save(key, now, v); prefetch(v)
    }
    fun nextPage(key: String) = if (get(key) == null) 1 else pages[key] ?: 1
    fun clear() { rows.clear(); pages.clear() }
    /** Bumped when outside data changed (e.g. Stremio history imported): open screens reload. */
    val generation = kotlinx.coroutines.flow.MutableStateFlow(0)
    fun invalidate() { clear(); generation.value++ }
}

/** What the hero shows; read only by the hero, so focus changes never recompose the rows. */
@Stable
class HeroState {
    var item by mutableStateOf<Item?>(null)
    var pending by mutableStateOf<Item?>(null)
    /** true while focus is on the top bar or the hero buttons (big hero, rows pushed down). */
    var atTop by mutableStateOf(true)
    /** A trailer is on screen (the featured rotation waits for it). */
    var trailerPlaying by mutableStateOf(false)
    /** What the trailer is doing, shown in the hero corner ("Đang tải trailer…", or why it can't play). */
    var trailerStatus by mutableStateOf<String?>(null)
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
    var refreshing by remember { mutableStateOf(false) }
    // Fresh rows, or last time's (from disk) shown at once while new ones load in the background.
    var rows by remember { mutableStateOf(Cache.get(cacheKey) ?: Cache.stale(cacheKey)) }
    val fresh = remember { Cache.get(cacheKey) != null }
    val gen by Cache.generation.collectAsState()
    var seenGen by remember { mutableIntStateOf(gen) }
    LaunchedEffect(gen) { if (gen != seenGen) { seenGen = gen; reload++ } }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) {
        if (rows == null || !fresh || reload > 0) {
            error = null
            runCatching { load(0) }.onSuccess { rows = it; Cache.put(cacheKey, it) }.onFailure { error = it.message ?: "Lỗi mạng" }
            if (refreshing) { refreshing = false; Nav.toast.value = "Đã làm mới đề xuất" }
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
        else -> if (hero) HeroBrowse(r, progressRowTitle) else YouTubeRows(r, progressRowTitle,
            header = if (cacheKey == "youtube") ({
                // New recommendations: other seeds, nothing already shown.
                Row(Modifier.padding(start = 48.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill(if (refreshing) "Đang làm mới…" else "Làm mới đề xuất", {
                        if (!refreshing) {
                            refreshing = true
                            vn.aio.provider.youtube.YouTubeApi.refreshRound++
                            YtPlace.spots.clear()
                            reload++
                        }
                    }, icon = Icons.Rounded.Refresh)
                }
            }) else null)
    }
}

@OptIn(ExperimentalFoundationApi::class, kotlinx.coroutines.FlowPreview::class)
@Composable
internal fun HeroBrowse(rows: List<DataRow>, progressRowTitle: String?) {
    // A different featured title (and so a different trailer) every visit.
    val hero = remember {
        HeroState().apply {
            val pool = (rows.firstOrNull { r -> r.id.contains("popular") } ?: rows.firstOrNull { r -> r.items.count { it.isTitle && it.backdrop != null } >= 5 })
                ?.items?.filter { it.isTitle && it.backdrop != null }?.take(12).orEmpty()
            item = pool.randomOrNull() ?: rows.firstOrNull { r -> r.items.any { it.isTitle } }?.items?.firstOrNull { it.isTitle } ?: rows.first().items.first()
        }
    }
    // Debounce: fast D-pad movement doesn't reload the backdrop for every card passed over.
    LaunchedEffect(Unit) {
        snapshotFlow { hero.pending }.debounce(220).collect { if (it != null) hero.item = it }
    }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(120); runCatching { playFocus.requestFocus() } }
    LaunchedEffect(Unit) { snapshotFlow { hero.atTop }.collect { Chrome.navHidden.value = !it } }
    // Featured rotation: while the viewer rests on the hero, it moves to the next popular title
    // (cinematic crossfade from the backdrop); never while a trailer would be playing.
    val featured = remember(rows) {
        (rows.firstOrNull { r -> r.id.contains("popular") } ?: rows.firstOrNull { r -> r.items.count { it.isTitle && it.backdrop != null } >= 5 })
            ?.items?.filter { it.isTitle && it.backdrop != null }?.take(10).orEmpty()
    }
    LaunchedEffect(hero.atTop, hero.item?.key, hero.trailerPlaying) {
        // Never cut a trailer: rotate only when none is playing (after it ends, 9 s later).
        if (!hero.atTop || featured.size < 2 || hero.trailerPlaying) return@LaunchedEffect
        delay(if (Prefs.heroTrailer) 14_000 else 9_000)
        val i = featured.indexOfFirst { it.key == hero.item?.key }
        hero.item = featured[(i + 1) % featured.size]
    }
    // Titles from a watch history (e.g. Stremio) often lack description/backdrop: fill them in.
    LaunchedEffect(Unit) {
        snapshotFlow { hero.item }.collectLatest { it ->
            if (it != null && it.isTitle && (it.description == null || it.backdrop == null)) {
                val full = Media.enrich(it)
                if (hero.item?.key == full.key && full != it) hero.item = full
            }
        }
    }

    // Hero slots have FIXED heights (see HeroInfo): buttons end at 264 dp.
    val rowsTop by animateDpAsState(if (hero.atTop) 300.dp else 286.dp, tween(320), label = "rows")
    // Vertical movement is driven by ONE explicit scroll to the focused row (row title 24 dp below
    // the hero edge). The default bring-into-view is switched off for the column: it fired twice
    // per move (row + card) and made rows overshoot and bounce back.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var focusedRow by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        var first = true
        vn.songtv.app.ui.Chrome.toTop.collect { if (first) first = false else { focusedRow = -1; hero.atTop = true; runCatching { listState.scrollToItem(0) } } }
    }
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
        HeroTrailer(hero)
        HeroInfo(hero, playFocus)
        // Right side: bottom of the block sits just above the rows.
        Box(Modifier.fillMaxWidth().height(rowsTop - 22.dp).padding(end = 48.dp), contentAlignment = Alignment.BottomEnd) {
            HeroCorner(hero, Modifier)
        }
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
    LaunchedEffect(showing) { hero.trailerPlaying = showing }
    // Never over music that is playing (the trailer is muted, but two players would compete).
    val musicOn = PlayerManager.audioOnly.collectAsState().value && PlayerManager.isPlaying.collectAsState().value
    val enabled = Prefs.heroTrailer && !musicOn
    // Always the best the trailer offers (up to 4K).
    val maxH = 2160
    val player = remember {
        androidx.media3.exoplayer.ExoPlayer.Builder(ctx).build().apply { volume = if (Prefs.previewSound) 0.8f else 0f; repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF }
    }
    // Outcome of the current attempt: true = first frame shown, false = player error.
    val outcome = remember { mutableStateOf<kotlinx.coroutines.CompletableDeferred<Boolean>?>(null) }
    DisposableEffect(Unit) {
        val l = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() { showing = true; outcome.value?.complete(true) }
            override fun onPlaybackStateChanged(state: Int) { if (state == androidx.media3.common.Player.STATE_ENDED) showing = false }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { showing = false; outcome.value?.complete(false) }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release(); hero.trailerPlaying = false }
    }
    LaunchedEffect(item?.key, enabled) {
        showing = false
        player.stop(); player.clearMediaItems()
        hero.trailerStatus = null
        if (!enabled || item == null || !item.isTitle) return@LaunchedEffect
        delay(2000)
        // Silent: tries every trailer the title lists, then a YouTube search ("<tên> <năm> trailer");
        // a trailer that YouTube blocks or removed just moves on to the next one. Nothing is shown
        // on screen while trying — the backdrop stays until a trailer really plays.
        val tried = HashSet<String>()
        suspend fun attempt(yt: String): Boolean {
            if (!tried.add(yt)) return false
            val si = runCatching { vn.aio.provider.youtube.YouTubeApi.stream("https://www.youtube.com/watch?v=$yt") }.getOrNull() ?: return false
            val md = androidx.media3.common.MediaItem.Builder().setMediaId(yt).build()
            val sources = listOfNotNull(
                runCatching { vn.songtv.app.player.Resolver.build(si, false, maxH, md).source }.getOrNull(),
                runCatching { vn.songtv.app.player.Resolver.muxedSource(si, md) }.getOrNull(),
            )
            for (src in sources) {
                val d = kotlinx.coroutines.CompletableDeferred<Boolean>()
                outcome.value = d
                player.setMediaSource(src); player.prepare(); player.playWhenReady = true
                val ok = kotlinx.coroutines.withTimeoutOrNull(20_000) { d.await() } ?: false
                if (ok) return true
                player.stop(); player.clearMediaItems()
            }
            return false
        }
        val listed = buildList {
            item.trailerYt?.let { add(it) }
            runCatching { Media.details(item) }.getOrNull()?.let { d -> d.item.trailerYt?.let { add(it) }; addAll(d.trailers) }
        }.distinct().shuffled()
        for (yt in listed) if (attempt(yt)) return@LaunchedEffect
        val q = listOfNotNull(item.title, item.year, "trailer").joinToString(" ")
        val found = runCatching { vn.aio.provider.youtube.YouTubeApi.search(q).items }.getOrDefault(emptyList())
            .filter { it.kind == Kind.VIDEO && it.duration in 30..600 }.mapNotNull { it.videoId }.take(3)
        for (yt in found) if (attempt(yt)) return@LaunchedEffect
    }
    val alpha by animateFloatAsState(if (showing) 1f else 0f, tween(700), label = "trailer")
    if (Prefs.heroTrailer) androidx.compose.ui.viewinterop.AndroidView(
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
internal object NoScroll : androidx.compose.foundation.gestures.BringIntoViewSpec {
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
    // Compact hero: 64 top + 68 title/logo + 8 + 22 meta line + 8 + 42 description (2 lines) + 12 + 40 buttons = 264.
    Column(Modifier.padding(start = 48.dp, top = 64.dp).width(480.dp)) {
        Box(Modifier.fillMaxWidth().height(68.dp), contentAlignment = Alignment.BottomStart) {
            // The name is always readable: the title text shows until the logo has really loaded.
            var logoLoaded by remember(item.logo) { mutableStateOf(false) }
            if (item.isTitle && item.logo != null) AsyncImage(
                model = item.logo, contentDescription = item.title,
                contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
                onSuccess = { logoLoaded = true }, onError = { logoLoaded = false },
                modifier = Modifier.fillMaxSize().padding(end = 100.dp),
            )
            if (!logoLoaded) Text(
                item.title,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp,
                    shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC000000), offset = androidx.compose.ui.geometry.Offset(0f, 2f), blurRadius = 4f),
                ),
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.height(22.dp), contentAlignment = Alignment.CenterStart) { MetaLine(item) }
        Spacer(Modifier.height(8.dp))
        val titleDesc by vn.songtv.app.data.rememberVi(if (item.isTitle) item.description else null)
        val desc = when {
            item.isTitle -> titleDesc
            item.kind == Kind.SONG -> listOfNotNull(item.author.ifBlank { null }, formatDuration(item.duration).ifBlank { null }).joinToString(" • ")
            else -> listOfNotNull(
                item.author.ifBlank { null },
                if (item.views > 0) "${formatCount(item.views)} lượt xem" else null,
                vn.aio.core.model.uploadedLabel(item.uploaded),
            ).joinToString(" • ")
        }
        Box(Modifier.fillMaxWidth().height(42.dp), contentAlignment = Alignment.TopStart) {
            if (!desc.isNullOrBlank()) Text(
                desc, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Color(0xCCFFFFFF), maxLines = 2, overflow = TextOverflow.Ellipsis,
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

/**
 * Netflix-style metadata line: one neutral colour, separated by dots — "2013 • Phim bộ • 24 phút •
 * Hành động". Only "HD"/"Trực tiếp" get a thin outline badge.
 */
@Composable
private fun MetaLine(item: Item) {
    val genreVi = remember(item.kind) { Media.genres(item.kind).toMap() }
    val parts = if (item.isTitle) listOfNotNull(
        item.year,
        if (item.kind == Kind.SERIES) "Phim bộ" else "Phim lẻ",
        item.runtime,
        item.genres?.split(",")?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }?.let { vn.aio.core.model.GenreVi.name(it) },
    ) else listOfNotNull(
        when { item.isLive -> null; item.kind == Kind.SONG -> "Bài hát"; else -> "Video" },
        if (item.kind == Kind.VIDEO && item.duration > 0) formatDuration(item.duration) else null,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (item.isLive) {
            Text("TRỰC TIẾP", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White,
                modifier = Modifier.background(C.Red, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(parts.joinToString("  •  "), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium,
            shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC000000), offset = androidx.compose.ui.geometry.Offset(0f, 1.5f), blurRadius = 3f)), color = Color(0xFFD2D2DA), maxLines = 1)
    }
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

/**
 * Right side of the hero (Netflix style): IMDb score, then at most three short lines — cast,
 * director/creator, genres — in grey labels with white names. No trailer state is ever shown.
 */
@Composable
private fun HeroCorner(hero: HeroState, modifier: Modifier) {
    val item = hero.item ?: return
    if (!item.isTitle) return
    var det by remember(item.key) { mutableStateOf(heroDetailsForTest?.invoke(item)) }
    LaunchedEffect(item.key) { if (det == null) { delay(250); det = runCatching { Media.details(item) }.getOrNull() } }
    // Crisp on bright skies too: a tight dark outline-like shadow (a wide blur smeared the letters).
    val shadow = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0xE6000000), offset = androidx.compose.ui.geometry.Offset(0f, 1.5f), blurRadius = 3f))
    val genreVi = remember(item.kind) { Media.genres(item.kind).toMap() }
    Column(
        modifier.width(380.dp)
            // soft dark glow behind the block so it reads over any backdrop
            .drawBehind {
                // a round glow that fades out well past the text (no box edges)
                val c = androidx.compose.ui.geometry.Offset(size.width * 0.62f, size.height * 0.55f)
                val r = size.width * 0.85f
                drawCircle(Brush.radialGradient(0f to Color(0x8C000000), 0.55f to Color(0x4D000000), 1f to Color.Transparent, center = c, radius = r), radius = r, center = c)
            },
        horizontalAlignment = Alignment.End,
    ) {
        item.rating?.let { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("IMDb", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Black), color = Color.Black,
                    modifier = Modifier.background(Color(0xFFF5C518), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                Spacer(Modifier.width(8.dp))
                Text(r, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold).merge(shadow), color = Color.White)
                Text("/10", style = MaterialTheme.typography.labelMedium.merge(shadow), color = Color(0x99FFFFFF))
            }
            Spacer(Modifier.height(10.dp))
        }
        @Composable fun line(label: String, value: String) {
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    withStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFFB4B4C0), fontWeight = FontWeight.Medium)) { append("$label: ") }
                    withStyle(androidx.compose.ui.text.SpanStyle(color = Color.White, fontWeight = FontWeight.Medium)) { append(value) }
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.End).merge(shadow),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val d = det
        // While the trailer plays the picture is the focus: only the IMDb score stays.
        val infoAlpha by animateFloatAsState(if (hero.trailerPlaying) 0f else 1f, tween(600), label = "corner")
        Column(Modifier.graphicsLayer { alpha = infoAlpha }, horizontalAlignment = Alignment.End) {
        d?.cast?.take(3)?.takeIf { it.isNotEmpty() }?.let { line("Diễn viên", it.joinToString(", ")) }
        d?.director?.take(2)?.takeIf { it.isNotEmpty() }?.let { line(if (item.kind == Kind.SERIES) "Sáng tạo" else "Đạo diễn", it.joinToString(", ")) }
        item.genres?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(3)?.takeIf { it.isNotEmpty() }
            ?.let { g -> line("Thể loại", g.joinToString(", ") { vn.aio.core.model.GenreVi.name(it) }) }
        }
    }
}

/** Screenshot tests only: details without the network. */
internal var heroDetailsForTest: ((Item) -> vn.aio.core.model.TitleDetails?)? = null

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
