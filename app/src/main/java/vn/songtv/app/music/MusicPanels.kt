package vn.songtv.app.music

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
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
import org.json.JSONArray
import org.json.JSONObject
import vn.aio.core.designsystem.C
import vn.aio.core.designsystem.Pill
import vn.aio.core.designsystem.thumbFor
import vn.aio.core.model.Item
import vn.aio.core.model.formatDuration
import vn.songtv.app.data.Prefs
import vn.songtv.app.player.AudioSpectrum
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.Nav

/** Saved looks: every music-look setting in one named bundle. */
object MusicThemes {
    private val keys = listOf("sceneMode", "npLayout", "lyricsMode", "lyricsFx", "visStyle", "fxIntensity", "sceneBright", "sceneSpeed",
        "vinylStyle", "vinylRpm", "vinylSize", "vinylGlow", "lyricsFont", "lyricsSize", "lyricsColor", "particles", "lightFx", "artBlur")

    fun snapshot(): JSONObject = JSONObject()
        .put("sceneMode", Prefs.sceneMode).put("npLayout", Prefs.npLayout).put("lyricsMode", Prefs.lyricsMode).put("lyricsFx", Prefs.lyricsFx)
        .put("visStyle", Prefs.visStyle).put("fxIntensity", Prefs.fxIntensity).put("sceneBright", Prefs.sceneBright).put("sceneSpeed", Prefs.sceneSpeed)
        .put("vinylStyle", Prefs.vinylStyle).put("vinylRpm", Prefs.vinylRpm).put("vinylSize", Prefs.vinylSize).put("vinylGlow", Prefs.vinylGlow)
        .put("lyricsFont", Prefs.lyricsFont).put("lyricsSize", Prefs.lyricsSize).put("lyricsColor", Prefs.lyricsColor)
        .put("particles", Prefs.particles).put("lightFx", Prefs.lightFx).put("artBlur", Prefs.artBlur)

    fun apply(o: JSONObject) {
        o.optString("sceneMode").takeIf { it.isNotEmpty() }?.let { Prefs.sceneMode = it }
        o.optString("npLayout").takeIf { it.isNotEmpty() }?.let { Prefs.npLayout = it }
        o.optString("lyricsMode").takeIf { it.isNotEmpty() }?.let { Prefs.lyricsMode = it }
        o.optString("lyricsFx").takeIf { it.isNotEmpty() }?.let { Prefs.lyricsFx = it }
        o.optString("visStyle").takeIf { it.isNotEmpty() }?.let { Prefs.visStyle = it }
        o.optString("vinylStyle").takeIf { it.isNotEmpty() }?.let { Prefs.vinylStyle = it }
        o.optString("lyricsFont").takeIf { it.isNotEmpty() }?.let { Prefs.lyricsFont = it }
        o.optString("lyricsColor").takeIf { it.isNotEmpty() }?.let { Prefs.lyricsColor = it }
        if (o.has("fxIntensity")) Prefs.fxIntensity = o.getInt("fxIntensity")
        if (o.has("sceneBright")) Prefs.sceneBright = o.getInt("sceneBright")
        if (o.has("sceneSpeed")) Prefs.sceneSpeed = o.getInt("sceneSpeed")
        if (o.has("vinylRpm")) Prefs.vinylRpm = o.getInt("vinylRpm")
        if (o.has("vinylSize")) Prefs.vinylSize = o.getInt("vinylSize")
        if (o.has("vinylGlow")) Prefs.vinylGlow = o.getInt("vinylGlow")
        if (o.has("lyricsSize")) Prefs.lyricsSize = o.getInt("lyricsSize")
        if (o.has("particles")) Prefs.particles = o.getInt("particles")
        if (o.has("lightFx")) Prefs.lightFx = o.getInt("lightFx")
        if (o.has("artBlur")) Prefs.artBlur = o.getInt("artBlur")
    }

    /** Ready-made looks, one press each. */
    val PRESETS: List<Pair<String, JSONObject>> = listOf(
        "Mơ màng" to mapOf("sceneMode" to "clouds", "visStyle" to "glow", "lyricsFx" to "blur", "lyricsMode" to "floating", "lyricsFont" to "soft", "fxIntensity" to 0, "particles" to 60, "lightFx" to 70),
        "Điện ảnh" to mapOf("sceneMode" to "auto", "npLayout" to "center", "lyricsMode" to "cinematic", "lyricsFx" to "blur", "visStyle" to "ring", "fxIntensity" to 1),
        "Chill sâu" to mapOf("sceneMode" to "cozy", "visStyle" to "glow", "lyricsFx" to "fade", "sceneSpeed" to 70, "fxIntensity" to 0, "particles" to 30, "lyricsFont" to "soft"),
        "Neon nhịp đập" to mapOf("sceneMode" to "neon", "visStyle" to "neon", "lyricsFx" to "fade", "fxIntensity" to 2, "lightFx" to 100, "lyricsFont" to "bold"),
        "Kỳ ảo tối" to mapOf("sceneMode" to "nebula", "visStyle" to "particles", "lyricsFx" to "particles", "sceneBright" to 85, "fxIntensity" to 1),
        "Hoài cổ" to mapOf("sceneMode" to "lounge", "vinylStyle" to "gold", "visStyle" to "analog", "lyricsFont" to "serif", "lyricsFx" to "fade"),
        "Biển êm" to mapOf("sceneMode" to "ocean", "visStyle" to "wave", "lyricsFx" to "fade", "sceneSpeed" to 70, "fxIntensity" to 0),
        "Đêm mưa" to mapOf("sceneMode" to "rain", "visStyle" to "glow", "npLayout" to "split", "lyricsMode" to "karaoke", "lyricsFx" to "blur"),
        "Vũ trụ" to mapOf("sceneMode" to "galaxy", "visStyle" to "rings", "lyricsFx" to "blur", "fxIntensity" to 1),
        "Lounge sang trọng" to mapOf("sceneMode" to "smoke", "vinylStyle" to "gold", "visStyle" to "mini", "lyricsFont" to "serif", "fxIntensity" to 0),
        "OLED thuần đen" to mapOf("sceneMode" to "oled", "visStyle" to "off", "particles" to 0, "lightFx" to 0, "vinylGlow" to 30),
        "Theo ảnh bìa" to mapOf("sceneMode" to Scenes.ARTWORK, "visStyle" to "ring", "lightFx" to 100, "artBlur" to 60, "vinylStyle" to "color"),
    ).map { (n, m) -> n to JSONObject(m) }

