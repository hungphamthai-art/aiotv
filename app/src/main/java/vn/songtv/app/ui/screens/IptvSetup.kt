package vn.songtv.app.ui.screens

import vn.aio.core.designsystem.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import vn.aio.core.data.Media
import vn.aio.core.provider.Section
import vn.songtv.app.data.Prefs
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen

/** Add / change / remove the viewer's IPTV playlist (M3U URL). Checked by loading it before saving. */
@Composable
fun IptvSetupScreen() {
    var url by remember { mutableStateOf(Prefs.iptvUrl) }
    var focused by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun save() {
        val u = url.trim()
        if (!(u.startsWith("http://") || u.startsWith("https://"))) { status = "Địa chỉ phải bắt đầu bằng http:// hoặc https://"; return }
        busy = true; status = "Đang kiểm tra danh sách…"
        val old = Prefs.iptvUrl
        Prefs.iptvUrl = u
        scope.launch {
            val r = runCatching { Media.section(Section.LIVE_TV) }
            val n = Media.provider("iptv")?.let { runCatching { it.rows(Section.LIVE_TV) }.getOrNull() }?.sumOf { it.items.size }
            busy = false
            if (n != null && n > 0) {
                Cache.clear(); status = "Đã lưu: $n kênh."
                r.getOrNull()?.let { Cache.put("live", it) }
                Nav.tab(Screen.TV)
            } else {
                Prefs.iptvUrl = old
                status = Media.lastErrors.value["iptv"]?.message ?: "Không đọc được kênh nào từ địa chỉ này."
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(bottom = 40.dp)) {
        ScreenTitle("Danh sách kênh IPTV")
        Column(Modifier.padding(horizontal = 48.dp).widthIn(max = 760.dp)) {
            Text(
                "Dán địa chỉ danh sách kênh định dạng M3U/M3U8 (do nhà cung cấp IPTV của bạn cấp). " +
                    "AIO TV không kèm sẵn kênh nào; bạn chịu trách nhiệm về danh sách mình thêm. Danh sách chỉ lưu trên TV này.",
                style = MaterialTheme.typography.bodyLarge, color = C.Text2,
            )
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.fillMaxWidth().height(52.dp)
                    .background(if (focused) Color.White else C.Surface2, RoundedCornerShape(12.dp))
                    .border(if (focused) 0.dp else 1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (url.isEmpty() && !focused) Text("https://…/playlist.m3u", style = MaterialTheme.typography.titleMedium, color = C.Text3)
                BasicTextField(
                    value = url, onValueChange = { url = it }, singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.copy(color = if (focused) Color.Black else C.Text),
                    cursorBrush = SolidColor(C.Red),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                )
            }
            Spacer(Modifier.height(16.dp))
            Row {
                Pill(if (busy) "Đang kiểm tra…" else "Lưu", { if (!busy) save() }, icon = Icons.Rounded.Check, primary = true)
                if (Prefs.iptvUrl.isNotBlank()) {
                    Spacer(Modifier.width(12.dp))
                    Pill("Xoá danh sách", { Prefs.iptvUrl = ""; url = ""; Cache.clear(); status = "Đã xoá danh sách kênh." }, icon = Icons.Rounded.Delete)
                }
            }
            status?.let { Spacer(Modifier.height(14.dp)); Text(it, style = MaterialTheme.typography.titleSmall, color = C.Text) }
        }
    }
}
