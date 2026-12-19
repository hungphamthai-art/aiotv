package vn.songtv.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.key
import kotlinx.coroutines.launch
import vn.aio.core.designsystem.*
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import vn.songtv.app.BuildConfig
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.data.Library
import vn.songtv.app.data.Prefs
import vn.aio.core.data.Media
import vn.aio.core.provider.Section as AioSection
import vn.aio.core.provider.SearchScope
import vn.aio.core.model.Row as DataRow
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.ItemRow
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen

@Composable
fun HomeScreen() {
    // Stremio watch history: synced when Home opens (at most every 5 min); new titles → reload rows.
    LaunchedEffect(Unit) {
        val n = runCatching { vn.songtv.app.App.stremio.syncWatched() }.getOrDefault(-1)
        if (n > 0) Cache.invalidate()
    }
    HomeContent()
}

@Composable
private fun HomeContent() = Browse("home", { p -> Media.section(AioSection.HOME, p) }, progressRowTitle = "Tiếp tục xem")

@Composable
fun MoviesScreen() = Browse("movies", { p -> Media.section(AioSection.MOVIES, p) })

@Composable
fun SeriesScreen() = Browse("series", { p -> Media.section(AioSection.SERIES, p) })

@Composable
fun AnimeScreen() = Browse("anime", { p -> Media.section(AioSection.ANIME, p) })

/** Truyền hình: YouTube live streams + the viewer's IPTV playlist, grouped by category. */
@Composable
fun TvScreen() = Browse("live", { p -> Media.section(AioSection.LIVE_TV, p) }, empty = "Chưa có kênh. Thêm danh sách kênh IPTV ở mục \"Danh sách kênh\".")

/** YouTube area home (videos); music and subscriptions are the next tabs. */
@Composable
fun YouTubeScreen() = Browse("youtube", { p -> Media.section(AioSection.YOUTUBE, p) }, progressRowTitle = "Tiếp tục xem", hero = false)

@Composable
fun MusicScreen() = Browse("music", { p -> Media.section(AioSection.MUSIC, p) }, empty = "Tìm và nghe một bài hát để bắt đầu", hero = false)

@Composable
fun SubsScreen() {
    val channels by Library.channels.collectAsState()
    if (channels.isEmpty()) {
        Message("Chưa theo dõi kênh nào", "Giữ nút OK trên một video hoặc vào trang kênh để theo dõi.")
        return
    }
    var feed by remember { mutableStateOf<List<vn.aio.core.model.Item>?>(null) }
    LaunchedEffect(channels) { feed = runCatching { Media.section(AioSection.SUBSCRIPTIONS).firstOrNull()?.items ?: emptyList() }.getOrDefault(emptyList()) }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Kênh đăng ký", "${channels.size} kênh • lưu trên TV này")
        ItemRow(DataRow("", channels), onOpen = { it, _, _ -> Nav.open(it) }, onLong = { Nav.menuFor.value = it })
        val f = feed
        if (f == null) Loading(Modifier.fillMaxWidth().height(200.dp))
        else Grid(f)
    }
}

@Composable
fun Grid(items: List<vn.aio.core.model.Item>, columns: Int = 4) {
    LazyVerticalGrid(
        GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 8.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        itemsIndexed(items, key = { i, it -> "${it.url}#$i" }) { i, it ->
            AnyCard(it, { Nav.open(it, items, i) }, { Nav.menuFor.value = it })
        }
    }
}

