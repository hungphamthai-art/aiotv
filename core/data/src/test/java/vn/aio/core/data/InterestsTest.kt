package vn.aio.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import vn.aio.core.model.Item
import vn.aio.core.model.Kind

/** Recommendation engine on sample behaviour (no network, no invented profile). */
class InterestsTest {
    private fun v(id: String, title: String, ch: String, views: Long = 100_000) =
        Item("https://www.youtube.com/watch?v=$id", title, author = ch, authorUrl = "https://www.youtube.com/channel/$ch", kind = Kind.VIDEO, duration = 600, views = views)

    @Before fun fresh() {
        Interests.init(kotlin.io.path.createTempDirectory().toFile()); Interests.reset(); Interests.paused = false
    }

    @Test fun learnsChannelsAndTopics() {
        val football = v("a", "Arsenal vs Man City Premier League highlights", "sofa")
        repeat(3) { Interests.learnWatch(football.copy(url = football.url + it), 600_000, 600_000) }
        val sameTopic = v("b", "Premier League: top 10 goals", "other")
        val unrelated = v("c", "Cách nấu phở bò", "bep")
        assertTrue(Interests.score(sameTopic) > Interests.score(unrelated))
        assertTrue(Interests.score(v("d", "Something else", "sofa")) > Interests.score(unrelated))
    }

    @Test fun skipIsNegativeAndCompletionIsStrong() {
        val a = v("a", "GPU benchmark RTX", "tech")
        assertTrue(Interests.learnWatch(a, 8_000, 600_000) < 0)
        assertTrue(Interests.learnWatch(v("b", "GPU review", "tech"), 590_000, 600_000) >= 3.0)
        assertEquals(1L, Interests.metrics.skips)
        assertEquals(1L, Interests.metrics.completions)
    }

    @Test fun coldStartDoesNotPretend() {
        assertTrue(Interests.isEmpty)
        val r = Ranker.rank(listOf(Ranker.Candidate(v("a", "Some video", "x"), 0.9)), limit = 10)
        assertEquals(1, r.size)
        assertFalse(r.first().reason.startsWith("Vì bạn"))
    }

    @Test fun diversityAndBlocking() {
        val cands = (1..10).map { Ranker.Candidate(v("s$it", "Same channel video $it", "one"), 1.0 - it / 20.0) } +
            (1..10).map { Ranker.Candidate(v("o$it", "Other topic $it", "ch$it"), 0.5) }
        val r = Ranker.rank(cands, limit = 12, perChannel = 2)
        assertTrue(r.count { it.item.author == "one" } <= 2)
        Interests.blockChannel(v("x", "", "ch3"))
        Interests.notInterested(v("o4", "Other topic 4", "ch4"))
        val r2 = Ranker.rank(cands, limit = 20)
        assertTrue(r2.none { it.item.author == "ch3" })
        assertTrue(r2.none { it.item.key.endsWith("o4") })
    }

    @Test fun adaptsToANewInterest() {
        // long ago: cooking; now: football, watched to the end several times
        repeat(4) { Interests.learnWatch(v("c$it", "Nấu ăn món ngon $it", "bep"), 600_000, 600_000) }
        repeat(4) { Interests.learnWatch(v("f$it", "Premier League highlights $it", "sofa"), 600_000, 600_000) }
        val cands = listOf(
            Ranker.Candidate(v("x1", "Premier League goals of the week", "sport2"), 0.5),
            Ranker.Candidate(v("x2", "Random vlog day", "vlog"), 0.5),
        )
        val r = Ranker.rank(cands, limit = 2, discoveryShare = 0.0)
        assertTrue(r.first().item.url.endsWith("x1"))
        assertTrue(r.first().reason.isNotBlank())
    }

    @Test fun pausedLearnsNothing() {
        Interests.paused = true
        Interests.learnWatch(v("a", "Premier League", "sofa"), 600_000, 600_000)
        assertTrue(Interests.isEmpty)
    }
}
