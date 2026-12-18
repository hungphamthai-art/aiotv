package vn.songtv.app.ui.screens

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material.icons.rounded.Check
import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.aio.core.data.Media
import vn.aio.core.designsystem.*
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.StreamOption
import vn.aio.core.provider.AuthProvider
import vn.aio.core.provider.AuthState
import vn.songtv.app.App
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen

// =====================================================================
// Stream picker (P6/P7)
// =====================================================================

/** Remembers that this item's source list was skipped once, so coming back shows the list. */
internal object StreamAuto { var skipFor: String? = null }

/** Lists every source the viewer's providers offer for a movie or episode; playable ones first. */
@UnstableApi
@Composable
fun StreamsScreen(item: Item) {
    var list by remember { mutableStateOf<List<Pair<StreamOption, vn.aio.core.model.StreamTags>>?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var filter by remember { mutableIntStateOf(0) } // 0 all, 2160, 1080, 720, 480 (≤)
    var remembered by remember { mutableStateOf<StreamOption?>(null) }
    LaunchedEffect(item.url, retry) {
        list = null
        val got = runCatching { Media.streams(item) }.getOrDefault(emptyList())
        // Highest quality first, then biggest file; torrents / external links at the end.
        val sorted = got.map { it to vn.aio.core.model.StreamTags.parse(it.title) }.sortedWith(vn.aio.core.model.StreamTags.order)
        // What was chosen for this film/series before goes first (resume, next episode).
        val mem = vn.songtv.app.player.TitleMemory.best(item, got)
        list = if (mem == null) sorted else sorted.sortedBy { if (it.first == mem) 0 else 1 }
        remembered = mem
        // Chosen before for this film / series: play it straight away (subtitles and audio follow
        // the remembered languages). Back from the player returns here to pick another one.
        if (mem != null && mem.unsupported == null && !PlayerManager.isYouTube(mem.url) && StreamAuto.skipFor != item.key) {
            StreamAuto.skipFor = item.key
            Nav.toast.value = "Phát nguồn đã chọn lần trước · Quay lại để đổi nguồn"
            vn.songtv.app.data.Prefs.lastSource = mem.source
            PlayerManager.playStream(item, mem)
            Nav.go(Screen.Video)
        } else if (StreamAuto.skipFor == item.key) StreamAuto.skipFor = null
        PlayerManager.streamsFor[item.key] = list!!.map { it.first }
    }
    val first = remember { FocusRequester() }
    val l = list
    LaunchedEffect(l) { if (!l.isNullOrEmpty()) { delay(100); runCatching { first.requestFocus() } } }
    val last = vn.songtv.app.data.Prefs.lastSource

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Chọn nguồn phát", item.title)
        when {
            l == null -> Loading(Modifier.fillMaxWidth().height(200.dp))
            l.isEmpty() -> Message(
                "Chưa có nguồn phát",
                "Các nguồn của bạn chưa có link cho nội dung này. Phim và series cần add-on Stremio có link trực tiếp " +
                    "(thêm ở Cài đặt → Tài khoản & nguồn); hoặc phim nằm trên máy chủ Jellyfin của bạn.",
                "Tài khoản & nguồn" to { Nav.go(Screen.Accounts) },
            )
            else -> {
                val counts = mapOf(2160 to l.count { it.second.height >= 2160 }, 1080 to l.count { it.second.height in 1080..2159 },
                    720 to l.count { it.second.height in 720..1079 }, 480 to l.count { it.second.height in 1..719 })
                Row(Modifier.padding(start = 48.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Tất cả (${l.size})", { filter = 0 }, selected = filter == 0)
                    listOf(2160 to "4K", 1080 to "1080p", 720 to "720p", 480 to "≤ 480p").forEach { (h, n) ->
                        if ((counts[h] ?: 0) > 0) Pill("$n (${counts[h]})", { filter = h }, selected = filter == h)
                    }
                }
                val shown = l.filter { (_, t) ->
                    when (filter) { 0 -> true; 2160 -> t.height >= 2160; 1080 -> t.height in 1080..2159; 720 -> t.height in 720..1079; else -> t.height in 1..719 }
                }
                StreamHeader()
                LazyColumn(contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(shown.size) { i ->
                        val (s, t) = shown[i]
                        StreamRow(s, t, if (i == 0) Modifier.focusRequester(first) else Modifier,
                            lastUsed = if (remembered != null) s == remembered else s.source == last && s.unsupported == null) {
                            when {
                                s.unsupported != null -> Nav.toast.value = s.unsupported
                                PlayerManager.isYouTube(s.url) -> { PlayerManager.playOne(Item(s.url, "${item.title} (YouTube)", kind = Kind.VIDEO), audio = false); Nav.go(Screen.Video) }
                                else -> { vn.songtv.app.data.Prefs.lastSource = s.source; PlayerManager.playStream(item, s); Nav.go(Screen.Video) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val colQ = 64.dp; private val colSize = 86.dp; private val colVideo = 150.dp; private val colAudio = 120.dp; private val colSrc = 84.dp; private val colAddon = 140.dp

@Composable
private fun StreamHeader() {
    Row(Modifier.padding(start = 66.dp, end = 66.dp, bottom = 4.dp)) {
        listOf("Chất lượng" to colQ, "Dung lượng" to colSize, "Hình ảnh" to colVideo, "Âm thanh" to colAudio, "Bản" to colSrc, "Add-on" to colAddon).forEach { (t, w) ->
            Text(t, style = MaterialTheme.typography.labelMedium, color = C.Text3, modifier = Modifier.width(w))
        }
        Text("Tên tệp", style = MaterialTheme.typography.labelMedium, color = C.Text3)
    }
}

@Composable
private fun StreamRow(s: StreamOption, t: vn.aio.core.model.StreamTags, modifier: Modifier, lastUsed: Boolean = false, onClick: () -> Unit) {
    val ok = s.unsupported == null
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = C.Surface, contentColor = if (ok) C.Text else C.Text3,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val qColor = when { t.height >= 2160 -> Color(0xFFF5C518); t.height >= 1080 -> Color(0xFF6BE3A4); else -> Color.Unspecified }
            Text(t.qualityLabel, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black), color = if (ok) qColor else Color.Unspecified, modifier = Modifier.width(colQ))
            Text(t.sizeLabel.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(colSize))
            Text(listOf(t.hdr, t.codec).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.width(colVideo))
            Text(t.audio.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.width(colAudio))
            Text(t.source.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.width(colSrc))
            Column(Modifier.width(colAddon)) {
                Text(s.source.ifBlank { "Nguồn" }, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (lastUsed) Text("đã chọn lần trước", style = MaterialTheme.typography.labelSmall)
            }
            Column(Modifier.weight(1f)) {
                Text(s.title.lineSequence().drop(1).joinToString(" ").ifBlank { s.title }, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val extra = listOfNotNull(
                    if (t.seeders > 0) "👤 ${t.seeders}" else null,
                    if (ok && s.subtitles.isNotEmpty()) "${s.subtitles.size} phụ đề" else null,
                    s.unsupported,
                ).joinToString(" • ")
                if (extra.isNotBlank()) Text(extra, style = MaterialTheme.typography.labelSmall, maxLines = 2)
            }
        }
    }
}

// =====================================================================
// Accounts & sources (P6/P8)
// =====================================================================

/** Sign-ins for Stremio, Jellyfin and Navidrome/Subsonic; Stremio add-ons; IPTV; files on this TV. */
@Composable
fun AccountsScreen() {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 80.dp)) {
        item { ScreenTitle("Tài khoản & nguồn nội dung", "Chỉ lưu trên TV này, mã hoá bằng Android Keystore. NEXORA không có máy chủ riêng.") }
        item { YouTubeSection() }
        item { GoogleHistorySection() }
        item { StremioSection() }
        item {
            ServerLogin("Jellyfin", "Máy chủ phim, nhạc của bạn. Ví dụ http://192.168.1.10:8096", App.jellyfin.auth!!, needServer = true) {
                Cache.clear()
            }
        }
        item {
            ServerLogin("Navidrome / Subsonic", "Máy chủ nhạc của bạn. Ví dụ http://192.168.1.10:4533", App.subsonic.auth!!, needServer = true) {
                Cache.clear()
            }
        }
        item { LocalSection() }
        item {
            Block("Danh sách kênh IPTV", "Thêm địa chỉ M3U trong mục Truyền hình.") {
                Pill("Mở cài đặt IPTV", { Nav.mode.value = vn.songtv.app.ui.Mode.LIVE; Nav.go(Screen.IptvSetup) }, icon = Icons.Rounded.PlayArrow)
            }
        }
    }
}

@Composable
private fun Block(title: String, desc: String?, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 48.dp, vertical = 12.dp).widthIn(max = 820.dp)
        .background(C.Surface, RoundedCornerShape(16.dp)).padding(22.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = C.Text)
        desc?.let { Spacer(Modifier.height(4.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = C.Text2) }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
private fun ServerLogin(title: String, hint: String, auth: AuthProvider, needServer: Boolean, onChange: () -> Unit) {
    val state by auth.state.collectAsState()
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    Block(title, hint) {
        val s = state
        if (s is AuthState.SignedIn) {
            Text("Đã đăng nhập: ${s.account.displayName}" + (s.account.server?.let { " • $it" } ?: ""), style = MaterialTheme.typography.titleSmall, color = C.Text)
            Spacer(Modifier.height(10.dp))
            Pill("Đăng xuất", { scope.launch { auth.signOut(); onChange(); msg = "Đã đăng xuất." } }, icon = Icons.Rounded.Logout)
        } else {
            if (needServer) { TvTextField(server, { server = it }, "Địa chỉ máy chủ", keyboard = KeyboardType.Uri); Spacer(Modifier.height(8.dp)) }
            TvTextField(user, { user = it }, if (needServer) "Tên đăng nhập" else "Email", keyboard = if (needServer) KeyboardType.Text else KeyboardType.Email)
            Spacer(Modifier.height(8.dp))
            TvTextField(pass, { pass = it }, "Mật khẩu (không được lưu)", password = true)
            Spacer(Modifier.height(12.dp))
            Pill(if (busy) "Đang đăng nhập…" else "Đăng nhập", {
                if (busy) return@Pill
                busy = true; msg = null
                scope.launch {
                    val pw = pass.toCharArray(); pass = ""
                    runCatching { auth.startSignIn(server.ifBlank { null }, user, pw) }
                        .onSuccess { msg = "Đăng nhập thành công."; onChange() }
                        .onFailure { msg = it.message ?: "Không đăng nhập được." }
                    busy = false
                }
            }, icon = Icons.Rounded.Login, primary = true)
        }
        msg?.let { Spacer(Modifier.height(10.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = C.Text) }
    }
}

@Composable
private fun StremioSection() {
    val st = App.stremio
    val addons by st.addons.collectAsState()
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    ServerLogin("Stremio", "Đăng nhập để lấy add-on từ tài khoản Stremio của bạn. Mật khẩu chỉ dùng một lần, không lưu.", st.auth, needServer = false) { Cache.clear() }
    Block("Add-on Stremio (${addons.size})", "Add-on là của bên thứ ba; NEXORA chỉ phát link trực tiếp mà add-on trả về. Bạn chịu trách nhiệm về add-on mình dùng.") {
        val signedIn = st.auth.state.collectAsState().value is AuthState.SignedIn
        if (signedIn) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Đồng bộ add-on từ tài khoản", {
                    scope.launch { msg = runCatching { "Đã đồng bộ ${st.syncAddons()} add-on." }.getOrElse { it.message }; Cache.clear() }
                }, icon = Icons.Rounded.Sync)
                Pill("Đồng bộ lịch sử xem", {
                    scope.launch {
                        msg = runCatching { st.syncWatched(force = true) }.fold(
                            { n -> if (n > 0) "Đã lấy $n phim đang xem / đã xem từ Stremio. Xem ở Trang chủ: Tiếp tục xem, Lịch sử xem." else "Tài khoản Stremio chưa có lịch sử xem (phim IMDb)." },
                            { "Không lấy được lịch sử: ${it.message}" })
                        Cache.invalidate()
                    }
                }, icon = Icons.Rounded.Sync)
            }
            Spacer(Modifier.height(12.dp))
        }
        addons.forEach { a ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.manifest.name + " " + a.manifest.version, style = MaterialTheme.typography.titleSmall, color = C.Text)
                    Text(a.manifest.resources.keys.joinToString(" • ") + " — " + a.manifest.types.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = C.Text3, maxLines = 1)
                }
                Pill("Gỡ", { st.remove(a); Cache.clear() }, icon = Icons.Rounded.Delete)
            }
        }
        if (!st.hasSubtitleAddon) {
            Spacer(Modifier.height(10.dp))
            Pill("Cài OpenSubtitles (phụ đề, add-on chính thức của Stremio)", {
                scope.launch { msg = runCatching { "Đã cài ${st.install(vn.aio.provider.stremio.StremioProvider.OPENSUBTITLES_URL).manifest.name}." }.getOrElse { it.message } }
            }, icon = Icons.Rounded.Add)
        }
        Spacer(Modifier.height(12.dp))
        TvTextField(url, { url = it }, "Thêm add-on: https://…/manifest.json", keyboard = KeyboardType.Uri)
        Spacer(Modifier.height(10.dp))
        Pill("Cài add-on", {
            scope.launch { msg = runCatching { "Đã cài ${st.install(url).manifest.name}."; }.getOrElse { it.message }; url = ""; Cache.clear() }
        }, icon = Icons.Rounded.Add)
        msg?.let { Spacer(Modifier.height(10.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = C.Text) }
    }
}

@Composable
private fun LocalSection() {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(App.local.granted()) }
    Block("Video & nhạc trên TV / USB", if (granted) "Đã cho phép. Xem ở Danh sách / Thư viện → Thư viện cá nhân." else "Cho phép NEXORA đọc video và nhạc trên TV và ổ USB (chỉ đọc).") {
        if (!granted) Pill("Cho phép truy cập", {
            (ctx as? Activity)?.requestPermissions(App.local.permissions(), 11)
        }, icon = Icons.Rounded.Folder)
        else Pill("Kiểm tra lại", { granted = App.local.granted(); Cache.clear() }, icon = Icons.Rounded.Sync)
    }
}


/** QR code image for a short text (the Google device page). */
@Composable
private fun QrCode(text: String, size: androidx.compose.ui.unit.Dp) {
    val bmp = remember(text) {
        val m = com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 360, 360,
            mapOf(com.google.zxing.EncodeHintType.MARGIN to 1))
        val b = android.graphics.Bitmap.createBitmap(m.width, m.height, android.graphics.Bitmap.Config.RGB_565)
        for (x in 0 until m.width) for (y in 0 until m.height) b.setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        b.asImageBitmap()
    }
    androidx.compose.foundation.Image(bmp, "Mã QR", Modifier.size(size).background(Color.White, RoundedCornerShape(10.dp)).padding(6.dp))
}

/**
 * YouTube (Google account) — official device sign-in: scan the QR with a phone (google.com/device),
 * type the code, approve. Needs the viewer's own Google OAuth client (built in, or entered here).
 */
/**
 * "Lịch sử xem từ Google": brings the account's YouTube / YouTube Music watch history over from a
 * Google Takeout file sent from the phone (scan the QR). It drives the YouTube and Music suggestions.
 */
@Composable
private fun GoogleHistorySection() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val st by vn.songtv.app.net.TakeoutReceiver.state.collectAsState()
    val hist by vn.aio.core.data.Library.googleHistory.collectAsState()
    var open by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.DisposableEffect(open) {
        if (open) {
            vn.songtv.app.net.TakeoutReceiver.importer = { f ->
                val res = vn.aio.provider.youtube.Takeout.read(f)
                val items = res.history
                if (items.isEmpty() && res.library.isEmpty()) error("không thấy lịch sử xem trong tệp. Khi xuất trên Google Takeout nhớ chọn \"lịch sử\" của YouTube.")
                if (items.isNotEmpty()) vn.aio.core.data.Library.setGoogleHistory(items)
                if (res.library.isNotEmpty()) vn.aio.core.data.Library.setGoogleMusicLibrary(res.library)
                if (res.subscriptions.isNotEmpty()) vn.aio.core.data.Library.importChannels(res.subscriptions)
                Cache.invalidate()
                "Đã nhập ${items.count { it.kind == vn.aio.core.model.Kind.VIDEO }} video, ${items.count { it.kind == vn.aio.core.model.Kind.SONG }} bài nhạc đã nghe, " +
                    "${res.library.size} bài trong thư viện nhạc và ${res.subscriptions.size} kênh đăng ký. Mở NEXORA PLAY để xem gợi ý."
            }
            vn.songtv.app.net.TakeoutReceiver.start(ctx.cacheDir)
        }
        onDispose { if (open) vn.songtv.app.net.TakeoutReceiver.stop() }
    }
    LaunchedEffect(st) {
        when (val x = st) {
            is vn.songtv.app.net.TakeoutReceiver.State.Done -> { msg = x.message; open = false }
            is vn.songtv.app.net.TakeoutReceiver.State.Importing -> msg = "Đang đọc tệp lịch sử… (10–40 giây, có thể rời màn hình này)"
            else -> {}
        }
    }
    Block("Lịch sử xem từ tài khoản Google",
        "Google không cho ứng dụng khác đọc thẳng lịch sử xem YouTube, nên lấy qua Google Takeout: tải bản xuất trên điện thoại rồi gửi sang TV bằng mã QR. Chỉ lưu trên TV này; gợi ý YouTube và Âm nhạc dựa vào lịch sử này, video đã thích và kênh đăng ký của tài khoản.") {
        Text(if (hist.isEmpty()) "Chưa nhập." else "Đã có ${hist.count { it.kind == vn.aio.core.model.Kind.VIDEO }} video, ${hist.count { it.kind == vn.aio.core.model.Kind.SONG }} bài nhạc từ tài khoản.",
            style = MaterialTheme.typography.titleSmall, color = C.Text)
        Spacer(Modifier.height(10.dp))
        if (!open) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(if (hist.isEmpty()) "Nhập lịch sử xem" else "Nhập lại (bản mới hơn)", { msg = null; open = true }, icon = Icons.Rounded.Sync, primary = hist.isEmpty())
            if (hist.isNotEmpty()) Pill("Xoá lịch sử đã nhập", { vn.aio.core.data.Library.setGoogleHistory(emptyList()); Cache.invalidate(); msg = "Đã xoá (tài khoản Google không bị ảnh hưởng)." })
        } else {
            val url = when (val x = st) {
                is vn.songtv.app.net.TakeoutReceiver.State.Waiting -> x.url
                is vn.songtv.app.net.TakeoutReceiver.State.Receiving -> x.url
                is vn.songtv.app.net.TakeoutReceiver.State.Failed -> x.url
                is vn.songtv.app.net.TakeoutReceiver.State.Importing -> x.url
                else -> null
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (url != null) QrCode(url, 170.dp)
                Spacer(Modifier.width(22.dp))
                Column(Modifier.weight(1f)) {
                    Text("1. Điện thoại dùng chung Wi-Fi với TV, quét mã (hoặc mở ${url ?: "…"}).", style = MaterialTheme.typography.bodyMedium, color = C.Text2)
                    Text("2. Làm theo hướng dẫn trên điện thoại: takeout.google.com → chỉ chọn YouTube và YouTube Music → lịch sử.", style = MaterialTheme.typography.bodyMedium, color = C.Text2)
                    Text("3. Khi có tệp .zip, chọn tệp và bấm Gửi tới TV.", style = MaterialTheme.typography.bodyMedium, color = C.Text2)
                    Spacer(Modifier.height(8.dp))
                    Text(when (val x = st) {
                        is vn.songtv.app.net.TakeoutReceiver.State.Receiving -> "Đang nhận… ${x.mb} MB"
                        is vn.songtv.app.net.TakeoutReceiver.State.Importing -> "Đã nhận tệp, đang đọc lịch sử…"
                        is vn.songtv.app.net.TakeoutReceiver.State.Failed -> x.message
                        else -> "Đang chờ tệp từ điện thoại…"
                    }, style = MaterialTheme.typography.titleSmall, color = C.Ice)
                    Spacer(Modifier.height(8.dp))
                    Pill("Huỷ", { open = false })
                }
            }
        }
        msg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = C.Text2) }
    }
}