@Composable
fun LibraryScreen() {
    val history by Library.history.collectAsState()
    val fav by Library.favorites.collectAsState()
    val wl by Library.watchlist.collectAsState()
    val pls by Library.playlists.collectAsState()
    val ch by Library.channels.collectAsState()
    val progress by Library.progress.collectAsState()
    // Films and YouTube are kept apart: each area shows only its own things.
    val films = Nav.mode.value == vn.songtv.app.ui.Mode.CINEMA || Nav.mode.value == vn.songtv.app.ui.Mode.LIVE
    val rows = buildList {
        if (films) {
            wl.filter { it.isTitle }.takeIf { it.isNotEmpty() }?.let { add(DataRow("Danh sách của tôi", it)) }
            Library.continueWatching().map { it.first }.filter { it.isTitle }.takeIf { it.isNotEmpty() }?.let { add(DataRow("Tiếp tục xem", it)) }
            // "Đã xem" = everything else you opened recently (not what is still in progress above).
            val inProgress = Library.continueWatching().map { it.first.key }.toSet()
            Library.recentTitles().filter { it.key !in inProgress }.takeIf { it.isNotEmpty() }?.let { add(DataRow("Đã xem", it)) }
            wl.filter { it.kind == Kind.MOVIE }.takeIf { it.isNotEmpty() && wl.any { x -> x.kind == Kind.SERIES } }?.let { add(DataRow("Phim lẻ đã lưu", it)) }
            wl.filter { it.kind == Kind.SERIES }.takeIf { it.isNotEmpty() && wl.any { x -> x.kind == Kind.MOVIE } }?.let { add(DataRow("Phim bộ đã lưu", it)) }
        } else {
            wl.filter { !it.isTitle }.takeIf { it.isNotEmpty() }?.let { add(DataRow("Xem sau", it)) }
            history.filter { it.kind == Kind.VIDEO && !it.url.startsWith("iptv:") && progress[it.key]?.resumable == true }
                .takeIf { it.isNotEmpty() }?.let { add(DataRow("Tiếp tục xem", it.take(30))) }
            if (fav.isNotEmpty()) add(DataRow("Đã thích", fav))
            history.filter { it.kind == Kind.VIDEO && !it.url.startsWith("iptv:") }.takeIf { it.isNotEmpty() }?.let { add(DataRow("Video đã xem", it.take(40))) }
            history.filter { it.kind == Kind.SONG }.takeIf { it.isNotEmpty() }?.let { add(DataRow("Nhạc đã nghe", it.take(40))) }
            if (pls.isNotEmpty()) add(DataRow("Playlist & album đã lưu", pls))
            if (ch.isNotEmpty()) add(DataRow("Kênh & nghệ sĩ", ch))
        }
    }
    // The viewer's own media, split the same way: video servers/files with films, music with YouTube.
    var personal by remember { mutableStateOf<List<DataRow>>(emptyList()) }
    LaunchedEffect(Unit) { personal = runCatching { Media.section(AioSection.PERSONAL) }.getOrDefault(emptyList()) }
    val mine = personal.filter { r ->
        val music = r.id.startsWith("subsonic") || r.id == "local:audio" || r.items.all { it.isMusic }
        if (films) !music else music
    }
    val all = rows + mine.map { it.copy(title = "Thư viện cá nhân • " + it.title) }
    if (all.isEmpty()) {
        Message(if (films) "Danh sách trống" else "Thư viện trống",
            if (films) "Phim bạn lưu (nút \"Danh sách\"), đang xem và đã xem sẽ hiện ở đây. Lịch sử từ Stremio cũng được gộp vào khi bạn đăng nhập."
            else "Video, bài hát bạn xem, thích và lưu \"Xem sau\" sẽ hiện ở đây.",
            "Tài khoản & nguồn" to { Nav.go(Screen.Accounts) })
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { ScreenTitle(if (films) "Danh sách phim" else "Thư viện YouTube") }
        items(all, key = { it.title }) { r ->
            ItemRow(r, onOpen = { it, list, i -> Nav.open(it, list, i, playAll = r.title == "Đã thích") }, onLong = { Nav.menuFor.value = it })
        }
    }
}

