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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C as MC
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.aio.core.data.Media
import vn.aio.core.designsystem.*
import vn.aio.core.model.StreamOption
import vn.songtv.app.data.Prefs
import vn.songtv.app.player.Lang
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.player.SubChoice
import vn.songtv.app.player.Subs

val subSizesSp = listOf(18, 23, 28, 34)

/** App-drawn subtitles (external files), styled from Settings, above the video. */
@Composable
fun SubtitleOverlay(modifier: Modifier = Modifier) {
    val t by Subs.text.collectAsState()
    val v by Prefs.version.collectAsState()
    @Suppress("UNUSED_EXPRESSION") v
    if (t.isBlank()) return
    val size = subSizesSp[Prefs.subSize.coerceIn(0, 3)].sp
    Box(modifier.fillMaxWidth().padding(horizontal = 80.dp), contentAlignment = Alignment.BottomCenter) {
        Text(
            t, textAlign = TextAlign.Center, color = Color.White,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = size, lineHeight = size * 1.25f, fontWeight = FontWeight.SemiBold,
                shadow = if (Prefs.subBg) null else Shadow(Color.Black, Offset(0f, 2f), 6f),
            ),
            modifier = if (Prefs.subBg) Modifier.background(Color(0xB3000000), RoundedCornerShape(6.dp)).padding(horizontal = 12.dp, vertical = 4.dp) else Modifier,
        )
    }
}

/** Right-side drawer shell (Stremio-style side menu, AIO TV look). */
@Composable
private fun Drawer(title: String, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x66000000)), contentAlignment = Alignment.CenterEnd) {
        Column(Modifier.fillMaxHeight().width(440.dp).background(Color(0xF20E0F13)).padding(top = 36.dp, start = 26.dp, end = 26.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = C.Text)
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun OptionRow(text: String, sub: String? = null, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 46.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0x1FFFFFFF) else Color.Transparent, contentColor = C.Text,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SectionLabel(t: String) {
    Text(t.uppercase(), style = MaterialTheme.typography.labelMedium, color = C.Text3, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp))
}

/**
 * "Phụ đề | Âm thanh | Hình ảnh": one translucent panel with three big tabs; each tab opens only
 * its own options (no long list to scroll). Languages on the left, choices on the right.
 */
@UnstableApi
@Composable
fun AvPanel(initialTab: Int, close: () -> Unit) {
    var tab by remember { mutableIntStateOf(initialTab) }
    val tabFocus = remember { List(3) { FocusRequester() } }
    LaunchedEffect(Unit) { delay(80); runCatching { tabFocus[initialTab].requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0x33000000)), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.fillMaxHeight().width(640.dp)
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0x99090A0E), Color(0xE6090A0E))), RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp))
                .padding(top = 30.dp, start = 28.dp, end = 28.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Phụ đề", "Âm thanh", "Hình ảnh").forEachIndexed { i, t ->
                    BigTab(t, tab == i, Modifier.focusRequester(tabFocus[i])) { tab = i }
                }
            }
            Spacer(Modifier.height(16.dp))
            when (tab) {
                0 -> SubtitleTab()
                1 -> AudioTab()
                else -> VideoTab()
            }
        }
    }
}

@Composable
private fun BigTab(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(52.dp).width(184.dp).onFocusChangedSelect(onClick),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0x40FFFFFF) else Color(0x14FFFFFF), contentColor = C.Text,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium))
        }
    }
}

/** Moving onto a tab opens it (no need to press OK), like the TV's own settings. */
private fun Modifier.onFocusChangedSelect(select: () -> Unit) = this.then(
    Modifier.onFocusChanged { if (it.isFocused) select() }
)

