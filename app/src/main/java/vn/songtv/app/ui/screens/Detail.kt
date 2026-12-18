package vn.songtv.app.ui.screens

import androidx.compose.ui.draw.clipToBounds
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.Screen
import vn.aio.core.designsystem.*
import vn.aio.core.data.Media
import vn.aio.core.provider.Section
import vn.aio.core.provider.SearchScope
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import vn.aio.core.model.Episode
import vn.aio.core.model.TitleDetails
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.data.Library
import vn.songtv.app.ui.Nav

/** Movie / series page: Cinemeta metadata, trailer, seasons and episodes. */
@UnstableApi
@Composable
fun DetailScreen(item: Item) {
    var meta by remember { mutableStateOf<TitleDetails?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(item.url, retry) {
        error = null
        runCatching { Media.details(item) }.onSuccess { meta = it }.onFailure { error = it.message }
    }
    val m = meta
    val it = m?.item ?: item
    val ctx = LocalContext.current
    val favs by Library.watchlist.collectAsState()
    val inList = favs.any { f -> f.key == item.key }
    val first = remember { FocusRequester() }
    LaunchedEffect(m != null) { delay(120); runCatching { first.requestFocus() } }
    LaunchedEffect(Unit) { vn.songtv.app.ui.Chrome.navHidden.value = false }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        (it.backdrop ?: it.thumb)?.let { u ->
            AsyncImage(
                remember(u) { ImageRequest.Builder(ctx).data(u).size(1280, 720).build() }, null,
                contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
            )
        }
        Box(Modifier.fillMaxSize().drawWithCache {
            val l = Brush.horizontalGradient(0f to C.Bg, 0.4f to C.Bg.copy(alpha = 0.9f), 0.75f to C.Bg.copy(alpha = 0.2f), 1f to Color.Transparent)
            val b = Brush.verticalGradient(0.4f to Color.Transparent, 1f to C.Bg)
            onDrawBehind { drawRect(l); drawRect(b) }
        })
        // The list starts BELOW the top bar (76 dp) and is clipped there, so scrolled text never
        // runs under the menu (it used to overlap "Trang chủ / Phim lẻ / Phim bộ").
        LazyColumn(Modifier.fillMaxSize().padding(top = 76.dp).clipToBounds(), contentPadding = PaddingValues(top = 12.dp, bottom = 60.dp)) {
            item {
                Column(Modifier.padding(start = 48.dp).widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    var logoOk by remember(it.logo) { mutableStateOf(it.logo != null) }
                    if (it.logo != null && logoOk) AsyncImage(
                        it.logo, it.title, contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
                        onError = { logoOk = false }, modifier = Modifier.heightIn(max = 100.dp).widthIn(max = 400.dp),
                    ) else Text(it.title, style = MaterialTheme.typography.displaySmall.copy(fontSize = 38.sp, fontWeight = FontWeight.Black), color = Color.White, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        it.rating?.let { r -> Text("★ $r", style = MaterialTheme.typography.titleSmall, color = Color(0xFFF5C518)) }
                        listOfNotNull(it.year, if (it.kind == Kind.SERIES) "Series" else "Phim", it.runtime, it.genres).forEach { p ->
                            Text(p, style = MaterialTheme.typography.titleSmall, color = C.Text)
                        }
                    }
                    it.description?.let { d -> Text(d, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp), color = C.Text2, maxLines = 5, overflow = TextOverflow.Ellipsis) }
                    if (m != null && m.cast.isNotEmpty()) Text("Diễn viên: " + m.cast.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = C.Text3, maxLines = 2)
                    if (m != null && m.director.isNotEmpty()) Text("Đạo diễn: " + m.director.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = C.Text3, maxLines = 1)
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val trailer = m?.trailers?.firstOrNull() ?: it.trailerYt
                        val show = it
                        // P7: what "Phát" means here — the movie, the episode in progress, or episode 1.
                        val progress by Library.progress.collectAsState()
                        val lastEp = progress.entries.filter { e -> e.key.startsWith(show.url + ":") }.maxByOrNull { e -> e.value.at }
                        val epTarget: Item? = when {
                            show.kind != Kind.SERIES -> null
                            lastEp != null -> m?.episodes?.firstOrNull { e -> "${show.url}:${e.season}:${e.episode}" == lastEp.key }?.let { e ->
                                if (lastEp.value.resumable || m.episodes.indexOf(e) == m.episodes.lastIndex) episodeItem(show, e)
                                else m.episodes.getOrNull(m.episodes.indexOf(e) + 1)?.let { n -> episodeItem(show, n) }
                            }
                            else -> m?.episodes?.firstOrNull { e -> e.season > 0 }?.let { e -> episodeItem(show, e) }
                        }
                        val movieResume = show.kind == Kind.MOVIE && progress[show.key]?.resumable == true
                        val playLabel = when {
                            show.kind == Kind.MOVIE -> if (movieResume) "Tiếp tục xem" else "Phát"
                            epTarget != null -> (if (lastEp != null) "Tiếp tục " else "Phát ") + epTarget.title.substringAfter(" · ").substringBefore(" ")
                            else -> null
                        }
                        if (playLabel != null) Pill(playLabel, {
                            val target = epTarget ?: show
                            m?.episodes?.let { eps -> PlayerManager.setEpisodes(eps.map { e -> episodeItem(show, e) }) }
                            Nav.go(Screen.Streams(target))
                        }, Modifier.focusRequester(first), icon = Icons.Rounded.PlayArrow, primary = true)
                        if (trailer != null) Pill("Trailer", { playTrailer(it.copy(trailerYt = trailer)) }, if (playLabel == null) Modifier.focusRequester(first) else Modifier, icon = Icons.Rounded.PlayArrow, primary = playLabel == null)
                        Pill(
                            if (inList) "Trong danh sách" else "Danh sách của tôi", { Library.toggleWatchlist(show) },
                            if (trailer == null && playLabel == null) Modifier.focusRequester(first) else Modifier,
                            icon = if (inList) Icons.Rounded.Check else Icons.Rounded.Add,
                        )
                    }
                    // Personal rating + watched state (they shape "Gợi ý cho bạn").
                    val ratings by Library.ratings.collectAsState()
                    val rating = ratings[it.key] ?: 0
                    val prog by Library.progress.collectAsState()
                    val watched = it.kind == Kind.MOVIE && prog[it.key]?.let { p -> p.dur > 0 && p.pos >= p.dur * 0.9 } == true
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pill(if (rating > 0) "Đã thích" else "Thích", { Library.rate(it, if (rating > 0) 0 else 1) },
                            icon = Icons.Rounded.ThumbUp, selected = rating > 0)
                        Pill(if (rating < 0) "Đã chọn không thích" else "Không thích", { Library.rate(it, if (rating < 0) 0 else -1) },
                            icon = Icons.Rounded.ThumbDown, selected = rating < 0)
                        if (it.kind == Kind.MOVIE) Pill(if (watched) "Đã xem" else "Đánh dấu đã xem",
                            { if (watched) Library.clearProgress(it) else Library.markWatched(it) }, icon = Icons.Rounded.Check, selected = watched)
                    }
                    Text(
                        "Phát qua add-on Stremio hoặc máy chủ Jellyfin của bạn (Cài đặt → Tài khoản & nguồn). Thông tin phim từ Cinemeta.",
                        style = MaterialTheme.typography.bodySmall, color = C.Text3,
                    )
                }
            }
            when {
                m == null && error != null -> item { Box(Modifier.height(200.dp)) { Message("Không tải được thông tin", error, "Thử lại" to { retry++ }) } }
                m == null -> item { Loading(Modifier.fillMaxWidth().height(120.dp)) }
                m.episodes.isNotEmpty() -> item { Episodes(m.item.takeIf { x -> x.kind == Kind.SERIES } ?: it, m.episodes) }
            }
            // Trailers & videos (YouTube ids from Cinemeta), then similar titles.
            if (m != null && m.trailers.size > 1) item {
                vn.songtv.app.ui.ItemRow(vn.aio.core.model.Row("Trailer & video", m.trailers.distinct().mapIndexed { i, id ->
                    Item("https://www.youtube.com/watch?v=$id", if (i == 0) "Trailer chính thức" else "Trailer ${i + 1}", author = it.title,
                        thumb = "https://i.ytimg.com/vi/$id/hqdefault.jpg", kind = Kind.VIDEO)
                }), onOpen = { v, _, _ -> playTrailer(it.copy(trailerYt = v.videoId)) })
            }
            item {
                var similar by remember(item.url) { mutableStateOf<List<Item>?>(null) }
                LaunchedEffect(item.url) { similar = runCatching { Media.similar(item) }.getOrDefault(emptyList()) }
                similar?.takeIf { s -> s.size >= 4 }?.let { s -> vn.songtv.app.ui.ItemRow(vn.aio.core.model.Row("Phim tương tự", s), onOpen = { x, _, _ -> Nav.open(x) }) }
            }
        }
    }
}