    fun list(): List<Pair<String, JSONObject>> = runCatching {
        val a = JSONArray(Prefs.musicThemes); (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("name") to o.getJSONObject("cfg") } }
    }.getOrDefault(emptyList())

    private fun store(l: List<Pair<String, JSONObject>>) { Prefs.musicThemes = JSONArray().also { a -> l.forEach { (n, c) -> a.put(JSONObject().put("name", n).put("cfg", c)) } }.toString() }

    fun saveCurrent(): String {
        val scene = Scenes.byId(Prefs.sceneMode)?.name ?: if (Prefs.sceneMode == "random") "Cảnh ngẫu nhiên" else if (Prefs.sceneMode == Scenes.ARTWORK) "Ảnh bìa" else "Cảnh tự động"
        val base = "$scene · ${modeName(Prefs.lyricsMode)}"
        val l = list()
        var name = base; var k = 2
        while (l.any { it.first == name }) name = "$base ($k)".also { k++ }
        store(l + (name to snapshot()))
        return name
    }
    fun delete(name: String) { store(list().filter { it.first != name }); if (Prefs.defaultTheme == name) Prefs.defaultTheme = "" }

    /** A fresh random look (scene, visualizer, lyric effect, vinyl) — or a random saved theme. */
    fun random() {
        val saved = list()
        if (saved.isNotEmpty() && kotlin.random.Random.nextBoolean()) { apply(saved.random().second); return }
        Prefs.sceneMode = Scenes.ALL.filter { it.id != "oled" }.random().id
        Prefs.visStyle = listOf("ring", "bars", "neon", "wave", "waves3d", "rings", "glow").random()
        Prefs.lyricsFx = listOf("fade", "blur", "particles", "wave").random()
        Prefs.vinylStyle = listOf("classic", "color", "clear", "gold").random()
    }

    fun resetDefaults() {
        Prefs.defaultTheme.takeIf { it.isNotEmpty() }?.let { n -> list().firstOrNull { it.first == n }?.let { apply(it.second); return } }
        Prefs.sceneMode = "auto"; Prefs.npLayout = "center"; Prefs.lyricsMode = "karaoke"; Prefs.lyricsFx = "fade"; Prefs.visStyle = "ring"
        Prefs.fxIntensity = 1; Prefs.sceneBright = 100; Prefs.sceneSpeed = 100; Prefs.vinylStyle = "classic"; Prefs.vinylRpm = 33
        Prefs.vinylSize = 1; Prefs.vinylGlow = 60; Prefs.lyricsFont = "auto"; Prefs.lyricsSize = 100; Prefs.lyricsColor = "accent"
        Prefs.particles = 60; Prefs.lightFx = 70; Prefs.artBlur = 60; Prefs.lyricsAnim = 100; Prefs.lyricsOffset = 0
        Prefs.chillMode = false; Prefs.parallax = true; Prefs.wordFill = false; Prefs.sceneFadeMs = 900; Prefs.musicPerf = 5; Prefs.showTech = true
    }
}

fun modeName(m: String) = when (m) {
    "cinematic" -> "Điện ảnh"; "floating" -> "Lơ lửng"; "full" -> "Toàn bộ"; "minimal" -> "Tối giản"; "none" -> "Tắt lời"; else -> "Karaoke"
}
fun layoutName(m: String) = when (m) {
    "split" -> "Chia đôi"; "floating" -> "Lời lớn"; "gallery" -> "Ảnh bìa lớn"; "artwork" -> "Ảnh bìa toàn màn hình"; "ambient" -> "Thư giãn tối giản"; else -> "Đĩa than giữa"
}
fun visName(v: String) = when (v) {
    "bars" -> "Cột sóng"; "neon" -> "Cột neon"; "mini" -> "Equalizer tối giản"; "wave" -> "Dải sóng"; "waves3d" -> "Sóng 3D"
    "rings" -> "Vòng tần số"; "analog" -> "Kim analog"; "particles" -> "Hạt theo nhịp"; "glow" -> "Ánh sáng nền"; "off" -> "Tắt"; else -> "Vòng quanh đĩa"
}

