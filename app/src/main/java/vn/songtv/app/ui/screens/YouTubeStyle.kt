package vn.songtv.app.ui.screens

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

/** YouTube-app look (not Netflix): no hero, big 16:9 thumbnails, title + channel + views under each. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YouTubeRows(rows: List<DataRow>, progressRowTitle: String?) {
    val progress by Library.progress.collectAsState()
    // Same fix as the film rows: the column never scrolls by itself on focus (the default fired for
    // the row AND the card, so rows overshot and bounced); one explicit scroll puts the focused row
    // at the top instead. Moving left / right inside a row never moves the column.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var focusedRow by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    val leadPx = with(LocalDensity.current) { 8.dp.toPx() }
    androidx.compose.runtime.LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { focusedRow }.collect { i ->
            if (i < 0) return@collect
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
            itemsIndexed(rows, key = { _, r -> r.id + "|" + r.title }) { ri, row ->
                Column(Modifier.onFocusChanged { if (it.hasFocus) focusedRow = ri }) {
                    Text(row.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                        color = C.Text, modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
                    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPivot(48.dp)) {
                        LazyRow(Modifier.focusRestorer(), contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            itemsIndexed(row.items, key = { i, it -> it.url + i }) { i, it ->
                                val p = if (row.title == progressRowTitle) progress[it.key]?.fraction ?: -1f else -1f
                                if (it.kind == Kind.VIDEO) YtCard(it, p, { Nav.open(it, row.items, i) }, { Nav.menuFor.value = it })
                                else MediaCard(it, onClick = { Nav.open(it, row.items, i) }, onLong = { Nav.menuFor.value = it })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun YtCard(item: Item, progress: Float, onClick: () -> Unit, onLong: () -> Unit, modifier: Modifier = Modifier) {
    val focused = remember { mutableStateOf(false) }
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val ring = with(LocalDensity.current) { 3.dp.toPx() }
    Column(modifier.width(296.dp)) {
        Surface(
            onClick = onClick, onLongClick = onLong,
            modifier = Modifier.size(296.dp, 166.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .onFocusChanged {
                    if (it.isFocused != focused.value) {
                        focused.value = it.isFocused
                        scope.launch { val t = if (it.isFocused) 1.05f else 1f; if (Motion.focusMs == 0) scale.snapTo(t) else scale.animateTo(t, tween(Motion.focusMs)) }
                    }
                }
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
                val badge = if (item.isLive) "TRỰC TIẾP" else formatDuration(item.duration)
                if (badge.isNotBlank()) Text(badge, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(if (item.isLive) C.Red else Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                if (progress > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(C.Accent))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(item.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 19.sp), color = C.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(item.author, style = MaterialTheme.typography.labelMedium, color = C.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val meta = listOfNotNull(if (item.views >= 0) "${formatCount(item.views)} lượt xem" else null, item.uploaded).joinToString(" • ")
        if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelMedium, color = C.Text3, maxLines = 1)
    }
}