@UnstableApi
@Composable
private fun SubtitleTab() {
    val choices by Subs.choices.collectAsState()
    val sel by Subs.selected.collectAsState()
    val delayMs by Subs.delayMs.collectAsState()
    val loading by Subs.loading.collectAsState()
    val v by Prefs.version.collectAsState()
    @Suppress("UNUSED_EXPRESSION") v
    val langs = remember(choices) { choices.filter { it !is SubChoice.Off }.groupBy { Lang.code(it.lang) } }
    var lang by remember(choices) { mutableStateOf(if (sel is SubChoice.Off) langs.keys.firstOrNull() else Lang.code(sel.lang)) }
    Row(Modifier.fillMaxWidth().height(250.dp)) {
        // Languages
        LazyColumn(Modifier.width(220.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item { OptionRow("Tắt phụ đề", null, selected = sel is SubChoice.Off) { Subs.select(SubChoice.Off) } }
            langs.forEach { (code, list) ->
                item(key = code) {
                    OptionRow("${Lang.name(code)} (${list.size})", null, selected = lang == code && sel !is SubChoice.Off && Lang.code(sel.lang) == code) { lang = code }
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        // Versions of the chosen language
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val list = langs[lang].orEmpty()
            if (list.isEmpty()) item {
                Text(if (App_hasSubtitleAddon()) "Không có phụ đề cho nội dung này." else "Chưa có add-on phụ đề. Cài OpenSubtitles ở Cài đặt → Tài khoản & nguồn.",
                    style = MaterialTheme.typography.bodySmall, color = C.Text3, modifier = Modifier.padding(8.dp))
            }
            list.forEachIndexed { i, c -> item(key = "$lang$i") { OptionRow(c.label, null, selected = c == sel) { Subs.select(c) } } }
            if (loading) item { Text("Đang tải phụ đề…", style = MaterialTheme.typography.bodySmall, color = C.Text2, modifier = Modifier.padding(8.dp)) }
        }
    }
    SectionLabel("Đồng bộ thời gian (mỗi lần 0,1 giây)")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("−1", { Subs.shift(-1000) }); Pill("−0,1", { Subs.shift(-100) })
        Text("%+.1f s".format(delayMs / 1000f).replace('.', ','), style = MaterialTheme.typography.titleMedium, color = C.Text, modifier = Modifier.width(64.dp), textAlign = TextAlign.Center)
        Pill("+0,1", { Subs.shift(100) }); Pill("+1", { Subs.shift(1000) })
        if (delayMs != 0L) Pill("Về 0", { Subs.shift(-delayMs) })
    }
    SectionLabel("Cỡ chữ & nền")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Nhỏ", "Vừa", "Lớn", "Rất lớn").forEachIndexed { i, n -> Pill(n, { Prefs.subSize = i }, selected = Prefs.subSize == i) }
        Spacer(Modifier.width(8.dp))
        Pill("Nền tối", { Prefs.subBg = true }, selected = Prefs.subBg)
        Pill("Viền", { Prefs.subBg = false }, selected = !Prefs.subBg)
    }
    Text("Lần sau tự chọn: " + Prefs.subLang.let { if (it == "off") "Tắt" else if (it.isBlank()) "Tiếng Việt (mặc định)" else Lang.name(it) },
        style = MaterialTheme.typography.bodySmall, color = C.Text3, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
}

@UnstableApi
@Composable
private fun AudioTab() {
    var tick by remember { mutableIntStateOf(0) }
    val audios = remember(tick) { PlayerManager.tracks(MC.TRACK_TYPE_AUDIO) }
    val cur = remember(tick) { PlayerManager.selectedTrack(MC.TRACK_TYPE_AUDIO) }
    LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (audios.isEmpty()) item { Text("Nguồn này chỉ có một rãnh âm thanh.", style = MaterialTheme.typography.bodyMedium, color = C.Text2, modifier = Modifier.padding(8.dp)) }
        audios.forEachIndexed { i, a ->
            item(key = "a$i") {
                OptionRow(a.label, if (a.supported) null else "TV/loa không giải mã được định dạng này", selected = a == cur) {
                    if (!a.supported) { vn.songtv.app.ui.Nav.toast.value = "TV không phát được ${a.label}. Nối loa/AVR hỗ trợ qua HDMI (passthrough) hoặc chọn rãnh khác."; return@OptionRow }
                    PlayerManager.selectTrack(MC.TRACK_TYPE_AUDIO, a)
                    Prefs.audioLang = Lang.code(PlayerManager.exo.currentTracks.groups.getOrNull(a.group)?.getTrackFormat(a.track)?.language).let { if (it == "vi") "" else it }
                    PlayerManager.current.value?.let { vn.songtv.app.player.TitleMemory.saveAudio(it, Prefs.audioLang) }
                    tick++
                }
            }
        }
        item {
            Text("Dolby / DTS: nếu TV nối loa hoặc AVR qua HDMI (ARC/eARC) có hỗ trợ, tín hiệu được chuyển thẳng ra loa (passthrough). Ngôn ngữ bạn chọn được nhớ cho lần sau.",
                style = MaterialTheme.typography.bodySmall, color = C.Text3, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
        }
    }
}

@UnstableApi
@Composable
private fun VideoTab() {
    var tick by remember { mutableIntStateOf(0) }
    val videos = remember(tick) { PlayerManager.tracks(MC.TRACK_TYPE_VIDEO) }
    val cur = remember(tick) { PlayerManager.selectedTrack(MC.TRACK_TYPE_VIDEO) }
    val resize by PlayerManager.resizeMode.collectAsState()
    val stats by PlayerManager.showStats.collectAsState()
    LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { SectionLabel("Khung hình") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Vừa màn hình", "Phóng to", "Kéo giãn").forEachIndexed { i, n -> Pill(n, { PlayerManager.resizeMode.value = i }, selected = resize == i) }
            }
        }
        item { SectionLabel("Thông tin nguồn phát") }
        item { OptionRow(if (stats) "Đang hiện — bấm để ẩn" else "Hiện thông số theo thời gian thực", "Độ phân giải, codec, HDR, âm thanh, bộ giải mã, bộ đệm, mạng, khung hình rớt", selected = stats) {
            PlayerManager.showStats.value = !stats } }
        if (videos.size > 1) {
            item { SectionLabel("Chất lượng hình ảnh") }
            item { OptionRow("Tự động (tốt nhất TV hỗ trợ)", null, selected = false) { PlayerManager.autoTrack(MC.TRACK_TYPE_VIDEO); tick++ } }
            videos.forEachIndexed { i, vt ->
                item(key = "v$i") {
                    OptionRow(vt.label, if (vt.supported) null else "TV không giải mã được", selected = vt == cur) {
                        if (vt.supported) { PlayerManager.selectTrack(MC.TRACK_TYPE_VIDEO, vt); tick++ }
                    }
                }
            }
        } else if (videos.size == 1) item {
            Text("Hình ảnh: ${videos[0].label}", style = MaterialTheme.typography.bodyMedium, color = C.Text2, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
        }
    }
}

private fun App_hasSubtitleAddon() = runCatching { vn.songtv.app.App.stremio.hasSubtitleAddon }.getOrDefault(false)

/** "Nguồn phát": switch to another link of the same movie/episode and continue at the same time. */
@UnstableApi
@Composable
fun SourcesDrawer(close: () -> Unit) {
    val item by PlayerManager.current.collectAsState()
    val it = item ?: return
    var list by remember(it.key) { mutableStateOf(PlayerManager.streamsFor[it.key]) }
    LaunchedEffect(it.key) {
        if (list == null) list = runCatching { Media.streams(it) }.getOrDefault(emptyList()).also { l -> PlayerManager.streamsFor[it.key] = l }
    }
    val cur = PlayerManager.currentStream()
    val first = remember { FocusRequester() }
    LaunchedEffect(list) { delay(80); runCatching { first.requestFocus() } }
    Drawer("Nguồn phát") {
        val l = list
        when {
            l == null -> Loading(Modifier.fillMaxWidth().height(120.dp))
            l.none { s -> s.unsupported == null } -> Text("Không có nguồn khác phát được.", style = MaterialTheme.typography.bodyMedium, color = C.Text2)
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val playable: List<StreamOption> = l.filter { s -> s.unsupported == null && !PlayerManager.isYouTube(s.url) }
                playable.forEachIndexed { i, s ->
                    item(key = "s$i") {
                        OptionRow(s.source, s.title.replace('\n', ' '), selected = s.url == cur?.url,
                            modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) {
                            if (s.url != cur?.url) { PlayerManager.switchStream(s); close() }
                        }
                    }
                }
            }
        }
    }
}

