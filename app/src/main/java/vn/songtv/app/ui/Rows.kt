package vn.songtv.app.ui

import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlinx.coroutines.launch
import vn.aio.core.data.Library
import vn.aio.core.designsystem.*
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Row as DataRow
import vn.aio.core.model.formatDuration

/**
 * A titled row of cards. The focused card is held at the left edge (pivot) and the row restores
 * the last focused card when you come back to it.
 */
@Composable
fun ContentRow(
    row: DataRow,
    onOpen: (Item, List<Item>, Int) -> Unit,
    onFocusItem: (Item) -> Unit = {},
    onLong: (Item) -> Unit = { Nav.menuFor.value = it },
    firstFocus: FocusRequester? = null,
    showProgress: Boolean = false,
) {
    val pivot = rememberPivot(48.dp)
    val restorer = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth()) {
        Text(
            row.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = C.Text, modifier = Modifier.padding(start = 48.dp, bottom = 2.dp),
        )
        CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) {
            LazyRow(
                modifier = Modifier.focusRestorer(restorer),
                contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 14.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(row.items, key = { i, it -> "${it.url}#$i" }, contentType = { _, it -> it.cardShape() }) { i, it ->
                    val p = if (showProgress) Library.progress.value[it.key]?.fraction ?: -1f else -1f
                    MediaCard(
                        it, onClick = { onOpen(it, row.items, i) },
                        modifier = when {
                            i == 0 && firstFocus != null -> Modifier.focusRequester(firstFocus).focusRequester(restorer)
                            i == 0 -> Modifier.focusRequester(restorer)
                            else -> Modifier
                        },
                        onLong = { onLong(it) }, onFocus = { onFocusItem(it) }, progress = p,
                    )
                }
            }
        }
    }
}


@Composable
fun ItemRow(
    row: DataRow,
    onOpen: (Item, List<Item>, Int) -> Unit,
    onLong: ((Item) -> Unit)? = null,
    onFocus: ((Item) -> Unit)? = null,
    firstFocus: androidx.compose.ui.focus.FocusRequester? = null,
) {
    Box(Modifier.padding(bottom = 12.dp)) {
        ContentRow(
            row, onOpen, onFocusItem = { onFocus?.invoke(it) },
            onLong = { onLong?.invoke(it) ?: run { Nav.menuFor.value = it } }, firstFocus = firstFocus,
        )
    }
}