@Composable
fun PanelFrame(title: String, width: androidx.compose.ui.unit.Dp = 560.dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Transparent, 0.35f to Color(0x66000000), 1f to Color(0xCC000000)))) {
        Column(Modifier.align(Alignment.CenterEnd).width(width).fillMaxHeight()
            .background(Brush.horizontalGradient(listOf(Color(0xE607080D), Color(0xF407080D)))).padding(start = 28.dp, end = 28.dp, top = 26.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/** One setting row: OK or ► goes to the next value, ◄ to the previous one. */
@Composable
fun OptRow(label: String, value: String, note: String? = null, focus: FocusRequester? = null, onPrev: (() -> Unit)? = null, onNext: () -> Unit) {
    Surface(
        onClick = onNext,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when (e.key) { Key.DirectionRight -> { onNext(); true }; Key.DirectionLeft -> if (onPrev != null) { onPrev(); true } else false; else -> false }
            },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color(0x2EFFFFFF)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = Color.White, modifier = Modifier.weight(1f))
                Text("‹  $value  ›", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Color(0xFFFFD9A0))
            }
            if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = C.Text3, maxLines = 2)
        }
    }
}

@Composable
private fun Head(t: String) = Text(t, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp), color = Color(0xFFB9A6FF),
    modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 4.dp))

private fun <T> cyc(list: List<T>, cur: T, d: Int): T = list[((list.indexOf(cur).coerceAtLeast(0) + d) % list.size + list.size) % list.size]

