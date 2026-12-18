package vn.songtv.app.ui.screens

import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Movie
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
            val l = Brush.horizontalGradient(0f to C.Bg.copy(alpha = 0.85f), 0.35f to C.Bg.copy(alpha = 0.45f), 0.7f to Color.Transparent)
            val b = Brush.verticalGradient(0.30f to Color.Transparent, 0.62f to C.Bg.copy(alpha = 0.92f), 0.72f to C.Bg)
            onDrawBehind { drawRect(l); drawRect(b) }
        })
        // The list starts BELOW the top bar (76 dp) and is clipped there, so scrolled text never
        // runs under the menu (it used to overlap "Trang chủ / Phim lẻ / Phim bộ").
        LazyColumn(Modifier.fillMaxSize().padding(top = 76.dp).clipToBounds(), contentPadding = PaddingValues(top = 12.dp, bottom = 60.dp)) {
            item {
                val show = it
                val progress by Library.progress.collectAsState()
                val ratings by Library.ratings.collectAsState()
                val rating = ratings[show.key] ?: 0
                // P7: what "Phát" means here — the movie, the episode in progress, or episode 1.
                val lastEp = progress.entries.filter { e -> e.key.startsWith(show.url + ":") }.maxByOrNull { e -> e.value.at }
                val epTarget: Item? = when {
                    show.kind != Kind.SERIES -> null
                    lastEp != null -> m?.episodes?.firstOrNull { e -> "${show.url}:${e.season}:${e.episode}" == lastEp.key }?.let { e ->
                        if (lastEp.value.resumable || m.episodes.indexOf(e) == m.episodes.lastIndex) episodeItem(show, e)
                        else m.episodes.getOrNull(m.episodes.indexOf(e) + 1)?.let { n -> episodeItem(show, n) }
                    }
                    else -> m?.episodes?.firstOrNull { e -> e.season > 0 }?.let { e -> episodeItem(show, e) }
                }
                val movieProg = progress[show.key]
                val resumeProg = if (show.kind == Kind.MOVIE) movieProg?.takeIf { p -> p.resumable } else lastEp?.value?.takeIf { p -> p.resumable }
                val watched = show.kind == Kind.MOVIE && movieProg?.let { p -> p.dur > 0 && p.pos >= p.dur * 0.9 } == true
                val playLabel = when {
                    show.kind == Kind.MOVIE -> if (resumeProg != null) "Tiếp tục xem" else "Phát"
                    epTarget != null -> (if (lastEp != null) "Tiếp tục " else "Phát ") + epTarget.title.substringAfter(" · ").substringBefore(" ")
                    else -> null
                }
                val trailer = m?.trailers?.firstOrNull() ?: it.trailerYt

                // ---- Top: title art, progress, buttons (over the backdrop) ----
                Column(Modifier.padding(start = 48.dp, top = 56.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    var logoOk by remember(it.logo) { mutableStateOf(it.logo != null) }
                    if (it.logo != null && logoOk) AsyncImage(
                        it.logo, it.title, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
                        onError = { logoOk = false }, modifier = Modifier.height(110.dp).widthIn(max = 420.dp),
                    ) else Text(it.title, style = MaterialTheme.typography.displaySmall.copy(fontSize = 44.sp, fontWeight = FontWeight.Black, lineHeight = 48.sp),
                        color = Color.White, maxLines = 2, modifier = Modifier.widthIn(max = 560.dp))
                    // Resume bar, like "34/52ph".
                    resumeProg?.let { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(300.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x66FFFFFF))) {
                                Box(Modifier.fillMaxWidth((p.pos.toFloat() / p.dur).coerceIn(0f, 1f)).fillMaxHeight().background(C.Accent))
                            }
                            Spacer(Modifier.width(12.dp))
                            Text("${p.pos / 60_000}/${(p.dur / 60_000).coerceAtLeast(1)}ph" + if (show.kind == Kind.SERIES) " · " + (epTarget?.title?.substringAfter(" · ")?.substringBefore(" ") ?: "") else "",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = C.Text2)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (playLabel != null) Pill(playLabel, {
                            val target = epTarget ?: show
                            m?.episodes?.let { eps -> PlayerManager.setEpisodes(eps.map { e -> episodeItem(show, e) }, eps) }
                            Nav.go(Screen.Streams(target))
                        }, Modifier.focusRequester(first), icon = Icons.Rounded.PlayArrow, primary = true)
                        if (trailer != null) LabeledRound(Icons.Rounded.Movie, "Trailer", { playTrailer(it.copy(trailerYt = trailer)) }, if (playLabel == null) Modifier.focusRequester(first) else Modifier)
                        LabeledRound(if (inList) Icons.Rounded.Check else Icons.Rounded.Add, if (inList) "Trong danh sách" else "Thêm vào danh sách", { Library.toggleWatchlist(show) },
                            if (trailer == null && playLabel == null) Modifier.focusRequester(first) else Modifier, active = inList)
                        LabeledRound(Icons.Rounded.ThumbUp, if (rating > 0) "Đã thích" else "Thích", { Library.rate(show, if (rating > 0) 0 else 1) }, active = rating > 0)
                        LabeledRound(Icons.Rounded.ThumbDown, if (rating < 0) "Không thích (bỏ chọn)" else "Không thích", { Library.rate(show, if (rating < 0) 0 else -1) }, active = rating < 0)
                        if (show.kind == Kind.MOVIE) LabeledRound(Icons.Rounded.DoneAll, if (watched) "Đã xem" else "Đánh dấu đã xem",
                            { if (watched) Library.clearProgress(show) else Library.markWatched(show) }, active = watched)
                    }
                }
                // ---- Bottom: details left, people & genres right (on the dark area) ----
                Row(Modifier.padding(start = 48.dp, end = 48.dp, top = 40.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    Column(Modifier.weight(1.6f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            it.year?.let { y -> Text(y, style = MaterialTheme.typography.titleMedium, color = C.Text2) }
                            Text(if (it.kind == Kind.SERIES) (m?.episodes?.map { e -> e.season }?.distinct()?.count { x -> x > 0 }?.takeIf { n -> n > 0 }?.let { n -> "Phim bộ · $n mùa" } ?: "Phim bộ") else "Phim lẻ",
                                style = MaterialTheme.typography.titleMedium, color = C.Text2)
                            it.runtime?.let { r -> Text(r.replace(Regex("(?i)\\s*min(utes?)?"), " phút").replace(Regex("(?i)(\\d+)\\s*h\\b"), "$1 giờ"), style = MaterialTheme.typography.titleMedium, color = C.Text2) }
                            it.rating?.let { r -> Badge("IMDb $r", Color(0xFFF5C518)) }
                        }
                        val descVi by vn.songtv.app.data.rememberVi(it.description)
                        descVi?.let { d ->
                            Text(d, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
                                color = C.Text, maxLines = 6, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (m != null && m.cast.isNotEmpty()) {
                            var all by remember { mutableStateOf(false) }
                            val shown = if (all) m.cast else m.cast.take(3)
                            Surface(onClick = { all = !all }, shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color(0x1FFFFFFF)),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) {
                                PeopleLine("Diễn viên: ", shown.joinToString(", "), if (m.cast.size > 3) (if (all) " thu gọn" else ", thêm") else "", Modifier.padding(4.dp))
                            }
                        }
                        if (m != null && m.director.isNotEmpty()) PeopleLine("Đạo diễn: ", m.director.joinToString(", "), "", Modifier.padding(horizontal = 4.dp))
                        val genres = it.genres?.split(",")?.map { g -> g.trim() }?.filter { g -> g.isNotEmpty() }.orEmpty()
                        if (genres.isNotEmpty()) {
                            val names = remember(genres, it.kind) { val list = Media.genres(if (it.kind == Kind.SERIES) Kind.SERIES else Kind.MOVIE); genres.map { g -> list.firstOrNull { x -> x.first == g }?.second ?: vn.aio.core.model.GenreVi.name(g) } }
                            PeopleLine("Thể loại: ", names.joinToString(", "), "", Modifier.padding(horizontal = 4.dp))
                        }
                        Text("Thông tin phim từ Cinemeta · phát qua add-on Stremio hoặc Jellyfin của bạn.", style = MaterialTheme.typography.labelSmall, color = C.Text3, modifier = Modifier.padding(horizontal = 4.dp))
                    }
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
                                PlayerManager.setEpisodes(eps.map { x -> episodeItem(show, x) }, eps)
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
                        val ovVi by vn.songtv.app.data.rememberVi(e.overview)
                        ovVi?.let { o -> Text(o, style = MaterialTheme.typography.bodySmall, color = C.Text3, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = focusedEp
}

@Suppress("unused")
private val keep = Modifier.clip(RoundedCornerShape(1.dp))


/** Round icon button with its name shown under it while focused (Netflix-style + / 👍 buttons). */
@Composable
private fun LabeledRound(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    // Fixed 46 dp box: the label is drawn below it as an overlay (unbounded, outside the layout),
    // so focusing a button never pushes anything on the page (it used to make the page jump).
    Box(Modifier.size(46.dp), contentAlignment = Alignment.TopCenter) {
        Surface(
            onClick = onClick, modifier = modifier.size(46.dp).onFocusChanged { f -> focused = f.isFocused }
                .border(1.5.dp, if (active) C.Accent else Color(0x99FFFFFF), androidx.compose.foundation.shape.CircleShape),
            shape = ClickableSurfaceDefaults.shape(androidx.compose.foundation.shape.CircleShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = if (active) C.Accent.copy(alpha = 0.25f) else Color(0x33000000), contentColor = Color.White,
                focusedContainerColor = Color.White, focusedContentColor = Color.Black),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.tv.material3.Icon(icon, label, Modifier.size(22.dp)) } }
        if (focused) Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, softWrap = false,
            modifier = Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true).offset(y = 54.dp).zIndex(2f)
                .background(Color(0xCC000000), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun PeopleLine(label: String, names: String, more: String, modifier: Modifier = Modifier) {
    Text(androidx.compose.ui.text.buildAnnotatedString {
        withStyle(androidx.compose.ui.text.SpanStyle(color = C.Text3)) { append(label) }
        withStyle(androidx.compose.ui.text.SpanStyle(color = C.Text)) { append(names) }
        if (more.isNotEmpty()) withStyle(androidx.compose.ui.text.SpanStyle(color = C.Text2, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) { append(more) }
    }, style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, lineHeight = 23.sp), modifier = modifier)
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = color,
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
}

/** An episode as a playable item: "<show url>:<season>:<episode>", show artwork, episode text. */
fun episodeItem(show: Item, e: Episode) = Item(
    url = "${show.url}:${e.season}:${e.episode}",
    title = "${show.title} · S${e.season}:E${e.episode} ${e.title}",
    thumb = show.thumb, kind = Kind.SERIES, backdrop = show.backdrop ?: e.thumb, logo = show.logo,
    description = e.overview ?: show.description, year = show.year, genres = show.genres,
)
