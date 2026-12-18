package vn.aio.core.designsystem

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Row as DataRow
import vn.aio.core.model.formatDuration
import vn.aio.core.model.subtitle

/** Thumbnail URL suited to the card: 16:9 for videos (hqdefault cropped = no black bars). */
fun thumbFor(item: Item, big: Boolean = false): String? {
    val id = item.videoId
    if (item.kind == Kind.VIDEO && id != null) {
        return if (big) "https://i.ytimg.com/vi/$id/hq720.jpg" else "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    }
    return item.thumb
}

@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp),
    onLongClick: (() -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    scale: Float = 1.06f,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocus?.invoke() },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = C.Surface, focusedContainerColor = C.Surface2,
            contentColor = C.Text, focusedContentColor = C.Text,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = scale),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = shape)
        ),
    ) { content() }
}

@Composable
fun VideoCard(item: Item, onClick: () -> Unit, onLong: (() -> Unit)? = null, onFocus: (() -> Unit)? = null, width: Dp = 240.dp, modifier: Modifier = Modifier) {
    Column(Modifier.width(width)) {
        FocusCard(onClick, modifier.fillMaxWidth().aspectRatio(16f / 9f), onLongClick = onLong, onFocus = onFocus) {
            Box {
                AsyncImage(
                    model = thumbFor(item), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
                val badge = if (item.isLive) "TRỰC TIẾP" else formatDuration(item.duration)
                if (badge.isNotEmpty()) {
                    Text(
                        badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                            .background(if (item.isLive) C.Live else Color(0xCC000000), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(item.title, style = MaterialTheme.typography.titleSmall, color = C.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        Text(item.subtitle(), style = MaterialTheme.typography.bodySmall, color = C.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SquareCard(item: Item, onClick: () -> Unit, onLong: (() -> Unit)? = null, onFocus: (() -> Unit)? = null, size: Dp = 160.dp, modifier: Modifier = Modifier) {
    val round = item.kind == Kind.ARTIST || item.kind == Kind.CHANNEL
    Column(Modifier.width(size), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        FocusCard(
            onClick, modifier.size(size), onLongClick = onLong, onFocus = onFocus,
            shape = if (round) CircleShape else RoundedCornerShape(10.dp)
        ) {
            AsyncImage(item.thumb ?: thumbFor(item), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(10.dp))
        Text(item.title, style = MaterialTheme.typography.titleSmall, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val sub = when (item.kind) {
            Kind.SONG -> item.author
            Kind.ALBUM -> "Album • ${item.author}"
            Kind.PLAYLIST -> "Playlist • ${item.author}"
            Kind.ARTIST -> "Nghệ sĩ"
            Kind.CHANNEL -> "Kênh"
            else -> item.author
        }
        Text(sub, style = MaterialTheme.typography.bodySmall, color = C.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Picks the right card for any item. */
@Composable
fun AnyCard(item: Item, onClick: () -> Unit, onLong: (() -> Unit)? = null, onFocus: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    when (item.kind) {
        Kind.VIDEO -> VideoCard(item, onClick, onLong, onFocus, modifier = modifier)
        Kind.PLAYLIST -> if (item.thumb?.contains("ytimg") == true) VideoCard(item, onClick, onLong, onFocus, modifier = modifier) else SquareCard(item, onClick, onLong, onFocus, modifier = modifier)
        else -> SquareCard(item, onClick, onLong, onFocus, modifier = modifier)
    }
}

@Composable
fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    selected: Boolean = false,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) Color.White else if (selected) C.Surface2 else Color(0x1FFFFFFF),
            contentColor = if (primary) Color.Black else C.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        // Height only: filling the width made a pill swallow the whole row (only one button visible).
        Row(Modifier.fillMaxHeight().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(20.dp))
                if (text.isNotEmpty()) Spacer(Modifier.width(8.dp))
            }
            if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}

@Composable
fun RoundIcon(icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 56.dp, active: Boolean = false, big: Boolean = false) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (big) Color.White else Color(0x1AFFFFFF),
            contentColor = if (big) Color.Black else if (active) C.Cyan else C.Text,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(size * 0.46f))
        }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier.fillMaxSize()) {
    val t = rememberInfiniteTransition(label = "l")
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(4) { i ->
                val h by t.animateFloat(
                    10f, 34f,
                    infiniteRepeatable(tween(420, delayMillis = i * 110), RepeatMode.Reverse), label = "b$i"
                )
                Box(Modifier.width(6.dp).height(h.dp).clip(RoundedCornerShape(3.dp)).background(C.brand))
            }
        }
    }
}

@Composable
fun Message(title: String, detail: String? = null, action: Pair<String, () -> Unit>? = null) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = C.Text)
        if (detail != null) {
            Spacer(Modifier.height(8.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = C.Text2, modifier = Modifier.alpha(0.9f))
        }
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            Pill(action.first, action.second, primary = true)
        }
    }
}

@Composable
fun ScreenTitle(text: String, sub: String? = null) {
    Column(Modifier.padding(start = 48.dp, top = 36.dp, bottom = 20.dp)) {
        Text(text, style = MaterialTheme.typography.headlineLarge, color = C.Text)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodyLarge, color = C.Text2, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Soft scrim gradients used over backdrops. */
val leftScrim = Brush.horizontalGradient(0f to C.Bg, 0.45f to C.Bg.copy(alpha = 0.85f), 1f to Color.Transparent)
val bottomScrim = Brush.verticalGradient(0f to Color.Transparent, 0.6f to C.Bg.copy(alpha = 0.7f), 1f to C.Bg)

@Suppress("unused")
val sp14 = 14.sp


/**
 * Text that does not fit glides to its end and back (pausing at both ends), so the whole title can
 * be read; it stays still when it fits. Soft fades at the edges while it moves. Runs on the layer
 * (no recomposition per frame) and keeps its rhythm across recompositions of the same text.
 */
@androidx.compose.runtime.Composable
fun PingPongText(
    text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    speedDpPerSec: Float = 16f, pauseMs: Int = 2600,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val maxPx = with(density) { maxWidth.toPx() }
        val textPx = androidx.compose.runtime.remember(text, style, maxPx) { measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toFloat() }
        val overflow = textPx - maxPx
        if (overflow <= 1f) { Text(text, style = style, color = color, maxLines = 1, softWrap = false); return@BoxWithConstraints }
        // Slow, calm glide: short overflows still take a few seconds, then it rests at each end.
        val ms = ((overflow / density.density) / speedDpPerSec * 1000).toInt().coerceIn(3500, 30_000)
        val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "pp")
        val f by inf.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(ms, delayMillis = pauseMs, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Reverse), label = "f")
        Box(
            Modifier.fillMaxWidth().clipToBounds()
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val e = (14 * density.density) / size.width
                    val left = if (f > 0.02f) e else 0f; val right = if (f < 0.98f) e else 0f
                    drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(
                        0f to (if (left > 0) androidx.compose.ui.graphics.Color.Transparent else androidx.compose.ui.graphics.Color.Black),
                        left.coerceAtLeast(0.001f) to androidx.compose.ui.graphics.Color.Black,
                        (1f - right).coerceAtMost(0.999f) to androidx.compose.ui.graphics.Color.Black,
                        1f to (if (right > 0) androidx.compose.ui.graphics.Color.Transparent else androidx.compose.ui.graphics.Color.Black)),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                },
        ) {
            Text(text, style = style, color = color, maxLines = 1, softWrap = false,
                modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).graphicsLayer { translationX = -overflow * f })
        }
    }
}