@UnstableApi
@Composable
fun SettingsScreen() {
    val v by Prefs.version.collectAsState()
    @Suppress("UNUSED_EXPRESSION") v
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 80.dp)) {
        item { ScreenTitle("Cài đặt") }
        item { Section("Khởi động") }
        item { Setting("Intro điện ảnh khi mở app", onOff(Prefs.intro), "Khoảng 2,7 giây, không có tiếng. Bấm nút bất kỳ để bỏ qua.") { Prefs.intro = !Prefs.intro } }
        item { Setting("Màn hình chọn Cinema / Play", if (Prefs.skipGateway) "Bỏ qua" else "Luôn hiện", "Bỏ qua: lần sau mở thẳng khu vực mặc định. Bấm logo NEXORA trên thanh menu để quay lại màn hình chọn.") { Prefs.skipGateway = !Prefs.skipGateway } }
        item {
            val cinema = vn.songtv.app.ui.Mode.of(Prefs.lastMode) != vn.songtv.app.ui.Mode.YOUTUBE
            Setting("Khu vực mặc định", if (cinema) "NEXORA CINEMA" else "NEXORA PLAY", "Khu vực được chọn sẵn khi mở app (cũng tự nhớ lần bạn chọn gần nhất).") {
                Prefs.lastMode = if (cinema) vn.songtv.app.ui.Mode.YOUTUBE.key else vn.songtv.app.ui.Mode.CINEMA.key
            }
        }
        item { Section("Video") }
        item {
            val opts = listOf(480, 720, 1080, 1440, 2160)
            Setting("Chất lượng tối đa", "${Prefs.maxHeight}p" + if (Prefs.maxHeight >= 2160) " (4K)" else "") {
                Prefs.maxHeight = opts[(opts.indexOf(Prefs.maxHeight) + 1) % opts.size]
            }
        }
        item { Setting("Tự khớp tần số quét (AFR)", onOff(Prefs.afr), "Đổi tần số màn hình theo video (24/25/30/50/60) cho chuyển động mượt nhất, hợp với Smooth Motion/MEMC của TV.") { Prefs.afr = !Prefs.afr } }
        item { Setting("Tự phát video tiếp theo", onOff(Prefs.autoplay)) { Prefs.autoplay = !Prefs.autoplay } }
        item { Setting("Phát tiếp khi thoát app", onOff(Prefs.backgroundVideo), "Video vẫn phát tiếng khi bạn ra màn hình chính.") { Prefs.backgroundVideo = !Prefs.backgroundVideo } }
        item {
            val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
            Setting("Tốc độ phát", "${Prefs.speed}x") { PlayerManager.setSpeed(speeds[(speeds.indexOf(Prefs.speed) + 1) % speeds.size]) }
        }
        item { Section("Cập nhật") }
        item {
            val act = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
            val avail by vn.songtv.app.data.Updater.available.collectAsState()
            val prog by vn.songtv.app.data.Updater.progress.collectAsState()
            val st by vn.songtv.app.data.Updater.status.collectAsState()
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            Setting("Cập nhật ứng dụng",
                when { prog != null -> "Đang tải ${((prog ?: 0f) * 100).toInt()}%"; avail != null -> "Có bản ${avail!!.versionName}"; else -> "Bản ${BuildConfig.VERSION_NAME}" },
                st ?: (avail?.notes?.ifBlank { null } ?: "Tải bản mới từ GitHub (hungphamthai-art/aiotv). Chỉ cài khi chữ ký trùng khoá của NEXORA.")) {
                scope.launch {
                    val r = avail ?: vn.songtv.app.data.Updater.check(force = true)
                    if (r == null) { if (vn.songtv.app.data.Updater.status.value == null) Nav.toast.value = "Bạn đang dùng bản mới nhất" }
                    else if (act != null) vn.songtv.app.data.Updater.install(act, r)
                }
            }
        }
        item { Section("Nghe nhạc") }
        item {
            val t = when (Prefs.musicTheme) { "nexora" -> "Tím NEXORA"; "locked" -> "Đã khoá"; else -> "Theo ảnh bìa" }
            Setting("Màu giao diện nhạc", t, "Theo ảnh bìa: màu nền, nút, thanh tiến trình, đĩa và sóng nhạc đổi theo từng bài. Khoá: giữ màu của bài đang phát.") {
                Prefs.musicTheme = when (Prefs.musicTheme) { "auto" -> "nexora"; "nexora" -> { vn.songtv.app.player.MusicTheme.lockCurrent(); "locked" }; else -> "auto" }
            }
        }
        item {
            val lab = vn.songtv.app.player.AudioLab
            val names = lab.presets
            val cur = Prefs.eqPreset
            Setting("Equalizer", if (!lab.supported) "TV không hỗ trợ" else if (cur < 0 || cur >= names.size) "Tắt" else names[cur],
                "Bộ chỉnh âm của hệ thống, áp vào âm thanh thật của app (nhạc và video). Danh sách kiểu tuỳ TV; phát một bài trước để TV liệt kê.") {
                if (names.isNotEmpty()) { Prefs.eqPreset = if (cur + 1 >= names.size) -1 else cur + 1; lab.apply() }
            }
        }
        item {
            Setting("Tăng bass", listOf("Tắt", "Nhẹ", "Vừa", "Mạnh")[Prefs.bassLevel.coerceIn(0, 3)], null) {
                Prefs.bassLevel = (Prefs.bassLevel + 1) % 4; vn.songtv.app.player.AudioLab.apply()
            }
        }
        item { Setting("Thống kê nghe nhạc", "Xem", "Bài, nghệ sĩ nghe nhiều nhất và số lượt nghe từ lịch sử tài khoản Google.") { Nav.go(Screen.MusicStats) } }
        item { Setting("Đĩa vinyl quay", onOff(Prefs.vinyl), "Đĩa than sau ảnh bìa, quay khi phát, chậm dần rồi dừng khi tạm dừng.") { Prefs.vinyl = !Prefs.vinyl } }
        item { Setting("Sóng nhạc (visualizer)", onOff(Prefs.visualizer), "Lấy từ âm thanh thật đang phát. Không hiện khi âm thanh Dolby/DTS được chuyển thẳng ra ampli.") { Prefs.visualizer = !Prefs.visualizer } }
        item { Setting("Nền chuyển động", onOff(Prefs.musicBgAnim), "Vùng sáng trôi chậm và hạt sáng, nhịp theo tiếng bass.") { Prefs.musicBgAnim = !Prefs.musicBgAnim } }
        item { Setting("Lời bài hát tự cuộn", onOff(Prefs.lyricsAutoScroll), null) { Prefs.lyricsAutoScroll = !Prefs.lyricsAutoScroll } }
        item {
            val names = mapOf("top" to "Trên thanh menu", "br" to "Góc dưới phải", "bl" to "Góc dưới trái", "bc" to "Giữa cạnh dưới")
            Setting("Vị trí thanh nhạc", names[Prefs.miniPos] ?: "Trên thanh menu", "Ở góc màn hình thì thanh chỉ hiển thị (không lấy focus); dùng nút media trên remote hoặc giữ ▼ để mở trình nghe nhạc.") {
                val order = listOf("top", "br", "bl", "bc"); Prefs.miniPos = order[(order.indexOf(Prefs.miniPos) + 1) % order.size]
            }
        }
        item { Setting("Giữ ▼ để mở trình nghe nhạc", onOff(Prefs.doubleDownOpen), "Khi đang nghe nhạc, giữ nút ▼ khoảng nửa giây ở bất kỳ màn hình nào (trừ lúc xem video). Lúc đó giữ ▼ sẽ không cuộn nhanh danh sách.") { Prefs.doubleDownOpen = !Prefs.doubleDownOpen } }
        item { Setting("Thanh nhạc đang phát trên menu", onOff(Prefs.miniPlayer), "Ảnh bìa, tên bài, tiến trình và nút dừng/phát ở thanh trên cùng.") { Prefs.miniPlayer = !Prefs.miniPlayer } }
        item {
            Setting("Bố cục màn hình nghe nhạc", vn.songtv.app.music.layoutName(Prefs.npLayout), "Đĩa than giữa, Chia đôi, Lời lớn, Ảnh bìa lớn hoặc Thư giãn tối giản. Mọi tùy chỉnh khác (cảnh nền, lời, sóng nhạc, đĩa than, chủ đề) ở nút Tùy chỉnh trong màn hình nghe nhạc.") {
                val l = listOf("center", "split", "floating", "gallery", "artwork", "ambient"); Prefs.npLayout = l[(l.indexOf(Prefs.npLayout) + 1) % l.size]
            }
        }
        item { Section("Phim & Series") }
        item { Setting("Trailer động ở ảnh nền", onOff(Prefs.heroTrailer), "Dừng trên một phim 2,5 giây thì trailer tự phát (tắt tiếng) như Netflix. Tắt ở chế độ Mượt nhất.") { Prefs.heroTrailer = !Prefs.heroTrailer } }
        item { Section("Phụ đề & âm thanh") }
        item {
            val langs = listOf("vi", "en", "off", "ko", "zh", "ja", "th", "fr", "es")
            val cur = Prefs.subLang.ifBlank { "vi" }
            Setting("Ngôn ngữ phụ đề tự chọn", if (cur == "off") "Tắt" else vn.songtv.app.player.Lang.name(cur),
                "Khi mở phim, app tự bật phụ đề ngôn ngữ này (nhớ theo lựa chọn gần nhất của bạn).") {
                Prefs.subLang = langs[(langs.indexOf(cur) + 1) % langs.size]
            }
        }
        item {
            val names = listOf("Nhỏ", "Vừa", "Lớn", "Rất lớn")
            Setting("Cỡ chữ phụ đề", names[Prefs.subSize.coerceIn(0, 3)]) { Prefs.subSize = (Prefs.subSize + 1) % 4 }
        }
        item { Setting("Nền phụ đề", if (Prefs.subBg) "Nền tối" else "Viền bóng") { Prefs.subBg = !Prefs.subBg } }
        item {
            val langs = listOf("", "orig", "en", "ja", "ko", "zh")
            Setting("Âm thanh ưu tiên", when (Prefs.audioLang) { "" -> "Tiếng Việt (nếu có)"; "orig" -> "Bản gốc"; else -> vn.songtv.app.player.Lang.name(Prefs.audioLang) },
                "Video / phim có bản lồng tiếng: phát bằng ngôn ngữ này nếu có, không có thì bản gốc.") {
                Prefs.audioLang = langs[(langs.indexOf(Prefs.audioLang).coerceAtLeast(0) + 1) % langs.size]
            }
        }
        item {
            Setting("Mô tả phim tiếng Việt", if (Prefs.translateVi) "Bật" else "Tắt",
                "Tự dịch mô tả phim, tập phim sang tiếng Việt ngay trên TV (lần đầu tải gói ngôn ngữ khoảng 30 MB).") {
                Prefs.translateVi = !Prefs.translateVi
            }
        }
        item {
            Setting("Tiếng khi xem trước", if (Prefs.previewSound) "Có tiếng" else "Tắt tiếng",
                "Trailer ở banner phim và video xem trước bên YouTube.") { Prefs.previewSound = !Prefs.previewSound }
        }
        item { Section("Sở thích của bạn (đề xuất video)") }
        item { TasteSection() }
        item { Section("Bỏ qua đoạn tài trợ (SponsorBlock)") }
        item {
            val names = listOf("Tắt", "Hiện nút để tự bấm bỏ qua", "Tự động bỏ qua")
            Setting("Chế độ", names[Prefs.sponsorMode], "Mặc định không tự tua để không bị mất đoạn nào. Khi có đoạn tài trợ, nhấn OK để bỏ qua.") {
                Prefs.sponsorMode = (Prefs.sponsorMode + 1) % 3
            }
        }
        item { Section("Âm nhạc") }
        item { Setting("Lời bài hát", onOff(Prefs.lyricsOn)) { Prefs.lyricsOn = !Prefs.lyricsOn } }
        item { Section("Khác") }
        item { Setting("Ghi video đã xem lên tài khoản Google", onOff(Prefs.ytRecord), "Xem quá 30 giây thì video được thêm vào playlist riêng tư \"Đã xem trên NEXORA\" trên tài khoản (Google không cho ứng dụng khác ghi vào lịch sử xem thật). Gợi ý YouTube dùng cả danh sách này.") { Prefs.ytRecord = !Prefs.ytRecord } }
        item {
            var done by remember { mutableStateOf(false) }
            Setting("Xoá lịch sử YouTube trong app", if (done) "Đã xoá" else "Xoá", "Chỉ xoá video / bài nhạc đã xem trên TV này (cả điểm xem dở). Không đụng tới lịch sử trên tài khoản Google, không xoá lịch sử phim.") {
                vn.aio.core.data.Library.clearYouTubeHistory(); Cache.invalidate(); done = true
            }
        }
        item {
            val cs = listOf("VN", "US", "KR", "JP", "GB")
            Setting("Quốc gia nội dung", Prefs.country, "Đổi nội dung thịnh hành. Khởi động lại app để áp dụng.") {
                Prefs.country = cs[(cs.indexOf(Prefs.country) + 1) % cs.size]
            }
        }
        item {
            val names = listOf("Tự động", "Đẹp nhất", "Cân bằng", "Mượt nhất")
            val eff = vn.songtv.app.App.instance.effectivePerfMode()
            Setting("Chế độ hiệu năng", names[Prefs.perfMode] + if (Prefs.perfMode == 0) " (${names[eff]})" else "",
                "Mượt nhất: tắt hiệu ứng chuyển, ảnh nền nhẹ hơn. Đẹp nhất: ảnh nền Full HD, chuyển cảnh mềm.") {
                Prefs.perfMode = (Prefs.perfMode + 1) % 4
                vn.aio.core.designsystem.Motion.level = vn.songtv.app.App.instance.effectivePerfMode()
            }
        }
        item { Setting("Tài khoản & nguồn nội dung", "", "Stremio, Jellyfin, Navidrome/Subsonic, video trên TV/USB, IPTV.") { Nav.go(Screen.Accounts) } }
        item { Setting("Chẩn đoán & hiệu năng", "", "Số đo khung hình thật (JankStats), màn hình, bộ giải mã của TV này.") { Nav.go(Screen.Diagnostics) } }
        item { Setting("Xoá lịch sử xem", "") { Library.clearHistory(); Cache.clear(); Nav.toast.value = "Đã xoá lịch sử" } }
        item { Section("Giấy phép mã nguồn mở") }
        item {
            Text(
                LICENSES.joinToString("\n") { (n, l) -> "$n — $l" } +
                    "\n\nNEXORA phát hành theo GPL-3.0 vì dùng NewPipe Extractor. Mã nguồn đi kèm bản phát hành.",
                style = MaterialTheme.typography.bodySmall, color = C.Text2,
                modifier = Modifier.padding(horizontal = 48.dp).focusable(),
            )
        }
        item {
            Text("NEXORA ${BuildConfig.VERSION_NAME} • Không quảng cáo • Không thu thập dữ liệu • Dùng NewPipe Extractor (GPL-3.0)",
                style = MaterialTheme.typography.bodySmall, color = C.Text3, modifier = Modifier.padding(48.dp))
        }
    }
}