/** YouTube comments (pinned/hearted marks, likes, replies count), paged with "Xem thêm". */
@UnstableApi
@Composable
fun CommentsDrawer(close: () -> Unit) {
    val item by PlayerManager.current.collectAsState()
    val it = item ?: return
    var list by remember(it.key) { mutableStateOf<List<vn.aio.core.model.Comment>?>(null) }
    var more by remember(it.key) { mutableStateOf<(suspend () -> vn.aio.core.model.CommentPage)?>(null) }
    var err by remember(it.key) { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(it.key) {
        runCatching { Media.comments(it) }.onSuccess { p -> list = p?.items ?: emptyList(); more = p?.more }.onFailure { e -> err = e.message; list = emptyList() }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(list != null) { delay(80); runCatching { first.requestFocus() } }
    Drawer("Bình luận") {
        val l = list
        when {
            l == null -> Loading(Modifier.fillMaxWidth().height(120.dp))
            l.isEmpty() -> Text(err ?: "Không có bình luận (hoặc video đã tắt bình luận).", style = MaterialTheme.typography.bodyMedium, color = C.Text2)
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                l.forEachIndexed { i, c ->
                    item(key = i) {
                        Surface(
                            onClick = {}, modifier = (if (i == 0) Modifier.focusRequester(first) else Modifier).fillMaxWidth(),
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = C.Text, focusedContainerColor = Color(0x26FFFFFF), focusedContentColor = C.Text),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(listOfNotNull(if (c.pinned) "📌 Đã ghim" else null, c.author, c.date).joinToString(" • "),
                                    style = MaterialTheme.typography.labelMedium, color = C.Text2, maxLines = 1)
                                Text(c.text, style = MaterialTheme.typography.bodyMedium, color = C.Text)
                                val meta = listOfNotNull(c.likes.takeIf { x -> x.isNotBlank() }?.let { x -> "👍 $x" }, if (c.hearted) "❤ Tác giả đã thích" else null,
                                    if (c.replies > 0) "${c.replies} trả lời" else null).joinToString("   ")
                                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelSmall, color = C.Text3)
                            }
                        }
                    }
                }
                more?.let { m ->
                    item(key = "more") {
                        Pill("Xem thêm bình luận", {
                            more = null
                            scope.launchSafe { val p = m(); list = (list ?: emptyList()) + p.items; more = p.more }
                        })
                    }
                }
            }
        }
    }
}

