package vn.songtv.app

import android.graphics.Bitmap
import android.os.Looper
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import androidx.activity.compose.setContent

/** Renders intro frames and the gateway to PNGs (only with -Dshots=dir; for design review). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ShotTest {
    @Test
    fun shots() {
        val dir = System.getProperty("shots")
        Assume.assumeTrue(!dir.isNullOrBlank())
        MainActivity.connectMediaSession = false
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val v = c.get().window.decorView
        var at = 0L
        for (ms in listOf(4000L)) {
            while (at < ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); at += 16 }
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b))
            File(dir, "shot_$ms.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        for (m in listOf(vn.songtv.app.ui.Mode.CINEMA, vn.songtv.app.ui.Mode.YOUTUBE)) {
            vn.songtv.app.ui.Nav.enter(m)
            repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b))
            File(dir, "mode_${m.key}.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        }
        c.pause().stop().destroy()
    }

    @Test
    fun introFrames() {
        val dir = System.getProperty("shots")
        Assume.assumeTrue(!dir.isNullOrBlank())
        MainActivity.connectMediaSession = false
        for (ms in listOf(400f, 900f, 1300f, 1700f, 2100f, 2400f, 2700f, 3000f, 3250f, 3450f)) {
            MainActivity.introPreviewAt = ms
            val c = Robolectric.buildActivity(MainActivity::class.java).setup()
            repeat(10) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
            val v = c.get().window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b))
            File(dir, "intro_${ms.toInt()}.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            c.pause().stop().destroy()
        }
        MainActivity.introPreviewAt = null
    }

    @Test
    fun detailShot() {
        val dir = System.getProperty("shots")
        Assume.assumeTrue(!dir.isNullOrBlank())
        MainActivity.connectMediaSession = false
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        val movie = vn.aio.core.model.Item("cinemeta:movie:tt0000001", "Tantara", kind = vn.aio.core.model.Kind.MOVIE, year = "2026", runtime = "52 min",
            rating = "8.4", genres = "Drama, Romance", description = "Vào cuộc thôi, Min Hui! Phần 3 ra mắt ngày 25 tháng 12. Một câu chuyện về hai người bạn cũ gặp lại nhau ở vùng quê.")
        vn.aio.core.data.Library.saveProgress(movie.key, 34 * 60_000L, 52 * 60_000L)
        vn.songtv.app.ui.Nav.enter(vn.songtv.app.ui.Mode.CINEMA)
        vn.songtv.app.ui.Nav.go(vn.songtv.app.ui.Screen.Detail(movie))
        repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        val v = c.get().window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(b))
        File(dir, "detail.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        c.pause().stop().destroy()
    }

    private fun snap(c: org.robolectric.android.controller.ActivityController<MainActivity>, dir: String, name: String, frames: Int = 40) {
        repeat(frames) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        val v = c.get().window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(b))
        File(dir, "$name.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun key(c: org.robolectric.android.controller.ActivityController<MainActivity>, code: Int) {
        c.get().dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
        c.get().dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
        repeat(6) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
    }

    /** Hero banner and the three player levels, with sample data (no network here). */
    @Test
    fun heroAndPlayerShots() {
        val dir = System.getProperty("shots")
        Assume.assumeTrue(!dir.isNullOrBlank())
        val bd = System.getProperty("shotsBackdrop")
        // Endless animations would otherwise spin vsync forever: frames only advance with idleFor.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        MainActivity.connectMediaSession = false
        val aot = vn.aio.core.model.Item("cinemeta:series:tt2560140", "Attack on Titan", kind = vn.aio.core.model.Kind.SERIES, year = "2013", runtime = "24 phút",
            rating = "9.1", genres = "Animation, Action, Adventure", backdrop = bd,
            description = "Sau khi gia đình bị giết hại, Eren Yeager cùng hai người bạn gia nhập Binh đoàn Trinh sát để chiến đấu với những Titan khổng lồ đe doạ loài người.")
        vn.songtv.app.ui.screens.heroDetailsForTest = { vn.aio.core.model.TitleDetails(it, listOf("Yuki Kaji", "Yui Ishikawa", "Marina Inoue", "Hiro Shimono"), listOf("Hajime Isayama"), emptyList(), emptyList()) }
        val others = (1..8).map { vn.aio.core.model.Item("cinemeta:movie:tt00000$it", "Phim $it", kind = vn.aio.core.model.Kind.MOVIE, year = "2024", thumb = bd, backdrop = bd) }
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        c.get().setContent {
            vn.aio.core.designsystem.AppTheme {
                vn.songtv.app.ui.screens.HeroBrowse(listOf(vn.aio.core.model.Row("Phổ biến", listOf(aot) + others, id = "popular"), vn.aio.core.model.Row("Mới", others)), null)
            }
        }
        snap(c, dir, "hero", 220)
        c.pause().stop().destroy()

        val c2 = Robolectric.buildActivity(MainActivity::class.java).setup()
        repeat(260) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }  // past the intro
        val names = listOf("Magic Man", "50% Off", "The Guy for This", "Namaste", "Dedicado a Max")
        val eps = (4..5).flatMap { se -> names.mapIndexed { i, n -> vn.aio.core.model.Episode(se, i + 1, n, "Jimmy nhận một vụ mới khiến Kim lo lắng; Mike phải chọn phe trong cuộc chiến của băng đảng.", bd, "2020-03-0${i + 1}") } }
        val epItems = eps.map { e -> vn.aio.core.model.Item("stremio:series:bcs:${e.season}:${e.episode}", "Better Call Saul · S${e.season}:E${e.episode} ${e.title}", kind = vn.aio.core.model.Kind.SERIES, backdrop = bd) }
        vn.songtv.app.player.PlayerManager.setEpisodes(epItems, eps)
        vn.aio.core.data.Library.saveProgress(epItems[5].key, 47 * 60_000L, 48 * 60_000L)
        vn.aio.core.data.Library.saveProgress(epItems[6].key, 20 * 60_000L, 48 * 60_000L)
        vn.songtv.app.player.PlayerManager.current.value = epItems[7]
        vn.songtv.app.ui.Nav.enter(vn.songtv.app.ui.Mode.CINEMA)
        vn.songtv.app.player.PlayerManager.trail.value = (1..2).map { vn.aio.core.model.Item("stremio:bcs:s5e$it", "Better Call Saul · S5:E$it", kind = vn.aio.core.model.Kind.VIDEO, thumb = bd) }
        vn.songtv.app.ui.Nav.go(vn.songtv.app.ui.Screen.Video)
        snap(c2, dir, "player_0", 30)
        // Exactly what the remote does: ▲ layer 1, ▼ layer 2, ▼ second row, ▼ layer 3, ▲ back to 2.
        key(c2, android.view.KeyEvent.KEYCODE_DPAD_UP); snap(c2, dir, "player_1", 20)
        key(c2, android.view.KeyEvent.KEYCODE_DPAD_DOWN); snap(c2, dir, "player_2", 20)
        key(c2, android.view.KeyEvent.KEYCODE_DPAD_DOWN); snap(c2, dir, "player_2b", 10)
        key(c2, android.view.KeyEvent.KEYCODE_DPAD_DOWN); snap(c2, dir, "player_3", 60)
        key(c2, android.view.KeyEvent.KEYCODE_DPAD_UP); snap(c2, dir, "player_3_up", 20)
        c2.pause().stop().destroy()

        // YouTube video: like/dislike/comments/subscribe + subtitle/audio/quality pills in one row.
        val c4 = Robolectric.buildActivity(MainActivity::class.java).setup()
        repeat(260) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        vn.songtv.app.player.PlayerManager.current.value = vn.aio.core.model.Item("https://www.youtube.com/watch?v=abcdefghijk",
            "Một video YouTube có tiêu đề rất dài để thử hàng nút điều khiển bên dưới", "Kênh Âm Nhạc Rất Dài Tên",
            authorUrl = "https://www.youtube.com/channel/UCabcdefghijklmnopqrstuv", kind = vn.aio.core.model.Kind.VIDEO, backdrop = bd, thumb = bd)
        c4.get().setContent { vn.aio.core.designsystem.AppTheme { vn.songtv.app.ui.screens.VideoScreen() } }
        snap(c4, dir, "player_yt_0", 30)
        key(c4, android.view.KeyEvent.KEYCODE_DPAD_UP); snap(c4, dir, "player_yt_1", 20)
        c4.pause().stop().destroy()
    }

    /** Music Now Playing: every layout and the panels (artwork background: no GPU here). */
    @Test
    fun musicShots() {
        val dir = System.getProperty("shots")
        Assume.assumeTrue(!dir.isNullOrBlank())
        val bd = System.getProperty("shotsBackdrop")
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        MainActivity.connectMediaSession = false
        val song = vn.aio.core.model.Item("https://music.youtube.com/watch?v=abcdefghijk", "Mưa Đêm Thành Phố (Lofi Chill Version)", "Nexora Sessions",
            kind = vn.aio.core.model.Kind.SONG, thumb = bd, duration = 214)
        vn.songtv.app.music.instantForTest = true
        vn.songtv.app.music.LyricsTiming.nowForTest = 6300L
        vn.songtv.app.ui.screens.lyricsForTest = { listOf(
            vn.aio.core.model.LyricLine(0, "Em đi qua phố đêm khi mưa rơi thật khẽ"),
            vn.aio.core.model.LyricLine(4200, "Ánh đèn vàng loang trên những ô cửa kính"),
            vn.aio.core.model.LyricLine(8400, "Và anh vẫn đứng đây chờ một lời hồi đáp"),
            vn.aio.core.model.LyricLine(12600, "Giữa thành phố rộng lớn chẳng ai nhớ tên mình"),
            vn.aio.core.model.LyricLine(16800, "Mưa ơi xin đừng tạnh"),
        ) }
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        repeat(260) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        vn.songtv.app.player.PlayerManager.current.value = song
        vn.songtv.app.ui.Nav.enter(vn.songtv.app.ui.Mode.YOUTUBE)
        for (l in listOf("center", "split", "floating", "gallery", "artwork", "ambient")) {
            vn.songtv.app.data.Prefs.npLayout = l
            vn.songtv.app.ui.Nav.go(vn.songtv.app.ui.Screen.NowPlaying)
            snap(c, dir, "music_$l", 90)
        }
        vn.songtv.app.data.Prefs.npLayout = "split"
        vn.songtv.app.data.Prefs.lyricsMode = "karaoke"; snap(c, dir, "music_split_karaoke", 40)
        vn.songtv.app.data.Prefs.npLayout = "center"; vn.songtv.app.data.Prefs.vinylStyle = "color"; snap(c, dir, "music_center_color", 40)
        vn.songtv.app.data.Prefs.vinylStyle = "classic"
        key(c, android.view.KeyEvent.KEYCODE_DPAD_RIGHT); repeat(9) { key(c, android.view.KeyEvent.KEYCODE_DPAD_RIGHT) }
        key(c, android.view.KeyEvent.KEYCODE_DPAD_CENTER); snap(c, dir, "music_settings", 40)
        // Panels.
        vn.songtv.app.player.PlayerManager.queue.value = listOf(song) + (1..7).map { vn.aio.core.model.Item("https://music.youtube.com/watch?v=abcdefghij$it", listOf("Phố Cũ Còn Anh", "Ngày Mai Người Ta Lấy Chồng", "Chill Cùng Mưa", "Đêm Lang Thang", "Tháng Tư Là Lời Nói Dối Của Em", "Lofi Ru Ngủ", "Hẹn Em Ở Lần Yêu Thứ 2")[it - 1], "Nexora Sessions", kind = vn.aio.core.model.Kind.SONG, thumb = bd) }
        vn.songtv.app.data.Prefs.npLayout = "split"
        for (p in listOf("settings", "scenes", "story", "queue", "sync")) {
            vn.songtv.app.ui.screens.panelForTest = p
            val c3 = Robolectric.buildActivity(MainActivity::class.java).setup()
            c3.get().setContent { vn.aio.core.designsystem.AppTheme { vn.songtv.app.ui.screens.NowPlayingScreen() } }
            snap(c3, dir, "panel_$p", 60)
            c3.pause().stop().destroy()
        }
        vn.songtv.app.ui.screens.panelForTest = null
        vn.songtv.app.music.LyricsTiming.nowForTest = null
        c.pause().stop().destroy()
    }
}
