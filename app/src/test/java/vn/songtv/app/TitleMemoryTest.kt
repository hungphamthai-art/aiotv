package vn.songtv.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.aio.core.model.StreamOption
import vn.songtv.app.player.TitleMemory

class TitleMemoryTest {
    private fun s(title: String, src: String = "[RD+] Torrentio", url: String = title) = StreamOption(url, title, source = src)

    @Test fun seriesKeyDropsSeasonAndEpisode() {
        val ep = vn.aio.core.model.Item("stremio:series:tt3032476:5:3", "BCS", kind = vn.aio.core.model.Kind.VIDEO)
        assertEquals("stremio:series:tt3032476", TitleMemory.titleKey(ep))
    }

    @Test fun sameKindOfFileWins() {
        val c = TitleMemory.Choice(source = "[RD+] Torrentio", height = 2160, hdr = "Dolby Vision", codec = "HEVC", group = "NTb")
        val dv = s("Better.Call.Saul.S05E04.2160p.DV.HEVC-NTb.mkv")
        val hd = s("Better.Call.Saul.S05E04.1080p.x264-NTb.mkv")
        val other = s("Better.Call.Saul.S05E04.2160p.DV.HEVC-NTb.mkv", src = "Comet")
        assertTrue(TitleMemory.score(c, dv) > 0)
        assertEquals(-1, TitleMemory.score(c, hd))
        assertEquals(-1, TitleMemory.score(c, other))
    }

    @Test fun vietsubIsKept() {
        val c = TitleMemory.Choice(source = "Phim", height = 1080, vietsub = true)
        assertEquals(-1, TitleMemory.score(c, s("Tap 4 1080p", src = "Phim")))
        assertTrue(TitleMemory.score(c, s("Tap 4 1080p Vietsub", src = "Phim")) > 0)
    }
}
