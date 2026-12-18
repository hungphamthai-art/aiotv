package vn.songtv.app

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.songtv.app.player.Lang
import vn.songtv.app.player.SubtitleParser

class SubtitleTest {
    @Test fun srt() {
        val c = SubtitleParser.parse("1\r\n00:00:01,500 --> 00:00:03,000\r\n<i>Xin chào</i>\r\nthế giới\r\n\r\n2\r\n00:01:02,000 --> 00:01:04,250\r\n{\\an8}Tạm biệt\r\n")
        assertEquals(2, c.size)
        assertEquals(1500L, c[0].start); assertEquals("Xin chào\nthế giới", c[0].text)
        assertEquals(64250L, c[1].end); assertEquals("Tạm biệt", c[1].text)
        assertEquals("Xin chào\nthế giới", SubtitleParser.at(c, 2000)); assertEquals("", SubtitleParser.at(c, 3500))
    }

    @Test fun vtt() {
        val c = SubtitleParser.parse("WEBVTT\n\n00:05.000 --> 00:07.000 align:start\nHello\n\nNOTE x\n\n01:00:00.000 --> 01:00:01.000\n<c.yellow>Bye</c>\n")
        assertEquals(listOf(5000L, 3_600_000L), c.map { it.start }); assertEquals("Bye", c[1].text)
    }

    @Test fun ass() {
        val c = SubtitleParser.parse("[Script Info]\nTitle: x\n\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\nDialogue: 0,0:00:02.50,0:00:04.00,Default,,0,0,0,,{\\b1}Một, hai\\Nba\n")
        assertEquals(1, c.size); assertEquals(2500L, c[0].start); assertEquals("Một, hai\nba", c[0].text)
    }

    @Test fun decodeVietnameseLegacyAndUtf8() {
        val s = "Tiếng Việt"
        assertEquals(s, SubtitleParser.decode(s.toByteArray(Charsets.UTF_8), "vie"))
        val legacy = "Xin chào".toByteArray(charset("windows-1258"))
        assertEquals("Xin chào", SubtitleParser.decode(legacy, "vie"))
    }

    @Test fun languages() {
        assertEquals("vi", Lang.code("vie")); assertEquals("en", Lang.code("eng")); assertEquals("pt", Lang.code("pob")); assertEquals("vi", Lang.code("vi-VN"))
        assertEquals("Tiếng Việt", Lang.name("vie"))
    }
}