private fun kotlinx.coroutines.CoroutineScope.launchSafe(block: suspend () -> Unit) {
    val scope: kotlinx.coroutines.CoroutineScope = this
    scope.launch { runCatching { block() } }
}

/** Description and chapters of the current YouTube video; a chapter jumps to its start. */
@UnstableApi
@Composable
fun AboutDrawer(close: () -> Unit) {
    val info by PlayerManager.info.collectAsState()
    val si = info
    val first = remember { FocusRequester() }
    LaunchedEffect(si) { delay(80); runCatching { first.requestFocus() } }
    Drawer("Mô tả & chương") {
        if (si == null) { Text("Không có mô tả.", color = C.Text2); return@Drawer }
        val (desc, chapters) = remember(si) { vn.aio.provider.youtube.YouTubeApi.about(si) }
        LazyColumn(contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item {
                Text(listOfNotNull(si.uploaderName, if (si.viewCount >= 0) "${vn.aio.core.model.formatCount(si.viewCount)} lượt xem" else null, si.textualUploadDate,
                    if (si.likeCount >= 0) "👍 ${vn.aio.core.model.formatCount(si.likeCount)}" else null).joinToString(" • "),
                    style = MaterialTheme.typography.labelLarge, color = C.Text2)
            }
            if (chapters.isNotEmpty()) {
                item { SectionLabel("Chương") }
                chapters.forEachIndexed { i, (t, sec) ->
                    item(key = "ch$i") {
                        OptionRow(t, vn.aio.core.model.formatDuration(sec.toLong()).ifBlank { "0:00" }, selected = false,
                            modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) {
                            PlayerManager.exo.seekTo(sec * 1000L); close()
                        }
                    }
                }
            }
            item { SectionLabel("Mô tả") }
            item {
                Surface(onClick = {}, modifier = if (chapters.isEmpty()) Modifier.focusRequester(first) else Modifier,
                    colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = C.Text, focusedContainerColor = Color(0x14FFFFFF), focusedContentColor = C.Text),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) {
                    Text(desc.ifBlank { "Không có mô tả." }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
                }
            }
        }
    }
}


