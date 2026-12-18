package vn.aio.provider.cinemeta

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.aio.core.model.Item
import vn.aio.core.model.Kind

/** Fixtures follow the Stremio add-on protocol responses (catalog "metas", meta "videos"/"trailerStreams"). */
class CinemetaParseTest {
    private val catalog = """{"metas":[
      {"id":"tt0111161","imdb_id":"tt0111161","type":"movie","name":"The Shawshank Redemption","poster":"https://images.metahub.space/poster/medium/tt0111161/img",
       "background":"https://images.metahub.space/background/medium/tt0111161/img","logo":"https://images.metahub.space/logo/medium/tt0111161/img",
       "releaseInfo":"1994","imdbRating":"9.3","genres":["Drama","Crime","Extra"],"runtime":"142 min","description":"Two imprisoned men bond.",
       "trailerStreams":[{"title":"Trailer","ytId":"PLl99DlL6b4"}]},
      {"id":"","name":"broken"},
      {"id":"tt0903747","type":"series","name":"Breaking Bad","poster":"p"}]}"""

    @Test fun catalogMapsToItemsAndSkipsBrokenEntries() {
        val items = CinemetaProvider.parseCatalog(catalog)
        assertEquals(2, items.size)
        val m = items[0]
        assertEquals("cinemeta:movie:tt0111161", m.url); assertEquals(Kind.MOVIE, m.kind)
        assertEquals("1994", m.year); assertEquals("9.3", m.rating); assertEquals("Drama, Crime", m.genres)
        assertEquals("PLl99DlL6b4", m.trailerYt)
        assertEquals(Kind.SERIES, items[1].kind)
    }

    @Test fun metaParsesEpisodesInOrderAndDropsSpecials() {
        val meta = JSONObject("""{"id":"tt0903747","type":"series","name":"Breaking Bad","cast":["Bryan Cranston","Aaron Paul"],
          "videos":[{"season":2,"episode":1,"name":"Seven Thirty-Seven"},{"season":1,"episode":2,"name":"Cat's in the Bag"},
                    {"season":1,"episode":1,"name":"Pilot","released":"2008-01-20T00:00:00.000Z"},{"season":0,"episode":1,"name":"Special"}],
          "trailers":[{"source":"HhesaQXLuRY","type":"Trailer"}]}""")
        val d = CinemetaProvider.parseMeta(meta, Item("cinemeta:series:tt0903747", "x"))
        assertEquals(listOf("Pilot", "Cat's in the Bag", "Seven Thirty-Seven"), d.episodes.map { it.title })
        assertEquals("2008-01-20", d.episodes[0].released)
        assertEquals(listOf("HhesaQXLuRY"), d.trailers)
        assertTrue(d.cast.contains("Aaron Paul"))
    }

    @Test fun parseUrl() {
        assertEquals("series" to "tt0903747", CinemetaProvider.parse("cinemeta:series:tt0903747"))
    }
}
