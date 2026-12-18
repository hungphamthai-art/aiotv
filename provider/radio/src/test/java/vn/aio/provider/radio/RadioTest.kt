package vn.aio.provider.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioTest {
    @Test fun parsesStationsAndSkipsBroken() {
        val json = """[{"name":" VOV1 ","url":"http://a/x","url_resolved":"https://a/x.m3u8","favicon":"https://a/i.png","country":"Vietnam","tags":"news,talk,vov"},
                       {"name":"Bad","url":"ftp://x"},{"name":"VOV1 dup","url_resolved":"https://a/x.m3u8"}]"""
        val s = RadioProvider.parse(json)
        assertEquals(1, s.size)
        assertEquals("VOV1", s[0].title); assertEquals("radio:https://a/x.m3u8", s[0].url)
        assertEquals("Vietnam • news, talk", s[0].author); assertTrue(s[0].isLive)
    }
}
