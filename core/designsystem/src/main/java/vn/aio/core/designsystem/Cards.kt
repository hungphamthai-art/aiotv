package vn.aio.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.launch
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Row as DataRow
import vn.aio.core.model.formatDuration

/**
 * Scrolls a lazy list so the focused child sits at [leadPx] from the start: the Netflix-style
 * "pivot" (focus stays in one place and the content moves), which avoids jumpy scrolling.
 */
@OptIn(ExperimentalFoundationApi::class)
class PivotSpec(private val leadPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - leadPx
}

@Composable
fun rememberPivot(lead: Dp): PivotSpec {
    val px = with(LocalDensity.current) { lead.toPx() }
    return remember(px) { PivotSpec(px) }
}

enum class CardShape { POSTER, LANDSCAPE, SQUARE, CIRCLE }

fun Item.cardShape(): CardShape = when (kind) {
    Kind.MOVIE, Kind.SERIES -> CardShape.POSTER
    Kind.SONG, Kind.ALBUM -> CardShape.SQUARE
    Kind.CHANNEL, Kind.ARTIST -> CardShape.CIRCLE
    Kind.PLAYLIST -> if (thumb?.contains("ytimg") == true) CardShape.LANDSCAPE else CardShape.SQUARE
    Kind.VIDEO -> CardShape.LANDSCAPE
}

/** Card sizes in dp on the 960×540 TV canvas. */
object CardSize {
    val posterW = 124.dp; val posterH = 186.dp
    val landW = 228.dp; val landH = 128.dp
    val squareW = 150.dp
    val circleW = 116.dp
}

/**
 * One focusable artwork card. Focus scales it with graphicsLayer only (no layout change, so the
 * neighbours never move) and draws a white ring, as on Netflix for TV.
 */
@Composable
fun MediaCard(
    item: Item,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLong: (() -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    progress: Float = -1f,
) {
    val shapeKind = item.cardShape()
    val (w, h) = when (shapeKind) {
        CardShape.POSTER -> CardSize.posterW to CardSize.posterH
        CardShape.LANDSCAPE -> CardSize.landW to CardSize.landH
        CardShape.SQUARE -> CardSize.squareW to CardSize.squareW
        CardShape.CIRCLE -> CardSize.circleW to CardSize.circleW
    }
    val shape: Shape = if (shapeKind == CardShape.CIRCLE) CircleShape else RoundedCornerShape(8.dp)
    // Focus is kept out of composition: scale and ring are read only in the draw phase, so moving
    // across a row redraws two cards instead of recomposing them (P0/P3 jank fix).
    val focused = remember { mutableStateOf(false) }
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val ring = with(LocalDensity.current) { 3.dp.toPx() }
    val showLabel = shapeKind != CardShape.POSTER
    var failed by remember(item.url) { mutableStateOf(false) }

    Column(modifier.width(w), horizontalAlignment = if (shapeKind == CardShape.CIRCLE) Alignment.CenterHorizontally else Alignment.Start) {
        Surface(
            onClick = onClick,
            onLongClick = onLong,
            modifier = Modifier.size(w, h)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .onFocusChanged {
                    if (it.isFocused != focused.value) {
                        focused.value = it.isFocused
                        scope.launch {
                            val target = if (it.isFocused) Motion.focusScale else 1f
                            if (Motion.focusMs == 0) scale.snapTo(target) else scale.animateTo(target, tween(Motion.focusMs))
                        }
                        if (it.isFocused) onFocus?.invoke()
                    }
                }
                .drawWithContent {
                    drawContent()
                    if (focused.value) {
                        val o = ring / 2
                        if (shapeKind == CardShape.CIRCLE) drawCircle(Color.White, size.minDimension / 2 - o, style = Stroke(ring))
                        else drawRoundRect(Color.White, topLeft = Offset(o, o), size = Size(size.width - ring, size.height - ring),
                            cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(ring))
                    }
                },
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = C.Surface2, focusedContainerColor = C.Surface2,
                contentColor = C.Text, focusedContentColor = C.Text,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            glow = ClickableSurfaceDefaults.glow(),
        ) {
            Box(Modifier.fillMaxSize()) {
                // The title is laid out only when the artwork is missing (saves a text layout per card).
                if (failed || thumbFor(item) == null) Text(
                    item.title, style = MaterialTheme.typography.titleSmall, color = C.Text2,
                    textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(10.dp),
                )
                else AsyncImage(
                    model = thumbFor(item), contentDescription = item.title,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                    onError = { failed = true },
                )
                if (item.isLive || (item.duration > 0 && shapeKind == CardShape.LANDSCAPE)) {
                    Text(
                        if (item.isLive) "TRỰC TIẾP" else formatDuration(item.duration),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                            .background(if (item.isLive) C.Red else Color(0xCC000000), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                if (progress > 0f) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF))) {
                        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(C.Accent))
                    }
                }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(8.dp))
            Text(
                item.title, style = MaterialTheme.typography.labelLarge, color = C.Text2,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = if (shapeKind == CardShape.CIRCLE) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Suppress("unused")
private val unusedClip = Modifier.clip(CircleShape)
