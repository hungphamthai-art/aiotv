package vn.songtv.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import vn.aio.core.data.Library
import vn.aio.core.designsystem.C
import vn.aio.core.designsystem.Message
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.songtv.app.ui.Nav

/**
 * Listening statistics from real data only: the Google account history (Takeout import, play
 * counts per song) plus songs saved in the YouTube Music library. No listening time is estimated
 * (the export has no durations), so plays are what is counted.
 */
@Composable
fun MusicStatsScreen() {
    val hist by Library.googleHistory.collectAsState()
    val lib by Library.googleMusicLibrary.collectAsState()
    val songs = remember(hist) { hist.filter { it.kind == Kind.SONG } }
    if (songs.isEmpty()) { Box(Modifier.fillMaxSize().padding(top = 76.dp)) { Message("Chưa có dữ liệu nghe nhạc", "Nhập lịch sử xem từ tài khoản Google (Tài khoản → Lịch sử xem từ tài khoản Google) để có thống kê.") }; return }
    val plays = songs.sumOf { it.count }
    val topSongs = remember(songs) { songs.sortedByDescending { it.count }.take(15) }
    val topArtists = remember(songs) {
        songs.filter { it.author.isNotBlank() }.groupBy { it.author }.map { (a, l) -> Triple(a, l.sumOf { it.count }, l.maxBy { it.count }) }
            .sortedByDescending { it.second }.take(15)
    }
    LazyColumn(Modifier.fillMaxSize().background(C.Bg), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 16.dp, bottom = 60.dp)) {
        item {
            Text("Thống kê nghe nhạc", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = C.Text)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Stat("$plays", "lượt nghe"); Stat("${songs.size}", "bài khác nhau"); Stat("${songs.map { it.author }.distinct().size}", "nghệ sĩ"); Stat("${lib.size}", "bài trong thư viện")
            }
            Spacer(Modifier.height(22.dp))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Bài nghe nhiều nhất", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = C.Text)
                    Spacer(Modifier.height(8.dp))
                    topSongs.forEachIndexed { i, s -> StatRow(i + 1, s.thumb, s.title, s.author, "${s.count} lượt", s, topSongs) }
                }
                Column(Modifier.weight(1f)) {
                    Text("Nghệ sĩ nghe nhiều nhất", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = C.Text)
                    Spacer(Modifier.height(8.dp))
                    topArtists.forEachIndexed { i, (a, n, s) ->
                        StatRow(i + 1, s.thumb, a, "Bài hay nghe: ${s.title}", "$n lượt",
                            s.authorUrl?.let { u -> Item(u, a, kind = Kind.ARTIST, thumb = s.thumb) } ?: s, null)
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(C.Surface).padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black), color = C.Violet2)
        Text(label, style = MaterialTheme.typography.labelMedium, color = C.Text2)
    }
}

@Composable
private fun StatRow(rank: Int, thumb: String?, title: String, sub: String, right: String, open: Item, list: List<Item>?) {
    Surface(
        onClick = { if (list != null) Nav.open(open, list, list.indexOf(open), playAll = true) else Nav.open(open) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent, focusedContainerColor = C.Surface2),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$rank", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = C.Text3, modifier = Modifier.width(28.dp))
            AsyncImage(thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, style = MaterialTheme.typography.labelMedium, color = C.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(right, style = MaterialTheme.typography.labelLarge, color = C.Text2)
        }
    }
}