/** The ambient customization centre: every look setting, grouped, changed with the remote. */
@Composable
fun SettingsCenter(openScenes: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { first.requestFocus() } }
    PanelFrame("Tùy chỉnh không gian nhạc") {
        LazyColumn(contentPadding = PaddingValues(bottom = 60.dp)) {
            item { Head("NỀN") }
            item {
                val v = Scenes.byId(Prefs.sceneMode)?.name ?: when (Prefs.sceneMode) { "random" -> "Ngẫu nhiên (yêu thích)"; Scenes.ARTWORK -> "Ảnh bìa album"; else -> "Tự động theo bài hát" }
                OptRow("Cảnh nền", v, "Mở thư viện cảnh", first) { openScenes() }
            }
            item { val l = listOf(50, 70, 85, 100, 115, 130); OptRow("Độ sáng nền", "${Prefs.sceneBright}%", onPrev = { Prefs.sceneBright = cyc(l, Prefs.sceneBright, -1) }) { Prefs.sceneBright = cyc(l, Prefs.sceneBright, 1) } }
            item { val l = listOf(0, 30, 60, 90); OptRow("Làm mờ ảnh bìa", "${Prefs.artBlur}%", onPrev = { Prefs.artBlur = cyc(l, Prefs.artBlur, -1) }) { Prefs.artBlur = cyc(l, Prefs.artBlur, 1) } }
            item { val l = listOf(40, 70, 100, 140); OptRow("Tốc độ chuyển động", "${Prefs.sceneSpeed}%", onPrev = { Prefs.sceneSpeed = cyc(l, Prefs.sceneSpeed, -1) }) { Prefs.sceneSpeed = cyc(l, Prefs.sceneSpeed, 1) } }
            item { Head("HIỆU ỨNG") }
            item { val l = listOf(0, 30, 60, 100); OptRow("Hạt sáng", "${Prefs.particles}%", onPrev = { Prefs.particles = cyc(l, Prefs.particles, -1) }) { Prefs.particles = cyc(l, Prefs.particles, 1) } }
            item { val l = listOf(0, 40, 70, 100); OptRow("Ánh sáng & bloom", "${Prefs.lightFx}%", onPrev = { Prefs.lightFx = cyc(l, Prefs.lightFx, -1) }) { Prefs.lightFx = cyc(l, Prefs.lightFx, 1) } }
            item { OptRow("Parallax", if (Prefs.parallax) "Bật" else "Tắt") { Prefs.parallax = !Prefs.parallax } }
            item {
                val n = listOf("Nhẹ nhàng", "Cân bằng", "Mạnh")
                OptRow("Phản ứng theo nhạc", n[Prefs.fxIntensity.coerceIn(0, 2)], "Theo âm thanh thật đang phát (bass, trung, cao, nhịp)",
                    onPrev = { Prefs.fxIntensity = (Prefs.fxIntensity + 2) % 3 }) { Prefs.fxIntensity = (Prefs.fxIntensity + 1) % 3 }
            }
            item { Head("ĐĨA THAN") }
            item { OptRow("Đĩa than", if (Prefs.vinyl) "Bật" else "Tắt") { Prefs.vinyl = !Prefs.vinyl } }
            item {
                val l = listOf("classic", "color", "clear", "gold"); val n = mapOf("classic" to "Đen cổ điển", "color" to "Màu theo bìa", "clear" to "Trong suốt", "gold" to "Vàng")
                OptRow("Kiểu đĩa", n[Prefs.vinylStyle] ?: "", onPrev = { Prefs.vinylStyle = cyc(l, Prefs.vinylStyle, -1) }) { Prefs.vinylStyle = cyc(l, Prefs.vinylStyle, 1) }
            }
            item { val l = listOf(16, 33, 45); OptRow("Tốc độ quay", if (Prefs.vinylRpm == 16) "Chậm" else "${Prefs.vinylRpm} vòng/phút", onPrev = { Prefs.vinylRpm = cyc(l, Prefs.vinylRpm, -1) }) { Prefs.vinylRpm = cyc(l, Prefs.vinylRpm, 1) } }
            item { val n = listOf("Nhỏ", "Vừa", "Lớn"); OptRow("Kích thước", n[Prefs.vinylSize.coerceIn(0, 2)], onPrev = { Prefs.vinylSize = (Prefs.vinylSize + 2) % 3 }) { Prefs.vinylSize = (Prefs.vinylSize + 1) % 3 } }
            item { val l = listOf(0, 30, 60, 100); OptRow("Phát sáng quanh đĩa", "${Prefs.vinylGlow}%", onPrev = { Prefs.vinylGlow = cyc(l, Prefs.vinylGlow, -1) }) { Prefs.vinylGlow = cyc(l, Prefs.vinylGlow, 1) } }
            item { OptRow("Cần đĩa", if (Prefs.vinylArm) "Hiện" else "Ẩn") { Prefs.vinylArm = !Prefs.vinylArm } }
            item { Head("LỜI BÀI HÁT") }
            item { val l = listOf("karaoke", "cinematic", "floating", "full", "minimal", "none"); OptRow("Chế độ", modeName(Prefs.lyricsMode), onPrev = { Prefs.lyricsMode = cyc(l, Prefs.lyricsMode, -1) }) { Prefs.lyricsMode = cyc(l, Prefs.lyricsMode, 1) } }
            item {
                val l = listOf("fade", "blur", "particles", "wave"); val n = mapOf("fade" to "Mờ dần + trôi lên", "blur" to "Hiện từ mờ", "particles" to "Tan thành hạt sáng", "wave" to "Sóng nhẹ")
                OptRow("Hiệu ứng chuyển câu", n[Prefs.lyricsFx] ?: "", onPrev = { Prefs.lyricsFx = cyc(l, Prefs.lyricsFx, -1) }) { Prefs.lyricsFx = cyc(l, Prefs.lyricsFx, 1) }
            }
            item { OptRow("Tô sáng từng chữ", if (Prefs.wordFill) "Bật" else "Tắt", "Đúng từng chữ khi lời có mốc thời gian theo chữ; nếu chỉ có mốc theo câu thì chia đều trong thời gian của câu") { Prefs.wordFill = !Prefs.wordFill } }
            item {
                val l = listOf("auto", "soft", "sans", "serif", "mono"); val n = mapOf("auto" to "Theo không khí bài", "soft" to "Mềm mại", "sans" to "Hiện đại", "serif" to "Cổ điển", "mono" to "Đơn cách")
                OptRow("Phông chữ", n[Prefs.lyricsFont] ?: "", onPrev = { Prefs.lyricsFont = cyc(l, Prefs.lyricsFont, -1) }) { Prefs.lyricsFont = cyc(l, Prefs.lyricsFont, 1) }
            }
            item { val l = listOf(80, 90, 100, 115, 130, 145); OptRow("Cỡ chữ", "${Prefs.lyricsSize}%", onPrev = { Prefs.lyricsSize = cyc(l, Prefs.lyricsSize, -1) }) { Prefs.lyricsSize = cyc(l, Prefs.lyricsSize, 1) } }
            item { val l = listOf("accent", "warm", "white"); val n = mapOf("accent" to "Theo màu bìa", "warm" to "Trắng ấm", "white" to "Trắng"); OptRow("Màu chữ sáng", n[Prefs.lyricsColor] ?: "", onPrev = { Prefs.lyricsColor = cyc(l, Prefs.lyricsColor, -1) }) { Prefs.lyricsColor = cyc(l, Prefs.lyricsColor, 1) } }
            item { val l = listOf(60, 80, 100, 130); OptRow("Tốc độ hiệu ứng chữ", "${Prefs.lyricsAnim}%", onPrev = { Prefs.lyricsAnim = cyc(l, Prefs.lyricsAnim, -1) }) { Prefs.lyricsAnim = cyc(l, Prefs.lyricsAnim, 1) } }
            item {
                val l = listOf(-1000, -500, -250, 0, 250, 500, 1000)
                OptRow("Chỉnh lệch lời", "${if (Prefs.lyricsOffset > 0) "+" else ""}${Prefs.lyricsOffset / 1000f}s", "Lời chạy trước (+) hoặc sau (−) nếu nguồn lệch",
                    onPrev = { Prefs.lyricsOffset = cyc(l, Prefs.lyricsOffset, -1) }) { Prefs.lyricsOffset = cyc(l, Prefs.lyricsOffset, 1) }
            }
            item { OptRow("Song ngữ (dịch tiếng Việt)", if (Prefs.lyricsBilingual) "Bật" else "Tắt", "Lời tiếng Anh có bản dịch máy ngay trên TV bên dưới") { Prefs.lyricsBilingual = !Prefs.lyricsBilingual } }
            item { Head("SÓNG NHẠC") }
            item {
                val l = listOf("ring", "bars", "neon", "mini", "wave", "waves3d", "rings", "analog", "particles", "glow", "off")
                OptRow("Kiểu", visName(Prefs.visStyle), "Lấy từ âm thanh thật. Không hiện được khi Dolby/DTS được chuyển thẳng ra ampli",
                    onPrev = { Prefs.visStyle = cyc(l, Prefs.visStyle, -1) }) { Prefs.visStyle = cyc(l, Prefs.visStyle, 1) }
            }
            item { Head("BỐ CỤC & THƯ GIÃN") }
            item { val l = listOf("center", "split", "floating", "gallery", "artwork", "ambient"); OptRow("Bố cục", layoutName(Prefs.npLayout), onPrev = { Prefs.npLayout = cyc(l, Prefs.npLayout, -1) }) { Prefs.npLayout = cyc(l, Prefs.npLayout, 1) } }
            item { OptRow("Đồng hồ", if (Prefs.ambientClock) "Hiện" else "Ẩn") { Prefs.ambientClock = !Prefs.ambientClock } }
            item { val l = listOf(0, 1, 3, 5, 10); OptRow("Màn hình chờ sau", if (Prefs.screensaverMin == 0) "Không dùng" else "${Prefs.screensaverMin} phút không bấm", onPrev = { Prefs.screensaverMin = cyc(l, Prefs.screensaverMin, -1) }) { Prefs.screensaverMin = cyc(l, Prefs.screensaverMin, 1) } }
            item { Head("HIỆU NĂNG") }
            item { OptRow("Khung hình cảnh nền", if (Prefs.scene30fps) "30 FPS (tiết kiệm)" else "60 FPS") { Prefs.scene30fps = !Prefs.scene30fps } }
            item {
                val l = listOf(5, 0, 1, 2, 3, 4)
                OptRow("Chế độ hiệu năng", MusicPerf.name(Prefs.musicPerf) + if (Prefs.musicPerf == 5) " (đang: ${MusicPerf.name(MusicPerf.autoLevel)})" else "",
                    "Tự động: giảm hạt, làm mờ và độ phân giải cảnh khi TV bắt đầu giật. Hiệu năng: nền ảnh bìa, không cảnh động. OLED: nền đen, ít vùng sáng.",
                    onPrev = { Prefs.musicPerf = cyc(l, Prefs.musicPerf, -1); MusicPerf.autoLevel = 1 }) { Prefs.musicPerf = cyc(l, Prefs.musicPerf, 1); MusicPerf.autoLevel = 1 }
            }
            item { val l = listOf(500, 700, 900, 1200); OptRow("Thời gian chuyển cảnh", "${Prefs.sceneFadeMs} ms", onPrev = { Prefs.sceneFadeMs = cyc(l, Prefs.sceneFadeMs, -1) }) { Prefs.sceneFadeMs = cyc(l, Prefs.sceneFadeMs, 1) } }
            item { OptRow("Thông số âm thanh dưới tên bài", if (Prefs.showTech) "Hiện" else "Ẩn", "Codec, bitrate, tần số lấy mẫu — chỉ những gì nguồn phát thật sự cho biết") { Prefs.showTech = !Prefs.showTech } }
            item { Head("PRESET NHANH") }
            items(MusicThemes.PRESETS.size) { i ->
                val (n, cfg) = MusicThemes.PRESETS[i]
                OptRow(n, "Áp dụng") { MusicThemes.apply(cfg); Prefs.chillMode = false; Nav.toast.value = "Preset: $n" }
            }
            item { Head("CHỦ ĐỀ CỦA BẠN") }
            item { OptRow("Lưu giao diện hiện tại", "Lưu") { val n = MusicThemes.saveCurrent(); Nav.toast.value = "Đã lưu chủ đề “$n”" } }
            item { OptRow("Chủ đề ngẫu nhiên", "Đổi") { MusicThemes.random(); Nav.toast.value = "Đã đổi giao diện ngẫu nhiên" } }
            val themes = MusicThemes.list()
            items(themes.size) { i ->
                val (name, cfg) = themes[i]
                ThemeRow(name, Prefs.defaultTheme == name, { MusicThemes.apply(cfg); Nav.toast.value = "Đã áp dụng “$name”" },
                    { Prefs.defaultTheme = if (Prefs.defaultTheme == name) "" else name }, { MusicThemes.delete(name) })
            }
            item { Head("KHÁC") }
            item { OptRow("Đặt lại mặc định", "Đặt lại", if (Prefs.defaultTheme.isNotEmpty()) "Về chủ đề mặc định “${Prefs.defaultTheme}”" else null) { MusicThemes.resetDefaults(); Nav.toast.value = "Đã đặt lại giao diện nhạc" } }
        }
    }
}

