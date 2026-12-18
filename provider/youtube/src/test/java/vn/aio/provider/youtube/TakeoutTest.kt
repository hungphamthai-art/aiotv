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
}