private fun onOff(b: Boolean) = if (b) "Bật" else "Tắt"

@Composable
private fun Section(t: String) {
    Text(t.uppercase(), style = MaterialTheme.typography.labelMedium, color = C.Cyan,
        modifier = Modifier.padding(start = 48.dp, top = 24.dp, bottom = 8.dp))
}

private val LICENSES = listOf(
    "NewPipe Extractor, PoToken (NewPipe)" to "GPL-3.0",
    "nanojson" to "Apache-2.0",
    "Mozilla Rhino" to "MPL-2.0",
    "jsoup" to "MIT",
    "Protocol Buffers (lite)" to "BSD-3-Clause",
    "AndroidX: Compose, TV Material, Media3/ExoPlayer, Core, Activity, Lifecycle, WebKit, Metrics, ProfileInstaller" to "Apache-2.0",
    "OkHttp, LeakCanary (debug)" to "Apache-2.0",
    "Coil" to "Apache-2.0",
    "ZXing (mã QR)" to "Apache-2.0",
    "Cinzel (font chữ NEXORA)" to "SIL OFL 1.1",
    "Kotlin, kotlinx.coroutines" to "Apache-2.0",
    "RxJava, RxAndroid" to "Apache-2.0",
    "Inter, Inter Display (phông chữ)" to "SIL OFL-1.1",
    "Dữ liệu phim: Cinemeta (Stremio)" to "dịch vụ công khai, chỉ metadata",
    "Lời bài hát: LRCLib" to "dịch vụ công khai",
    "Bỏ qua quảng cáo trong video: SponsorBlock" to "dữ liệu CC BY-NC-SA 4.0",
)