@Composable
private fun ThemeRow(name: String, isDefault: Boolean, apply: () -> Unit, toggleDefault: () -> Unit, delete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Surface(onClick = apply, onLongClick = { open = !open }, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color(0x2EFFFFFF))) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text((if (isDefault) "★ " else "") + name, style = MaterialTheme.typography.titleSmall, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("OK áp dụng · giữ OK: thêm", style = MaterialTheme.typography.labelSmall, color = C.Text3)
            }
        }
        if (open) Row(Modifier.padding(start = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (isDefault) "Bỏ mặc định" else "Đặt làm mặc định", { toggleDefault(); open = false })
            Pill("Xoá", { delete(); open = false })
        }
    }
}

/**
 * Scene library: focusing a tile shows that scene live behind the panel; OK keeps it,
 * long-press OK marks it as a favourite (used by "Ngẫu nhiên").
 */
@Composable
fun SceneLibrary(current: String, preview: (String?) -> Unit, close: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { first.requestFocus() } }
    var focusedDesc by remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color(0x55000000), 1f to Color(0xEE000000)))) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Thư viện cảnh", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color.White, modifier = Modifier.padding(start = 48.dp))
            Text(focusedDesc.ifEmpty { "Dừng trên một cảnh để xem thử · OK chọn · giữ OK: yêu thích" }, style = MaterialTheme.typography.bodyMedium, color = C.Text2,
                modifier = Modifier.padding(start = 48.dp, top = 2.dp, bottom = 8.dp), maxLines = 1)
            val modes = listOf(Triple("auto", "Tự động theo bài", "Chọn cảnh theo không khí, ảnh bìa và nhịp của bài"),
                Triple("random", "Ngẫu nhiên", "Một cảnh yêu thích (hoặc bất kỳ) cho mỗi bài"), Triple(Scenes.ARTWORK, "Ảnh bìa album", "Nền là ảnh bìa làm mờ, ánh sáng theo màu bìa"))
            LazyColumn(Modifier.height(330.dp)) {
                item {
                    SceneRow("Chế độ", modes.map { it.first }, { id -> modes.first { it.first == id }.second }, current, first, { id ->
                        focusedDesc = modes.first { it.first == id }.third; preview(if (id == "auto" || id == "random") null else id)
                    }, close)
                }
                for (g in Scenes.groups) item {
                    val ids = Scenes.ALL.filter { it.group == g }.map { it.id }
                    SceneRow(g, ids, { Scenes.byId(it)?.name ?: it }, current, null, { id ->
                        val s = Scenes.byId(id); focusedDesc = (s?.desc ?: "") + if (id in SceneHealth.failed) " · TV này không vẽ được cảnh này" else ""; preview(id)
                    }, close)
                }
            }
        }
    }
}

