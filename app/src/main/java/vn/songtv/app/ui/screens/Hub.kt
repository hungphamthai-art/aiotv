package vn.songtv.app.ui.screens

import vn.aio.core.designsystem.*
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import vn.songtv.app.BuildConfig
import vn.songtv.app.data.Prefs
import vn.songtv.app.ui.Mode
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen

private data class Area(val mode: Mode, val title: String, val desc: String, val inside: String, val icon: ImageVector, val tint: Color)

private val areas = listOf(
    Area(Mode.CINEMA, "Phim & Series", "Phim lẻ, phim bộ, anime. Poster, trailer, mùa và tập.",
        "Phim • Series • Anime • Danh sách của tôi", Icons.Rounded.Movie, Color(0xFF3A1016)),
    Area(Mode.YOUTUBE, "YouTube", "Video và YouTube Music chung một chỗ, không quảng cáo.",
        "Video • Âm nhạc • Kênh đăng ký • Thư viện", Icons.Rounded.SmartDisplay, Color(0xFF26262E)),
    Area(Mode.LIVE, "Truyền hình", "Kênh trực tiếp: YouTube Live và danh sách IPTV của bạn.",
        "Kênh trực tiếp • Danh sách kênh M3U", Icons.Rounded.LiveTv, Color(0xFF0F1D2E)),
)

/** Start screen: pick an area. Opens on the area used last time; Back here closes the app. */
@Composable
fun HubScreen() {
    val last = remember { Mode.of(Prefs.lastMode) }
    val focus = remember { areas.associate { it.mode to FocusRequester() } }
    LaunchedEffect(Unit) { delay(80); runCatching { focus.getValue(last).requestFocus() } }
    LaunchedEffect(Unit) { vn.songtv.app.data.Updater.check() }

    Box(
        Modifier.fillMaxSize().background(C.Bg).drawWithCache {
            val glow = Brush.radialGradient(listOf(Color(0x14FFFFFF), Color.Transparent), center = androidx.compose.ui.geometry.Offset(size.width * 0.2f, 0f), radius = size.width * 0.9f)
            onDrawBehind { drawRect(glow) }
        }
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 60.dp, vertical = 32.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AioWordmark(28)
                Spacer(Modifier.weight(1f))
                vn.songtv.app.ui.MiniPlayer()
            }
            Spacer(Modifier.height(20.dp))
            Text("Hôm nay bạn muốn xem gì?", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = C.Text)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                areas.forEach { a -> AreaCard(a, Modifier.focusRequester(focus.getValue(a.mode))) { Nav.enter(a.mode) } }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill("Cài đặt", { Nav.mode.value = last; Nav.go(Screen.Settings) }, icon = Icons.Rounded.Settings)
                val upd by vn.songtv.app.data.Updater.available.collectAsState()
                upd?.let { u ->
                    Spacer(Modifier.width(12.dp))
                    Pill("Có bản mới ${u.versionName} — Cập nhật", { Nav.mode.value = last; Nav.go(Screen.Settings) }, icon = Icons.Rounded.SystemUpdate, primary = true)
                }
                Spacer(Modifier.width(18.dp))
                Text("AIO TV ${BuildConfig.VERSION_NAME} • ONE APP. ALL ENTERTAINMENT.", style = MaterialTheme.typography.labelMedium, color = C.Text3)
            }
        }
    }
}

@Composable
private fun AreaCard(a: Area, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(262.dp, 280.dp)
            .onFocusChanged { focused = it.isFocused }
            .border(if (focused) 3.dp else 1.dp, if (focused) Color.White else Color(0x1FFFFFFF), shape),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(containerColor = C.Surface, focusedContainerColor = C.Surface2, contentColor = C.Text, focusedContentColor = C.Text),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        glow = ClickableSurfaceDefaults.glow(),
    ) {
        Box(Modifier.fillMaxSize().drawWithCache {
            val tint = Brush.verticalGradient(listOf(a.tint, Color.Transparent), endY = size.height * 0.75f)
            onDrawBehind { drawRect(tint) }
        }) {
            Column(Modifier.fillMaxSize().padding(24.dp)) {
                Box(Modifier.size(64.dp).background(Color(0x1AFFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(a.icon, null, Modifier.size(34.dp), tint = if (a.mode == Mode.YOUTUBE || a.mode == Mode.CINEMA) Color(0xFFFF4554) else Color.White)
                }
                Spacer(Modifier.weight(1f))
                Text(a.title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, fontSize = 26.sp), color = Color.White)
                Spacer(Modifier.height(8.dp))
                Text(a.desc, style = MaterialTheme.typography.bodyMedium, color = C.Text2, maxLines = 3)
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x1FFFFFFF)))
                Spacer(Modifier.height(10.dp))
                Text(a.inside, style = MaterialTheme.typography.labelMedium, color = C.Text3, maxLines = 2)
            }
        }
    }
}