@Composable
private fun Setting(title: String, value: String, desc: String? = null, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 40.dp, vertical = 3.dp).width(820.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = C.Surface, contentColor = C.Text,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Row(Modifier.padding(horizontal = 22.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (desc != null) Text(desc, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp).then(Modifier), color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.7f))
            }
            if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp))
        }
    }
}


/** P0 diagnostics: real measurements only, read directly on the TV. */
@UnstableApi
@Composable
fun DiagnosticsScreen() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val act = ctx as? android.app.Activity
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); tick++ } }
    val st = remember(tick) { vn.songtv.app.perf.Perf.snapshot() }
    val profile by androidx.compose.runtime.produceState("đang kiểm tra") {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val r = androidx.profileinstaller.ProfileVerifier.getCompilationStatusAsync().get()
                when {
                    r.isCompiledWithProfile -> "đã biên dịch (chạy mượt nhất)"
                    r.hasProfileEnqueuedForCompilation() -> "đã cài, chờ TV biên dịch lúc rảnh (thường trong 1 ngày)"
                    else -> "chưa có (mã ${r.profileInstallResultCode})"
                }
            }.getOrDefault("không đọc được")
        }
    }
    val lines = remember(tick) {
        listOf(
            "Thiết bị" to vn.songtv.app.perf.Perf.deviceInfo(ctx),
            "Màn hình" to (act?.window?.let { vn.songtv.app.perf.Perf.displayInfo(it) } ?: "—"),
            "Giải mã video" to vn.songtv.app.player.Resolver.capabilitySummary(),
            "Khung hình đã đo" to "${st.frames} khung, giật ${"%.1f".format(st.jankPercent)}%",
            "Thời gian vẽ (UI thread)" to "P50 ${"%.1f".format(st.p50Ms)} ms • P95 ${"%.1f".format(st.p95Ms)} ms • P99 ${"%.1f".format(st.p99Ms)} ms",
            "Biên dịch trước (baseline profile)" to profile,
            "Bộ nhớ app (Java heap)" to "${"%.0f".format(vn.songtv.app.perf.Perf.appMemoryMb())} MB",
            "Luồng đang phát" to PlayerManager.qualityLabel.value.ifBlank { "—" },
            "Lỗi khi khởi động" to vn.songtv.app.CrashLog.startupErrors.joinToString("\n").ifBlank { "Không có" },
            "Dữ liệu thư viện" to (Library.migration?.let { m ->
                "schema v${m.to}" + (if (m.applied.isNotEmpty()) " • đã nâng cấp: ${m.applied.joinToString("; ")}" else "") +
                    (m.error?.let { " • LỖI, đã khôi phục bản cũ: ${it.message}" } ?: "")
            } ?: "đang tải"),
            "Nguồn nội dung" to Media.all().joinToString("\n") { p ->
                val err = Media.lastErrors.value[p.id]
                "${p.name}: " + (err?.let { "lỗi lần tải gần nhất – ${it.message}" } ?: "hoạt động")
            },
        )
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 80.dp)) {
        item { ScreenTitle("Chẩn đoán & hiệu năng", "Số đo cập nhật mỗi giây, từ khung hình thật của TV này") }
        lines.forEach { (k, v) ->
            item {
                Column(Modifier.padding(horizontal = 48.dp, vertical = 8.dp).width(820.dp)) {
                    Text(k, style = MaterialTheme.typography.labelMedium, color = C.Cyan)
                    Text(v, style = MaterialTheme.typography.bodyLarge, color = C.Text)
                }
            }
        }
        item { Setting("Đặt lại số đo", "", "Bấm trước khi bắt đầu một bài đo (ví dụ cuộn Trang chủ 30 giây).") { vn.songtv.app.perf.Perf.reset(); tick++ } }
    }
}