@Composable
private fun SceneRow(title: String, ids: List<String>, name: (String) -> String, current: String, focus: FocusRequester?, onFocus: (String) -> Unit, close: () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = C.Text, modifier = Modifier.padding(start = 48.dp, top = 6.dp, bottom = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(ids) { i, id ->
                val s = Scenes.byId(id)
                val fav = id in Prefs.sceneFavs
                val sw = s?.swatch ?: when (id) { "auto" -> 0xFF3A2A70 to 0xFFFFB45A; "random" -> 0xFF0A3A40 to 0xFFFF6AD0; else -> 0xFF202028 to 0xFF8A8A9A }
                Surface(
                    onClick = { Prefs.sceneMode = id; close() },
                    onLongClick = { if (s != null || id == Scenes.ARTWORK) Prefs.sceneFavs = if (fav) Prefs.sceneFavs - id else Prefs.sceneFavs + id },
                    modifier = Modifier.size(178.dp, 100.dp).onFocusChanged { if (it.isFocused) onFocus(id) }
                        .then(if (i == 0 && focus != null) Modifier.focusRequester(focus) else Modifier),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
                    colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                    border = androidx.tv.material3.ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White))),
                ) {
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(sw.first), Color(sw.second))))) {
                        // A real frame of the scene (rendered from its own shader when the app was built).
                        if (s != null) AsyncImage("file:///android_asset/scenes/$id.jpg", null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else if (id == Scenes.ARTWORK) AsyncImage(PlayerManager.current.value?.let { it.thumb ?: thumbFor(it, true) }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xB3000000))))
                        Text(name(id), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Color.White,
                            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp), maxLines = 2)
                        Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (current == id) Text("Đang dùng", style = MaterialTheme.typography.labelSmall, color = Color.Black,
                                modifier = Modifier.background(Color(0xFFFFD9A0), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                            if (fav) Text("★", color = Color(0xFFFFD45A), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
}

/** Album story: only what the source actually provides; the rest says so. */
@UnstableApi
@Composable
fun AlbumStory(item: Item, reading: MusicMood.Reading?, labels: List<Pair<String, Float>>) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { first.requestFocus() } }
    PanelFrame("Thông tin bài hát", 620.dp) {
        LazyColumn(contentPadding = PaddingValues(bottom = 60.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(item.thumb ?: thumbFor(item, true), null, contentScale = ContentScale.Crop, modifier = Modifier.size(120.dp).clip(RoundedCornerShape(14.dp)))
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 3)
                        Text(item.author, style = MaterialTheme.typography.titleSmall, color = C.Text2)
                    }
                }
            }
            val none = "Nguồn không cung cấp"
            item { Fact("Album", none) }
            item { Fact("Năm phát hành", item.year ?: none) }
            item {
                val g = MusicMood.genreOf(item)
                Fact("Thể loại", item.genres ?: (if (g != null) "Chưa có từ nguồn · đoán theo tên bài: ${g.vi}" else none))
            }
            item { Fact("Thời lượng", if (item.duration > 0) formatDuration(item.duration) else none) }
            item { Fact("Nguồn phát", sourceName(item)) }
            item {
                val bpm = AudioSpectrum.bpm
                Fact("Nhịp (đo từ âm thanh)", when { bpm > 0 -> "${bpm.toInt()} BPM"; AudioSpectrum.live -> "Đang đo…"; else -> "Không đo được (âm thanh không phân tích được)" })
            }
            item { Fact("Ảnh bìa nhận diện được", labels.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.first } ?: "Chưa nhận diện được nội dung") }
            if (!item.description.isNullOrBlank()) item { Fact("Mô tả", item.description!!.take(500)) }
            item {
                Spacer(Modifier.height(10.dp))
                Text("Không khí: ${reading?.mood?.vi ?: "—"}${if (reading?.corrected == true) " (bạn đã chỉnh)" else ""}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                if (reading != null) Text("Dựa trên: " + reading.why.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = C.Text3)
                Text("Chỉnh lại nếu chưa đúng:", style = MaterialTheme.typography.labelMedium, color = C.Text2, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Box(Modifier.focusRequester(first)) { Pill("Tự động", { MusicMood.setOverride(item, null) }) } }
                    items(Mood.entries) { m -> Pill(m.vi, { MusicMood.setOverride(item, m); Nav.toast.value = "Không khí: ${m.vi}" }) }
                }
            }
        }
    }
}

