package vn.songtv.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.delay
import vn.aio.core.data.Media
import vn.aio.core.designsystem.C
import vn.aio.core.designsystem.Cinzel
import vn.aio.core.designsystem.NexoraEmblem
import vn.aio.core.designsystem.NexoraLogo
import vn.aio.core.designsystem.Nx
import vn.aio.core.designsystem.Pill
import vn.aio.core.provider.Section
import vn.songtv.app.BuildConfig
import vn.songtv.app.data.Prefs
import vn.songtv.app.ui.Mode
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen

private class Gate(
    val mode: Mode, val title: String, val desc: String, val cta: String, val inside: List<String>,
    val tint: List<Color>, val cacheKey: String, val section: Section,
)

private val gates = listOf(
    Gate(Mode.CINEMA, "NEXORA CINEMA", "Discover worlds beyond imagination.", "EXPLORE CINEMA",
        listOf("Phim lẻ", "Phim bộ", "Anime", "Truyền hình", "Xem tiếp"),
        listOf(Color(0xF2171126), Color(0x99171126), Color(0x00171126)), "home", Section.HOME),
    Gate(Mode.YOUTUBE, "NEXORA PLAY", "Your world of videos, music and creators.", "EXPLORE PLAY",
        listOf("YouTube", "Âm nhạc", "Kênh đăng ký", "Playlist"),
        listOf(Color(0xF20E1430), Color(0x99121A3A), Color(0x002A3B7A)), "youtube", Section.YOUTUBE),
)

/**
 * Real artwork for a gate, different every visit: a random pick from every title (Cinema: backdrops
 * from Home, Movies, Series, Anime) or video (Play: YouTube and music thumbnails) loaded so far.
 */
@Composable
private fun gateArt(g: Gate): List<String> = produceState(emptyList<String>(), g) {
    if (g.mode == Mode.YOUTUBE) {
        // Play: a random pick from videos the viewer liked and watched (Google account, Takeout
        // history, likes here) — their own world, different every visit.
        val acc = vn.songtv.app.App.youtubeAccount
        val liked = if (acc.signedIn) runCatching { kotlinx.coroutines.withTimeoutOrNull(4000) { acc.likedVideos() } }.getOrNull().orEmpty() else emptyList()
        val mine = (liked + vn.aio.core.data.Library.favorites.value + vn.aio.core.data.Library.googleHistory.value.take(400) +
            vn.aio.core.data.Library.history.value.take(100))
            .filter { it.isStream && !it.isLive && it.videoId != null }
            .distinctBy { it.videoId }
            .map { "https://i.ytimg.com/vi/${it.videoId}/hq720.jpg" }
        if (mine.size >= 4) { value = mine.shuffled(kotlin.random.Random(System.nanoTime())).take(8); return@produceState }
    }
    val keys = if (g.mode == Mode.CINEMA) listOf("home", "movies", "series", "anime") else listOf("youtube", "music")
    var rows = keys.flatMap { (Cache.get(it) ?: Cache.stale(it)).orEmpty() }
    if (rows.isEmpty()) rows = runCatching { Media.section(g.section).also { Cache.put(g.cacheKey, it) } }.getOrNull().orEmpty()
    val pool = rows.asSequence().flatMap { it.items.asSequence() }
        .mapNotNull { if (g.mode == Mode.CINEMA) it.backdrop else it.thumb?.takeIf { _ -> it.isStream && !it.isLive } }
        .distinct().toList()
    value = pool.shuffled(kotlin.random.Random(System.nanoTime())).take(8)
}.value

/**
 * The gateway: two portals into the two worlds of NEXORA. Opens on the area used last; Back here
 * closes the app. "Remember my choice" skips it on the next launches (the logo brings it back).
 */
