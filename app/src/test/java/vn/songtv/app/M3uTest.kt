package vn.songtv.app

import vn.aio.core.designsystem.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.songtv.app.provider.iptv.IptvProvider
import vn.songtv.app.provider.iptv.M3u

class M3uTest {
    private val sample = """
        #EXTM3U x-tvg-url="http://epg.example/guide.xml"
        #EXTINF:-1 tvg-id="a" tvg-logo="http://img.example/a.png" group-title="Tin tức",Kênh A HD
        http://stream.example/a/index.m3u8

        #EXTINF:-1,Kênh B, phụ đề
        #EXTGRP:Thể thao
        https://stream.example/b.m3u8
        #EXTINF:-1 group-title="Tin tức",Kênh C
        #EXTVLCOPT:http-user-agent=Mozilla
        http://stream.example/c
        not-a-url
    """.trimIndent()

    @Test fun parsesChannels() {
        val c = M3u.parse(sample)
        assertEquals(3, c.size)
        assertEquals("Kênh A HD", c[0].name); assertEquals("http://img.example/a.png", c[0].logo); assertEquals("Tin tức", c[0].group)
        assertEquals("phụ đề", c[1].name) // name = text after the LAST comma
        assertEquals("Thể thao", c[1].group)
        assertEquals("http://stream.example/c", c[2].url)
    }

    @Test fun rowsGroupInOrderAndItemsAreLive() {
        val rows = IptvProvider.toRows(M3u.parse(sample))
        assertEquals(listOf("Tin tức", "Thể thao"), rows.map { it.title })
        val first = rows[0].items[0]
        assertTrue(first.isLive); assertTrue(first.url.startsWith("iptv:http://stream.example/a"))
    }
}
