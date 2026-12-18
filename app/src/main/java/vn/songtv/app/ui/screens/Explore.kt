package vn.songtv.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.distinctUntilChanged
import vn.aio.core.data.Media
import vn.aio.core.designsystem.*
import vn.aio.core.model.CatalogQuery
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.songtv.app.ui.Nav

/** Remembers the last filters while the app runs, so Back from a film returns to the same grid. */
private object ExploreState { var q = CatalogQuery(Kind.MOVIE) }

/**
 * "Khám phá": film-website style browsing — type, sort, year and genre filters over an endless
 * poster grid (all titles of a catalog, not just the first row).
 */
@Composable
fun ExploreScreen() {
    var q by remember { mutableStateOf(ExploreState.q) }
    var items by remember(q) { mutableStateOf<List<Item>>(emptyList()) }
    var loading by remember(q) { mutableStateOf(true) }
    var end by remember(q) { mutableStateOf(false) }
    var error by remember(q) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val grid = rememberLazyGridState()
    val year = java.time.Year.now().value

    suspend fun more() {
        if (end) return
        loading = true
        runCatching { Media.catalogPage(q, items.size) }
            .onSuccess { page -> val fresh = page.filter { p -> items.none { it.url == p.url } }; if (fresh.isEmpty()) end = true else items = items + fresh }
            .onFailure { error = it.message; end = true }
        loading = false
    }
    LaunchedEffect(q, retry) { ExploreState.q = q; error = null; more() }
    // Endless grid: load the next page when the focus gets near the end.
    LaunchedEffect(q, grid) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.distinctUntilChanged().collect { last ->
            if (!loading && !end && items.isNotEmpty() && last >= items.size - 12) more()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 48.dp, end = 48.dp, top = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Phim lẻ", { q = q.copy(kind = Kind.MOVIE, genre = null) }, selected = q.kind == Kind.MOVIE)
                Pill("Phim bộ", { q = q.copy(kind = Kind.SERIES, genre = null) }, selected = q.kind == Kind.SERIES)
                Spacer(Modifier.width(18.dp))
                Pill("Phổ biến", { q = q.copy(sort = "top") }, selected = q.sort == "top")
                Pill("Theo năm", { q = q.copy(sort = "year", year = q.year ?: "$year", genre = null) }, selected = q.sort == "year")
                Pill("Đánh giá cao", { q = q.copy(sort = "imdbRating") }, selected = q.sort == "imdbRating")
            }
            Spacer(Modifier.height(8.dp))
            if (q.sort == "year") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items((0..25).map { "${year - it}" }) { y -> Pill(y, { q = q.copy(year = y) }, selected = q.year == y) }
                }
            } else {
                val genres = remember(q.kind) { Media.genres(q.kind) }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Pill("Tất cả thể loại", { q = q.copy(genre = null) }, selected = q.genre == null) }
                    items(genres) { (g, vi) -> Pill(vi, { q = q.copy(genre = g) }, selected = q.genre == g) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            items.isEmpty() && loading -> Loading(Modifier.fillMaxWidth().height(260.dp))
            items.isEmpty() && error != null -> Message("Không tải được", error, "Thử lại" to { retry++ })
            items.isEmpty() -> Message("Không có phim nào khớp bộ lọc")
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(CardSize.posterW + 4.dp), state = grid,
                contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 12.dp, bottom = 80.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(items, key = { _, it -> it.url }) { i, it ->
                    MediaCard(it, onClick = { Nav.open(it, items, i) }, onLong = { Nav.menuFor.value = it })
                }
            }
        }
    }
}