@Composable
fun HubScreen() {
    val last = remember { Mode.of(Prefs.lastMode).let { if (it == Mode.LIVE) Mode.CINEMA else it } }
    val focus = remember { gates.associate { it.mode to FocusRequester() } }
    LaunchedEffect(Unit) { delay(80); runCatching { focus.getValue(last).requestFocus() } }
    LaunchedEffect(Unit) { vn.songtv.app.data.Updater.check() }

    Box(
        Modifier.fillMaxSize().background(C.Bg).drawWithCache {
            val top = Brush.radialGradient(listOf(Color(0x332A1A5C), Color.Transparent), Offset(size.width * 0.5f, 0f), size.width * 0.6f)
            val floor = Brush.verticalGradient(listOf(Color.Transparent, Color(0x22171126)), startY = size.height * 0.6f)
            onDrawBehind { drawRect(top); drawRect(floor) }
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 26.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                NexoraLogo(17)
                Spacer(Modifier.weight(1f))
                vn.songtv.app.ui.MiniPlayer()
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("CHOOSE YOUR EXPERIENCE", style = MaterialTheme.typography.headlineSmall.copy(fontFamily = Cinzel, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, letterSpacing = 4.sp), color = C.Text)
                Spacer(Modifier.height(4.dp))
                Text("One universe. Endless entertainment.", style = MaterialTheme.typography.bodyMedium.copy(letterSpacing = 0.6.sp), color = C.Text2)
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                gates.forEach { g -> Portal(g, Modifier.weight(1f).focusRequester(focus.getValue(g.mode))) { Nav.enter(g.mode) } }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(
                    "Ghi nhớ lựa chọn", { Prefs.skipGateway = !Prefs.skipGateway },
                    icon = if (Prefs.skipGateway) Icons.Rounded.Check else null, selected = Prefs.skipGateway,
                )
                Spacer(Modifier.width(12.dp))
                Pill("Cài đặt", { Nav.mode.value = last; Nav.go(Screen.Settings) }, icon = Icons.Rounded.Settings)
                val upd by vn.songtv.app.data.Updater.available.collectAsState()
                upd?.let { u ->
                    Spacer(Modifier.width(12.dp))
                    Pill("Có bản mới ${u.versionName} — Cập nhật", { Nav.mode.value = last; Nav.go(Screen.Settings) }, icon = Icons.Rounded.SystemUpdate, primary = true)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (Prefs.skipGateway) "Lần sau mở thẳng khu vực bạn chọn · bấm logo để quay lại đây" else "NEXORA ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium, color = C.Text3,
                )
            }
        }
    }
}

@Composable
private fun Portal(g: Gate, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(22.dp)
    val art = gateArt(g)
    var idx by remember { mutableStateOf(0) }
    LaunchedEffect(art.size) { while (art.size > 1) { delay(7000); idx = (idx + 1) % art.size } }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(260), label = "lit")
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxSize().onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(containerColor = C.Surface, focusedContainerColor = C.Surface, contentColor = C.Text, focusedContentColor = C.Text),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.035f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = Nx.Violet.copy(alpha = 0.55f), elevation = 18.dp)),
    ) {
        Box(Modifier.fillMaxSize().clip(shape)) {
            // Backdrop: provider artwork with a slow push while focused; atmospheric art without it.
            val drift = if (focused) {
                val inf = rememberInfiniteTransition(label = "drift")
                inf.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "d")
            } else null
            GateAtmosphere(g)
            art.getOrNull(idx)?.let { url ->
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(600).build(),
                    contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val d = drift?.value ?: 0f
                        val s = 1.04f + 0.06f * d; scaleX = s; scaleY = s
                        translationX = -12.dp.toPx() * d
                        alpha = 0.55f + 0.3f * lit
                    },
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x3308090D), Color(0x9908090D), Color(0xF208090D)))))
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(g.tint)))
            // Frame: dark violet metal, lit with an energy edge on focus.
            Box(Modifier.fillMaxSize().border(
                if (focused) 2.dp else 1.dp,
                if (focused) Brush.linearGradient(listOf(Color(0xFF5B34E0), Nx.Violet, Color(0xFF9BD3FF), Nx.Violet)) else Brush.linearGradient(listOf(Color(0xFF2E2647), Color(0xFF1C1830))),
                shape,
            ))
            Column(Modifier.fillMaxSize().padding(26.dp)) {
                if (g.mode == Mode.CINEMA) NexoraEmblem(58.dp, glow = 0.6f + 0.6f * lit) else Canvas(Modifier.size(58.dp)) { nexoraPlayMark(0.6f + 0.6f * lit) }
                Spacer(Modifier.weight(1f))
                Text(g.title, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = Cinzel, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, letterSpacing = 3.sp,
                    brush = Brush.verticalGradient(listOf(Nx.Silver1, Nx.Silver, Nx.Silver4))))
                Spacer(Modifier.height(6.dp))
                Text(g.desc, style = MaterialTheme.typography.bodyLarge, color = C.Text2)
                Spacer(Modifier.height(12.dp))
                Text(g.inside.joinToString("  ·  "), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.4.sp), color = C.Text3, maxLines = 1)
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.height(40.dp).clip(RoundedCornerShape(20.dp))
                        .background(if (focused) Brush.horizontalGradient(listOf(Color(0xFF5B34E0), Nx.Violet)) else Brush.horizontalGradient(listOf(Color(0x1FFFFFFF), Color(0x1FFFFFFF))))
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(g.cta, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp), color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp), tint = Color.White)
                }
            }
        }
    }
}