/** Real-time technical overlay (top-right): what is actually playing and how well. */
@UnstableApi
@Composable
fun TechInfoOverlay(modifier: Modifier = Modifier) {
    val on by PlayerManager.showStats.collectAsState()
    if (!on) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(500); tick++ } }
    val lines = remember(tick) {
        val p = PlayerManager.exo
        val v = p.videoFormat; val a = p.audioFormat
        val disp = (ctx as? android.app.Activity)?.window?.decorView?.display
        val bw = androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.getSingletonInstance(ctx).bitrateEstimate
        val src = PlayerManager.currentStream()
        buildList {
            if (src != null) add("Nguồn" to "${src.source} • ${vn.aio.core.model.StreamTags.parse(src.title).let { t -> listOf(t.qualityLabel, t.sizeLabel, t.source).filter { it.isNotBlank() && it != "?" }.joinToString(" ") }}")
            if (v != null) add("Hình ảnh" to listOf("${v.width}×${v.height}", vn.songtv.app.player.Formats.codec(v.sampleMimeType), vn.songtv.app.player.Formats.hdr(v),
                if (v.frameRate > 0) "%.3f fps".format(v.frameRate) else "", vn.songtv.app.player.Formats.bitrate(v.bitrate)).filter { it.isNotBlank() }.joinToString(" • "))
            PlayerManager.videoDecoder?.let { add("Giải mã hình" to it + if (it.startsWith("c2.android") || it.startsWith("OMX.google")) " (phần mềm)" else " (phần cứng)") }
            if (a != null) add("Âm thanh" to listOf(a.language?.let { Lang.name(it) } ?: "", vn.songtv.app.player.Formats.codec(a.sampleMimeType),
                vn.songtv.app.player.Formats.channels(a.channelCount), if (a.sampleRate > 0) "${a.sampleRate / 1000} kHz" else "", vn.songtv.app.player.Formats.bitrate(a.bitrate)).filter { it.isNotBlank() }.joinToString(" • "))
            add("Giải mã tiếng" to (PlayerManager.audioDecoder ?: if (a != null) "passthrough qua HDMI / không cần giải mã" else "—"))
            add("Phụ đề" to Subs.selected.value.let { s -> if (s is SubChoice.Off) "Tắt" else "${Lang.name(s.lang)} • ${s.label}" + if (Subs.delayMs.value != 0L) " • lệch %+.1f s".format(Subs.delayMs.value / 1000f) else "" })
            disp?.mode?.let { m -> add("Màn hình" to "${m.physicalWidth}×${m.physicalHeight} @ %.2f Hz".format(m.refreshRate)) }
            add("Bộ đệm" to "%.1f s".format((p.bufferedPosition - p.currentPosition).coerceAtLeast(0) / 1000f) + " • mạng ≈ ${vn.songtv.app.player.Formats.bitrate(bw.toInt().coerceAtLeast(0))}")
            p.videoDecoderCounters?.let { c -> add("Khung hình" to "đã hiện ${c.renderedOutputBufferCount} • rớt ${c.droppedBufferCount} • bỏ qua ${c.skippedOutputBufferCount}") }
        }
    }
    Column(modifier.width(470.dp).background(Color(0xCC000000), RoundedCornerShape(12.dp)).padding(14.dp)) {
        Text("Thông tin nguồn phát", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
        Spacer(Modifier.height(6.dp))
        lines.forEach { (k, v) ->
            Row { Text(k, style = MaterialTheme.typography.labelMedium, color = Color(0xB3FFFFFF), modifier = Modifier.width(110.dp)); Text(v, style = MaterialTheme.typography.labelMedium, color = Color.White) }
        }
    }
}
