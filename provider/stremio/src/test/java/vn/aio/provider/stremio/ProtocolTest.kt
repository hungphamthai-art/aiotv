package vn.aio.provider.stremio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixtures follow the Stremio add-on protocol v3 (manifest, stream responses). */
class ProtocolTest {
    private val manifest = """{"id":"org.example.streams","version":"1.2.0","name":"Example","types":["movie","series"],
      "idPrefixes":["tt"],"resources":["stream",{"name":"meta","types":["series"],"idPrefixes":["kitsu:"]},"catalog"],
      "catalogs":[{"type":"movie","id":"top","name":"Top"},{"type":"series","id":"s","name":"Search only","extra":[{"name":"search","isRequired":true}]}]}"""

    @Test fun manifestResourcesAndCatalogs() {
        val m = Protocol.parseManifest(manifest)
        assertTrue(m.supports("stream", "movie", "tt0111161"))
        assertTrue(m.supports("stream", "series", "tt0903747:1:2"))
        assertFalse(m.supports("stream", "movie", "kitsu:1"))
        assertTrue(m.supports("meta", "series", "kitsu:1"))
        assertFalse(m.supports("meta", "movie", "kitsu:1"))
        assertEquals(2, m.catalogs.size); assertTrue(m.catalogs[1].requiredExtra); assertFalse(m.catalogs[0].requiredExtra)
    }

    @Test fun streamsMapToPlayableOrExplained() {
        val json = """{"streams":[
          {"name":"Ex 1080p","title":"Movie.1080p.mkv\n2.1 GB","url":"https://cdn.example/m.mkv",
           "behaviorHints":{"proxyHeaders":{"request":{"Referer":"https://example"}}},"subtitles":[{"url":"https://s/vi.srt","lang":"vie"}]},
          {"title":"Torrent","infoHash":"abcdef0123456789"},
          {"title":"Trailer","ytId":"PLl99DlL6b4"},
          {"title":"Web","externalUrl":"https://example.com/watch"},
          {"title":"nothing"}]}"""
        val s = Protocol.parseStreams(json, "Example")
        assertEquals(4, s.size)
        assertNull(s[0].unsupported); assertEquals("https://example", s[0].headers["Referer"]); assertEquals("vie", s[0].subtitles[0].lang)
        assertTrue(s[0].title.startsWith("Ex 1080p"))
        assertNotNull(s[1].unsupported); assertTrue(s[1].url.startsWith("magnet:"))
        assertEquals("https://www.youtube.com/watch?v=PLl99DlL6b4", s[2].url); assertNull(s[2].unsupported)
        assertNotNull(s[3].unsupported)
    }

    @Test fun subtitles() {
        val s = Protocol.parseSubtitles("""{"subtitles":[{"id":"1","url":"https://subs/1.srt","lang":"vie"},{"id":"2","url":"ftp://x","lang":"eng"},{"id":"3","url":"https://subs/3.srt"}]}""", "OpenSubtitles v3")
        assertEquals(2, s.size); assertEquals("vie", s[0].lang); assertEquals("und", s[1].lang); assertEquals("OpenSubtitles v3", s[0].label)
    }

    @Test fun libraryHistory() {
        val a = org.json.JSONArray("""[
          {"_id":"tt0111161","type":"movie","name":"Shawshank","poster":"p","removed":false,"temp":false,"state":{"lastWatched":"2026-12-01T20:00:00.000Z","timeOffset":3600000,"duration":8520000,"video_id":"tt0111161"}},
          {"_id":"tt0903747","type":"series","name":"Breaking Bad","state":{"lastWatched":"2026-12-02T20:00:00.000Z","timeOffset":120000,"duration":2800000,"video_id":"tt0903747:2:3"}},
          {"_id":"tt1","type":"movie","name":"Gone","removed":true,"state":{"lastWatched":"2026-12-02T20:00:00.000Z"}},
          {"_id":"tt2","type":"movie","name":"Temp","removed":true,"temp":true,"state":{"lastWatched":"2026-12-03T20:00:00.000Z","timeOffset":600000,"duration":6000000}},
          {"_id":"kitsu:1","type":"series","name":"Anime","state":{"lastWatched":"2026-12-02T20:00:00.000Z"}}]""")
        val l = Protocol.parseLibrary(a)
        assertEquals(3, l.size)
        assertEquals("Temp", l[2].first.title) // watched-but-not-in-library = Stremio "continue watching"
        assertEquals("cinemeta:movie:tt0111161", l[0].first.url); assertEquals(3600000L, l[0].second.pos)
        assertEquals("cinemeta:series:tt0903747:2:3", l[1].first.url); assertEquals("Breaking Bad · S2:E3", l[1].first.title)
    }

    @Test fun transportUrls() {
        assertEquals("https://a.example/xyz", Addon.baseOf("stremio://a.example/xyz/manifest.json"))
        assertEquals("org|series|kitsu:1:2", StremioProvider.parse("stremio:org|series|kitsu:1:2").toList().joinToString("|"))
    }
}