@Composable
private fun YouTubeSection() {
    val acc = App.youtubeAccount
    val state by acc.state.collectAsState()
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }
    var cid by remember { mutableStateOf(vn.songtv.app.data.Prefs.googleClientId) }
    var secret by remember { mutableStateOf(vn.songtv.app.data.Prefs.googleClientSecret) }
    Block("YouTube (tài khoản Google)", "Đăng nhập bằng điện thoại: quét mã QR, nhập mã, bấm Cho phép. Dùng cho kênh đăng ký, Thích, video đã thích, playlist. Video vẫn không quảng cáo.") {
        when (val s = state) {
            is AuthState.SignedIn -> {
                Text("Đã đăng nhập: ${s.account.displayName}", style = MaterialTheme.typography.titleSmall, color = C.Text)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Lấy kênh đăng ký", {
                        scope.launch { msg = runCatching { acc.subscriptions().also { vn.aio.core.data.Library.importChannels(it) }.size }
                            .fold({ "Đã thêm $it kênh đăng ký vào mục Kênh đăng ký." }, { it.message }); Cache.invalidate() }
                    }, icon = Icons.Rounded.Sync)
                    Pill("Đăng xuất", { scope.launch { acc.signOut(); msg = "Đã đăng xuất Google."; Cache.invalidate() } }, icon = Icons.Rounded.Logout)
                }
            }
            is AuthState.Pending -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QrCode(s.verifyUrl, 170.dp)
                    Spacer(Modifier.width(22.dp))
                    Column {
                        Text("1. Quét mã bằng điện thoại (hoặc mở ${s.verifyUrl.removePrefix("https://")})", style = MaterialTheme.typography.bodyMedium, color = C.Text2)
                        Spacer(Modifier.height(6.dp))
                        Text("2. Nhập mã:", style = MaterialTheme.typography.bodyMedium, color = C.Text2)
                        Text(s.userCode, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = 4.sp), color = Color.White)
                        Text("3. Chọn tài khoản Google, bấm Cho phép. TV tự đăng nhập.", style = MaterialTheme.typography.bodyMedium, color = C.Text2)
                        Spacer(Modifier.height(8.dp))
                        Pill("Huỷ", { acc.cancel() })
                    }
                }
            }
            else -> {
                if (!acc.configured) {
                    Text("Cần một Client ID của Google (miễn phí, làm một lần): console.cloud.google.com → tạo dự án → bật \"YouTube Data API v3\" → " +
                        "Credentials → Create OAuth client ID → loại \"TVs and Limited Input devices\" → dán Client ID và Client secret vào đây (hoặc gửi cho người build app để cài sẵn).",
                        style = MaterialTheme.typography.bodySmall, color = C.Text2)
                    Spacer(Modifier.height(8.dp))
                    TvTextField(cid, { cid = it }, "Client ID (…apps.googleusercontent.com)")
                    Spacer(Modifier.height(8.dp))
                    TvTextField(secret, { secret = it }, "Client secret")
                    Spacer(Modifier.height(10.dp))
                    Pill("Lưu", { vn.songtv.app.data.Prefs.googleClientId = cid; vn.songtv.app.data.Prefs.googleClientSecret = secret; msg = "Đã lưu. Bấm Đăng nhập bằng điện thoại." }, icon = Icons.Rounded.Check)
                    Spacer(Modifier.height(10.dp))
                }
                Pill("Đăng nhập bằng điện thoại (mã QR)", {
                    msg = null
                    scope.launch {
                        runCatching { acc.startSignIn(null, null, null) }
                            .onSuccess {
                                msg = "Đăng nhập thành công."
                                runCatching { vn.aio.core.data.Library.importChannels(acc.subscriptions()) }
                                Cache.invalidate()
                            }
                            .onFailure { msg = it.message }
                    }
                }, icon = Icons.Rounded.Login, primary = true)
            }
        }
        msg?.let { Spacer(Modifier.height(10.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = C.Text) }
    }
}