/** Drawn backdrop under the artwork (and alone while it loads or offline): light shafts in the dark. */
@Composable
private fun GateAtmosphere(g: Gate) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val (a, b) = if (g.mode == Mode.CINEMA) Color(0xFF3A2470) to Color(0xFF171126) else Color(0xFF243A7A) to Color(0xFF2A1A5C)
        drawRect(Brush.radialGradient(listOf(a.copy(alpha = 0.9f), b.copy(alpha = 0.5f), Color.Transparent), Offset(w * 0.72f, h * 0.3f), w * 0.75f))
        for (i in 0 until 3) {
            val x = w * (0.55f + 0.14f * i)
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.035f), Color.Transparent), Offset(x - 40f, 0f), Offset(x + 40f, h)))
        }
    }
}

/** NEXORA PLAY mark: the crystal rhombus holding a faceted play prism, with an ice edge. */
private fun DrawScope.nexoraPlayMark(glow: Float) {
    val s = size.minDimension / 200f
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    val c = p(100f, 100f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF6FA8FF).copy(alpha = 0.35f * glow), Color.Transparent), c, 96 * s), 96 * s, c)
    val metal = Brush.verticalGradient(*Nx.metal.toTypedArray(), startY = 0f, endY = 200 * s)
    drawCircle(metal, 84 * s, c, style = Stroke(1.6f * s))
    val gem = Path().apply { moveTo(100 * s, 8 * s); lineTo(166 * s, 100 * s); lineTo(100 * s, 192 * s); lineTo(34 * s, 100 * s); close() }
    drawPath(gem, Brush.radialGradient(listOf(Color(0xFF203A78), Color(0xFF141A33), Nx.Obsidian), c, 92 * s))
    drawPath(gem, metal, style = Stroke(2.4f * s))
    val top = Path().apply { moveTo(78 * s, 62 * s); lineTo(136 * s, 100 * s); lineTo(92 * s, 100 * s); close() }
    val bottom = Path().apply { moveTo(92 * s, 100 * s); lineTo(136 * s, 100 * s); lineTo(78 * s, 138 * s); close() }
    val back = Path().apply { moveTo(78 * s, 62 * s); lineTo(92 * s, 100 * s); lineTo(78 * s, 138 * s); close() }
    drawPath(back, Brush.linearGradient(listOf(Color(0xFF3B4050), Color(0xFF6C7282)), p(78f, 62f), p(92f, 138f)))
    drawPath(top, metal)
    drawPath(bottom, Brush.linearGradient(listOf(Color(0xFF8A90A0), Color(0xFF4A5060)), p(92f, 100f), p(78f, 138f)))
    drawLine(Color(0xFF9BD3FF), p(92f, 100f), p(136f, 100f), 1.4f * s)
    drawPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c - Offset(0f, 92 * s) - Offset(5 * s, 5 * s), Size(10 * s, 10 * s))) }, Color(0xFFCFE8FF))
}