@Composable
private fun Fact(k: String, v: String) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(k, style = MaterialTheme.typography.labelMedium, color = C.Text3)
        Text(v, style = MaterialTheme.typography.bodyLarge, color = Color.White)
    }
}

fun sourceName(item: Item): String = when {
    item.url.contains("music.youtube") -> "YouTube Music"
    item.url.contains("youtube") || item.url.contains("youtu.be") -> if (item.kind == vn.aio.core.model.Kind.SONG) "YouTube Music" else "YouTube"
    item.url.startsWith("subsonic") -> "Subsonic"
    item.url.startsWith("jellyfin") -> "Jellyfin"
    item.url.startsWith("radio") -> "Radio"
    item.url.startsWith("file") || item.url.startsWith("content") || item.url.startsWith("local") -> "Trên máy"
    else -> "Khác"
}

/** Queue: OK plays it; long-press for Phát tiếp theo / Lên / Xuống / Xoá. */
@UnstableApi
@Composable
fun QueuePanel(accent: Color) {
    val q by PlayerManager.queue.collectAsState()
    val idx by PlayerManager.index.collectAsState()
    val repeat by PlayerManager.repeat.collectAsState()
    var actionsFor by remember { mutableIntStateOf(-1) }
    val state = rememberLazyListState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { state.scrollToItem((idx - 1).coerceAtLeast(0)); kotlinx.coroutines.delay(80); runCatching { first.requestFocus() } }
    androidx.activity.compose.BackHandler(actionsFor >= 0) { actionsFor = -1 }
    PanelFrame("Hàng chờ · ${q.size} bài") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            Pill("Trộn", { PlayerManager.shuffleQueue(); Nav.toast.value = "Đã trộn hàng chờ" })
            Pill(when (repeat) { 1 -> "Lặp tất cả"; 2 -> "Lặp một bài"; else -> "Không lặp" }, { PlayerManager.cycleRepeat() })
        }
        if (q.size <= idx + 1) Text("Đang tìm bài tiếp theo từ radio YouTube Music…", style = MaterialTheme.typography.bodyMedium, color = C.Text2, modifier = Modifier.padding(bottom = 8.dp))
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = 80.dp)) {
            itemsIndexed(q, key = { i, it -> "${it.key}#$i" }) { i, it ->
                Column {
                    Surface(
                        onClick = { actionsFor = -1; PlayerManager.skipTo(i) }, onLongClick = { actionsFor = if (actionsFor == i) -1 else i },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).then(if (i == idx) Modifier.focusRequester(first) else Modifier),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                        colors = ClickableSurfaceDefaults.colors(containerColor = if (i == idx) accent.copy(alpha = 0.18f) else Color.Transparent, focusedContainerColor = Color(0x33FFFFFF)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(it.thumb ?: thumbFor(it), null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(it.title, style = MaterialTheme.typography.titleSmall, color = if (i == idx) accent else C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(it.author, style = MaterialTheme.typography.labelMedium, color = C.Text3, maxLines = 1)
                            }
                            if (i == idx) Text("Đang phát", style = MaterialTheme.typography.labelMedium, color = accent)
                            else if (i == idx + 1) Text("Tiếp theo", style = MaterialTheme.typography.labelMedium, color = C.Text2)
                        }
                    }
                    if (actionsFor == i) Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (i != idx) Pill("Phát tiếp theo", { PlayerManager.playNextFromQueue(i); actionsFor = -1 })
                        if (i > 0) Pill("▲ Lên", { PlayerManager.moveInQueue(i, -1); actionsFor = i - 1 })
                        if (i < q.lastIndex) Pill("▼ Xuống", { PlayerManager.moveInQueue(i, 1); actionsFor = i + 1 })
                        if (i != idx) Pill("Xoá", { PlayerManager.removeFromQueue(i); actionsFor = -1 })
                    }
                }
            }
        }
    }
}

