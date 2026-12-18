package vn.aio.core.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelTest {
    @Test fun jsonRoundTripKeepsEveryField() {
        val i = Item("cinemeta:movie:tt1", "Film", kind = Kind.MOVIE, backdrop = "b", logo = "l",
            description = "d", year = "2024", rating = "7.1", genres = "Action", runtime = "120 min", trailerYt = "abcdefghijk")
        assertEquals(i, Item.fromJson(JSONObject(i.toJson().toString())))
    }

    @Test fun readsSong1_0_0Format() {
        // Exactly what Sóng 1.0.0 wrote: no movie fields, kind as name.
        val old = JSONObject("""{"url":"https://www.youtube.com/watch?v=dQw4w9WgXcQ","title":"T","author":"A","authorUrl":"","thumb":"","duration":212,"kind":"SONG","views":5,"uploaded":"","live":false,"count":-1}""")
        val i = Item.fromJson(old)
        assertEquals(Kind.SONG, i.kind); assertEquals("dQw4w9WgXcQ", i.key); assertNull(i.backdrop)
    }

    @Test fun unknownKindFallsBackToVideo() {
        assertEquals(Kind.VIDEO, Item.fromJson(JSONObject("""{"url":"u","kind":"PODCAST"}""")).kind)
    }

    @Test fun progressResumableWindow() {
        assertEquals(true, Progress(600_000, 3_600_000, 0).resumable)
        assertEquals(false, Progress(10_000, 3_600_000, 0).resumable)   // < 30 s
        assertEquals(false, Progress(3_500_000, 3_600_000, 0).resumable) // > 95 %
    }
}