@Composable
private fun Episodes(show: Item, eps: List<Episode>) {
    val seasons = eps.map { it.season }.distinct()
    var season by remember { mutableIntStateOf(seasons.first()) }
    var focusedEp by remember { mutableStateOf<Episode?>(null) }
    Column(Modifier.padding(top = 22.dp)) {
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(seasons) { s -> Pill("Mùa $s", { season = s }, selected = s == season) }
        }
        Spacer(Modifier.height(12.dp))
        val pivot = rememberPivot(48.dp)
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) {
            LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(eps.filter { it.season == season }, key = { "${it.season}x${it.episode}" }) { e ->
                    Column(Modifier.width(220.dp)) {
                        Surface(
                            onClick = {
                                PlayerManager.setEpisodes(eps.map { x -> episodeItem(show, x) })
                                Nav.go(Screen.Streams(episodeItem(show, e)))
                            },
                            modifier = Modifier.size(220.dp, 124.dp)
                                .then(Modifier),
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                            colors = ClickableSurfaceDefaults.colors(containerColor = C.Surface2, focusedContainerColor = C.Surface2),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                            border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White))),
                            onLongClick = null,
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                Text("Tập ${e.episode}", style = MaterialTheme.typography.titleMedium, color = C.Text2, modifier = Modifier.align(Alignment.Center))
                                e.thumb?.let { t -> AsyncImage(t, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                                // Watched / in progress, from the saved position of this episode.
                                val p = Library.progress.collectAsState().value["${show.url}:${e.season}:${e.episode}"]
                                val f = p?.let { x -> if (x.dur > 0) (x.pos.toFloat() / x.dur).coerceIn(0f, 1f) else 0f } ?: 0f
                                if (f >= 0.9f) Text("✓ Đã xem", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color(0xB3000000), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                                if (f in 0.02f..0.9f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF))) {
                                    Box(Modifier.fillMaxWidth(f).height(4.dp).background(C.Accent))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("${e.episode}. ${e.title}", style = MaterialTheme.typography.labelLarge, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        e.overview?.let { o -> Text(o, style = MaterialTheme.typography.bodySmall, color = C.Text3, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = focusedEp
}

@Suppress("unused")
private val keep = Modifier.clip(RoundedCornerShape(1.dp))


/** An episode as a playable item: "<show url>:<season>:<episode>", show artwork, episode text. */
fun episodeItem(show: Item, e: Episode) = Item(
    url = "${show.url}:${e.season}:${e.episode}",
    title = "${show.title} · S${e.season}:E${e.episode} ${e.title}",
    thumb = show.thumb, kind = Kind.SERIES, backdrop = show.backdrop ?: e.thumb, logo = show.logo,
    description = e.overview ?: show.description, year = show.year, genres = show.genres,
)
