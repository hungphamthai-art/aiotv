package vn.songtv.app

import vn.aio.core.designsystem.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.aio.core.model.Item
import vn.songtv.app.provider.lyrics.Lyrics
import vn.aio.core.model.formatDuration

class LyricsAndItemTest {
    @Test
    fun parsesSyncedLyricsWithMultipleTimestamps() {
        val l = Lyrics.parse("[00:12.50]Hello\n[01:02.3][01:30.00]Chorus\n", "")!!
        assertEquals(listOf(12_500L, 62_300L, 90_000L), l.map { it.timeMs })
        assertEquals("Chorus", l[2].text)
    }

    @Test
    fun fallsBackToPlainLyrics() {
        val l = Lyrics.parse("", "line one\nline two")!!
        assertEquals(-1L, l[0].timeMs)
        assertEquals(2, l.size)
    }

    @Test
    fun noLyricsGivesNull() = assertNull(Lyrics.parse("", ""))

    @Test
    fun cleansVideoTitles() {
        assertEquals("Chúng Ta Của Hiện Tại", Lyrics.cleanTitle("Chúng Ta Của Hiện Tại (Official Music Video)"))
        assertEquals("Song", Lyrics.cleanTitle("Song ft. Someone"))
        assertEquals("Song", Lyrics.cleanTitle("Song | Live at X"))
    }

    @Test
    fun extractsVideoIdsFromAllUrlShapes() {
        assertEquals("dQw4w9WgXcQ", Item("https://www.youtube.com/watch?v=dQw4w9WgXcQ", "").videoId)
        assertEquals("dQw4w9WgXcQ", Item("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=x", "").videoId)
        assertEquals("dQw4w9WgXcQ", Item("https://youtu.be/dQw4w9WgXcQ", "").videoId)
        assertEquals("dQw4w9WgXcQ", Item("https://www.youtube.com/shorts/dQw4w9WgXcQ", "").videoId)
        assertNull(Item("https://www.youtube.com/@channel", "").videoId)
    }

    @Test
    fun formatsDurations() {
        assertEquals("3:05", formatDuration(185))
        assertEquals("1:00:01", formatDuration(3601))
        assertEquals("", formatDuration(-1))
    }
}