/**
 * What the app has learnt (real events only), how the suggestions are doing, and the controls:
 * raise / lower a topic, pause learning, reset the profile, clear what was watched here.
 */
@Composable
private fun TasteSection() {
    var tick by remember { mutableIntStateOf(0) }
    val I = vn.aio.core.data.Interests
    val m = I.metrics
    Column(Modifier.padding(horizontal = 48.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        key(tick) {
            if (I.isEmpty) Text("Chưa có dữ liệu: hãy xem vài video, app sẽ tự học. Không có dữ liệu thì app không đoán.",
                style = MaterialTheme.typography.bodyMedium, color = C.Text2)
            else {
                val ch = I.topChannels(6)
                if (ch.isNotEmpty()) Text("Kênh bạn quan tâm: " + ch.joinToString(", ") { it.first }, style = MaterialTheme.typography.bodyMedium, color = C.Text)
                val now = I.topTopics(8, shortTerm = true)
                if (now.isNotEmpty()) Text("Gần đây bạn hay xem về: " + now.joinToString(", ") { it.first }, style = MaterialTheme.typography.bodyMedium, color = C.Text)
                Text("Chủ đề (bấm + / − để tăng hoặc giảm):", style = MaterialTheme.typography.labelLarge, color = C.Text2)
                Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    I.topTopics(10).forEach { (w, _) ->
                        val b = I.boostOf(w)
                        Pill("+ $w" + (if (b > 0) " ▲" else ""), { I.boostTopic(w, true); tick++ }, selected = b > 0)
                        Pill("− $w" + (if (b < 0) " ▼" else ""), { I.boostTopic(w, false); tick++ }, selected = b < 0)
                    }
                }
            }
            // Measured quality of the suggestions (counted on this TV).
            val ctr = if (m.impressions > 0) 100.0 * m.clicks / m.impressions else 0.0
            val compl = if (m.plays > 0) 100.0 * m.completions / m.plays else 0.0
            val skip = if (m.plays > 0) 100.0 * m.skips / m.plays else 0.0
            val avgMin = if (m.plays > 0) m.watchMs / 60_000.0 / m.plays else 0.0
            val disc = if (m.recPlays > 0) 100.0 * m.discoveryPlays / m.recPlays else 0.0
            Text(
                "Đánh giá: bấm vào đề xuất %.1f%% (%d/%d) • xem trên 80%%: %.0f%% • bỏ qua: %.0f%% • xem lại: %d • trung bình %.1f phút/video • khám phá: %.0f%% lượt xem từ đề xuất"
                    .format(ctr, m.clicks, m.impressions, compl, skip, m.replays, avgMin, disc),
                style = MaterialTheme.typography.bodySmall, color = C.Text3,
            )
            val blocked = I.blockedChannelList()
            if (blocked.isNotEmpty()) Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Đã chặn:", style = MaterialTheme.typography.labelLarge, color = C.Text2, modifier = Modifier.padding(top = 12.dp))
                blocked.forEach { c -> Pill("$c ✕", { I.unblockChannel(c); tick++ }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(if (I.paused) "Tiếp tục ghi nhận" else "Tạm dừng ghi nhận", { I.paused = !I.paused; tick++ }, selected = I.paused)
            Pill("Đặt lại hồ sơ sở thích", { I.reset(); tick++; Nav.toast.value = "Đã đặt lại hồ sơ sở thích" })
            Pill("Xoá lịch sử xem YouTube trong app", { vn.aio.core.data.Library.clearYouTubeHistory(); Nav.toast.value = "Đã xoá lịch sử xem trong app" })
        }
    }
}
