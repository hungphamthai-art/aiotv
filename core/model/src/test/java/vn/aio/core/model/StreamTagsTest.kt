package vn.aio.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamTagsTest {
    @Test fun parsesTypicalAddonText() {
        val t = StreamTags.parse("Torrentio\n4K DV | HDR\nMovie.2021.2160p.UHD.BluRay.REMUX.HEVC.TrueHD.Atmos.7.1\n👤 120 💾 58.2 GB ⚙️ ThePirateBay")
        assertEquals(2160, t.height); assertEquals("4K", t.qualityLabel); assertEquals("Dolby Vision", t.hdr)
        assertEquals("HEVC", t.codec); assertEquals("Atmos 7.1", t.audio); assertEquals("REMUX", t.source); assertEquals(120, t.seeders)
        assertEquals("58.2 GB", t.sizeLabel)
    }

    @Test fun webAndSmall() {
        val t = StreamTags.parse("Movie 1080p WEB-DL DDP5.1 x264 1,4 GB")
        assertEquals(1080, t.height); assertEquals("H.264", t.codec); assertEquals("DD+ 5.1", t.audio); assertEquals("WEB-DL", t.source)
        assertEquals("1.4 GB", t.sizeLabel)
        assertEquals(0, StreamTags.parse("Trailer").height)
    }

    @Test fun ordersByQualityThenSize() {
        val opts = listOf("720p 900 MB", "1080p 2 GB", "2160p 10 GB", "1080p 8 GB").map { StreamOption("https://x/$it", it) }
        val sorted = opts.map { it to StreamTags.parse(it.title) }.sortedWith(StreamTags.order).map { it.first.title }
        assertEquals(listOf("2160p 10 GB", "1080p 8 GB", "1080p 2 GB", "720p 900 MB"), sorted)
    }
}
