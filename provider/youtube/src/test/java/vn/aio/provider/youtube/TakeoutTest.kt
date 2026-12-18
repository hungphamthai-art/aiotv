package vn.aio.provider.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.aio.core.model.Kind

class TakeoutTest {
    @Test fun readsJsonCountsPlaysAndSkipsAds() {
        val json = """[
          {"header":"YouTube Music","title":"Watched Em Của Ngày Hôm Qua","titleUrl":"https://music.youtube.com/watch?v=AAAAAAAAAAA","subtitles":[{"name":"Sơn Tùng M-TP - Topic","url":"https://www.youtube.com/channel/UC1"}],"time":"2026-12-17T10:00:00Z"},
          {"header":"YouTube","title":"Watched Học Kotlin cơ bản","titleUrl":"https://www.youtube.com/watch?v=BBBBBBBBBBB","subtitles":[{"name":"Dev VN","url":"https://www.youtube.com/channel/UC2"}],"time":"2026-12-16T10:00:00Z"},
          {"header":"YouTube","title":"Watched Em Của Ngày Hôm Qua","titleUrl":"https://www.youtube.com/watch?v=AAAAAAAAAAA","time":"2026-12-15T10:00:00Z"},
          {"header":"YouTube","title":"Watched Quảng cáo","titleUrl":"https://www.youtube.com/watch?v=CCCCCCCCCCC","details":[{"name":"From Google Ads"}],"time":"2026-12-14T10:00:00Z"},
          {"header":"YouTube","title":"Watched https://www.youtube.com/watch?v=DDDDDDDDDDD","titleUrl":"https://www.youtube.com/watch?v=DDDDDDDDDDD","time":"2026-12-13T10:00:00Z"}
        ]"""
        val items = Takeout.parse(json)
        assertEquals(2, items.size)
        assertEquals(Kind.SONG, items[0].kind); assertEquals(2L, items[0].count); assertEquals("Sơn Tùng M-TP", items[0].author)
        assertEquals(Kind.VIDEO, items[1].kind); assertEquals("Học Kotlin cơ bản", items[1].title)
    }

    @Test fun vietnameseMusicHeaderAndArtistTitles() {
        val html = """<div class="outer-cell"><p class="mdl-typography--title">YouTube Âm nhạc<br></p>Đã xem <a href="https://music.youtube.com/watch?v=GGGGGGGGGGG">Cũng Đành Thôi</a><br><a href="https://www.youtube.com/channel/UC5">Đức Phúc</a></div>
          <div class="outer-cell"><p class="mdl-typography--title">YouTube<br></p>Đã xem <a href="https://www.youtube.com/watch?v=HHHHHHHHHHH">Cry - Cigarettes After Sex</a><br><a href="https://www.youtube.com/channel/UC6">Cigarettes After Sex</a></div>
          <div class="outer-cell"><p class="mdl-typography--title">YouTube<br></p>Đã xem <a href="https://www.youtube.com/watch?v=IIIIIIIIIII">RDR2 - How to get more speed | Guide</a><br><a href="https://www.youtube.com/channel/UC7">Gamer</a></div>"""
        val items = Takeout.parse(html)
        assertEquals(listOf(Kind.SONG, Kind.SONG, Kind.VIDEO), items.map { it.kind })
    }

    @Test fun readsCsvParts() {
        val lib = Takeout.librarySongs("Mã video,Song Title,Album Title,Artist Name 1,Artist Name 2\nrRQqE402ooI,\"' CHẲNG CẦN BÌNH YÊN |\",x,Hà An Huy,Cloudee\n")
        assertEquals("CHẲNG CẦN BÌNH YÊN", lib.single().title); assertEquals("Hà An Huy, Cloudee", lib.single().author)
        val subs = Takeout.subscriptions("Mã nhận dạng kênh,URL kênh,Tiêu đề kênh\nUC7mNuR550ASKZpjjKaT2bYA,http://www.youtube.com/channel/UC7mNuR550ASKZpjjKaT2bYA,CNCP\n")
        assertEquals("CNCP", subs.single().title)
    }

    @Test fun readsHtmlExport() {
        val html = """<div class="outer-cell mdl-cell"><div class="mdl-grid"><div class="header-cell"><p class="mdl-typography--title">YouTube<br></p></div>
          <div class="content-cell">Đã xem&nbsp;<a href="https://www.youtube.com/watch?v=EEEEEEEEEEE">Sơn Tùng M-TP | Official Music Video</a><br><a href="https://www.youtube.com/channel/UC3">Sơn Tùng M-TP Official</a><br>17 thg 12, 2026</div></div></div>
          <div class="outer-cell mdl-cell"><div class="mdl-grid"><div class="header-cell"><p class="mdl-typography--title">YouTube<br></p></div>
          <div class="content-cell">Đã xem&nbsp;<a href="https://www.youtube.com/watch?v=FFFFFFFFFFF">Review điện thoại &amp; máy tính</a><br><a href="https://www.youtube.com/channel/UC4">Tinh tế</a><br></div></div></div>"""
        val items = Takeout.parse(html)
        assertEquals(2, items.size)
        assertEquals(Kind.SONG, items[0].kind)
        assertEquals("Review điện thoại & máy tính", items[1].title)
        assertTrue(items[1].url.startsWith("https://www.youtube.com/"))
    }

    /** Opt-in: TAKEOUT_ZIP=/path/to/takeout.zip prints what an import would bring in. */
    @Test fun realExport() {
        val path = System.getenv("TAKEOUT_ZIP") ?: return
        val t0 = System.currentTimeMillis()
        val r = Takeout.read(java.io.File(path))
        val songs = r.history.filter { it.kind == Kind.SONG }; val vids = r.history.filter { it.kind == Kind.VIDEO }
        println("TAKEOUT ${System.currentTimeMillis() - t0} ms: ${vids.size} videos, ${songs.size} songs, library ${r.library.size}, subs ${r.subscriptions.size}")
        println("TOP SONGS: " + songs.sortedByDescending { it.count }.take(8).joinToString(" / ") { "${it.title.take(40)} (${it.count})" })
        println("TOP VIDEOS: " + vids.sortedByDescending { it.count }.take(8).joinToString(" / ") { "${it.title.take(40)} (${it.count})" })
        assertTrue(r.history.isNotEmpty())
    }
}
