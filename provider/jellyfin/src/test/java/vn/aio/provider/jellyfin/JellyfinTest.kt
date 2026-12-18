package vn.aio.provider.jellyfin

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.aio.core.model.Kind

/** Field names follow Jellyfin's BaseItemDto. */
class JellyfinTest {
    private val srv = "http://192.168.1.10:8096"

    @Test fun mapsMovieEpisodeAudio() {
        val m = JellyfinProvider.map(JSONObject("""{"Id":"m1","Name":"Film","Type":"Movie","ProductionYear":2020,"Genres":["Drama","War","X"],"RunTimeTicks":72000000000,"BackdropImageTags":["a"],"CommunityRating":7.46}"""), srv)!!
        assertEquals("jellyfin:movie:m1", m.url); assertEquals(Kind.MOVIE, m.kind); assertEquals("120 phút", m.runtime); assertEquals("Drama, War", m.genres)
        assertEquals("7.5", m.rating); assertEquals("$srv/Items/m1/Images/Backdrop?maxWidth=1280", m.backdrop)
        val e = JellyfinProvider.map(JSONObject("""{"Id":"e1","Name":"Pilot","Type":"Episode","SeriesId":"s1","SeriesName":"Show","ParentIndexNumber":1,"IndexNumber":2}"""), srv)!!
        assertEquals("jellyfin:series:s1:1:2", e.url)
        assertEquals(Triple("series", "s1", 1 to 2), JellyfinProvider.parse(e.url))
        val a = JellyfinProvider.map(JSONObject("""{"Id":"a1","Name":"Song","Type":"Audio","AlbumId":"al","RunTimeTicks":2000000000}"""), srv)!!
        assertEquals(Kind.SONG, a.kind); assertEquals(200, a.duration)
        assertNull(JellyfinProvider.map(JSONObject("""{"Id":"f","Type":"Folder"}"""), srv))
    }

    @Test fun serverAddress() {
        assertEquals("http://192.168.1.10:8096", JellyfinProvider.normalizeServer(" 192.168.1.10:8096/ "))
        assertEquals("https://jf.example.com", JellyfinProvider.normalizeServer("https://jf.example.com/"))
    }
}