/**
 * What is really known about the audio, for the small line under the title: codec, bitrate,
 * sample rate / bit depth, channels — from the decoder's format or the source's declared stream.
 * Unknown parts are simply left out ("AUDIO" if nothing is known). LOSSLESS only for lossless
 * codecs; HI-RES only with a known ≥24-bit depth above 48 kHz.
 */
@UnstableApi
fun audioTechLine(): String {
    val f = PlayerManager.exo.audioFormat ?: return "AUDIO"
    val mime = f.sampleMimeType ?: f.containerMimeType ?: ""
    val codec = when {
        mime.contains("opus") -> "OPUS"; mime.contains("mp4a") -> "AAC"; mime.contains("mpeg") && !mime.contains("mpegurl") -> "MP3"
        mime.contains("flac") -> "FLAC"; mime.contains("alac") -> "ALAC"; mime.contains("vorbis") -> "VORBIS"
        mime.contains("eac3-joc") -> "DOLBY ATMOS"; mime.contains("eac3") -> "E-AC-3"; mime.contains("ac3") -> "AC-3"; mime.contains("ac4") -> "AC-4"
        mime.contains("dts") -> "DTS"; mime.contains("true-hd") || mime.contains("truehd") -> "TRUEHD"; mime.contains("raw") -> "PCM"
        else -> "AUDIO"
    }
    val lossless = codec in setOf("FLAC", "ALAC", "PCM", "TRUEHD")
    val kbps = (f.averageBitrate.takeIf { it > 0 } ?: f.bitrate.takeIf { it > 0 })?.let { it / 1000 } ?: PlayerManager.sourceAudioKbps.takeIf { it > 0 }
    val bits = when (f.pcmEncoding) {
        androidx.media3.common.C.ENCODING_PCM_16BIT -> 16; androidx.media3.common.C.ENCODING_PCM_24BIT -> 24
        androidx.media3.common.C.ENCODING_PCM_32BIT, androidx.media3.common.C.ENCODING_PCM_FLOAT -> 32; else -> 0
    }
    val rate = f.sampleRate.takeIf { it > 0 }
    val ch = when (f.channelCount) { 1 -> "MONO"; 2 -> "STEREO"; 6 -> "5.1"; 8 -> "7.1"; else -> null }
    return listOfNotNull(
        codec,
        if (lossless && bits > 0 && rate != null) "$bits-bit / ${fmtKhz(rate)}" else rate?.let { fmtKhz(it) },
        if (!lossless) kbps?.let { "$it kbps" } else null,
        ch,
        if (lossless) (if (bits >= 24 && (rate ?: 0) > 48000) "HI-RES LOSSLESS" else "LOSSLESS") else null,
    ).joinToString("  ·  ")
}

private fun fmtKhz(hz: Int) = (hz / 1000f).let { if (it % 1f == 0f) "${it.toInt()} kHz" else "%.1f kHz".format(it) }

/**
 * Lyrics sync tool: nudge the lyrics earlier/later for this song (saved per song), while the
 * current line plays right here to check it.
 */
@UnstableApi
@Composable
fun LyricsSync(item: Item, lines: List<vn.aio.core.model.LyricLine>?, accent: Color, mood: Mood?, genre: Genre?, clock: () -> Long) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { first.requestFocus() } }
    var off by remember(item.key) { mutableIntStateOf(LyricsTiming.songOffset) }
    fun set(v: Int) { LyricsTiming.setOffset(item.key, v); off = LyricsTiming.songOffset }
    PanelFrame("Đồng bộ lời bài này", 640.dp) {
        Text("Nếu lời chạy trước tiếng hát, bấm “Trễ hơn”; chạy sau thì “Sớm hơn”. Lưu riêng cho bài này.",
            style = MaterialTheme.typography.bodyMedium, color = C.Text2)
        Spacer(Modifier.height(14.dp))
        Text((if (off > 0) "Sớm hơn " else if (off < 0) "Trễ hơn " else "Đúng mốc gốc ") + (if (off != 0) "%.1f giây".format(kotlin.math.abs(off) / 1000f) else ""),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFFFFD9A0))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("−1 giây", { set(off - 1000) })
            Box(Modifier.focusRequester(first)) { Pill("−0.1", { set(off - 100) }) }
            Pill("+0.1", { set(off + 100) })
            Pill("+1 giây", { set(off + 1000) })
            Pill("Về 0", { set(0) })
        }
        Text("(−) trễ hơn · (+) sớm hơn · tối đa ±5 giây", style = MaterialTheme.typography.labelSmall, color = C.Text3, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(24.dp))
        Text("Câu đang hát", style = MaterialTheme.typography.labelLarge, color = C.Text3)
        Box(Modifier.fillMaxWidth().height(200.dp)) {
            LyricsStage(lines, false, "cinematic", accent, mood, genre, false, clock, Modifier.fillMaxSize(), scale = 0.8f)
        }
    }
}
