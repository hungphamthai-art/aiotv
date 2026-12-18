package vn.aio.provider.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.aio.core.model.Item
import vn.aio.core.model.Kind

class RecommenderTest {
    private fun v(id: String, ch: String = "c$id", dur: Long = 600) =
        Item("https://www.youtube.com/watch?v=${id.padEnd(11, '0')}", "t$id", author = ch, authorUrl = "https://www.youtube.com/channel/$ch", duration = dur, kind = Kind.VIDEO)

    @Test fun agreementBetweenSeedsRanksFirst() {
        val a = Recommender.Seeded(listOf(v("a"), v("b"), v("shared")), 1.0)
        val b = Recommender.Seeded(listOf(v("c"), v("shared")), 1.0)
        assertEquals(v("shared").key, Recommender.blend(listOf(a, b)).first().key)
    }

    @Test fun dropsWatchedShortsAndLive() {
        val s = Recommender.Seeded(listOf(v("seen"), v("short", dur = 30), v("live").copy(isLive = true), v("ok")), 1.0)
        val out = Recommender.blend(listOf(s), exclude = setOf(v("seen").key))
        assertEquals(listOf(v("ok").key), out.map { it.key })
    }

    @Test fun limitsOneChannel() {
        val s = Recommender.Seeded((1..6).map { v("x$it", ch = "same") } + v("o", ch = "other"), 1.0)
        val out = Recommender.blend(listOf(s), perChannel = 2)
        assertEquals(2, out.count { it.author == "same" })
        assertTrue(out.any { it.author == "other" })
    }

    @Test fun subscribedChannelsGetABoost() {
        val s = Recommender.Seeded(listOf(v("a", ch = "x"), v("b", ch = "fav")), 1.0)
        assertEquals("fav", Recommender.blend(listOf(s), favouriteChannels = setOf("fav")).first().author)
    }

    @Test fun seedsAlternateLikedAndWatchedWithoutRepeats() {
        val liked = listOf(v("l1"), v("both"))
        val watched = listOf(v("both"), v("w2"))
        val seeds = Recommender.seeds(liked, watched, 10).map { it.first.title }
        assertEquals(listOf("tl1", "tboth", "tw2"), seeds)
        assertFalse(seeds.size != seeds.toSet().size)
    }
}
