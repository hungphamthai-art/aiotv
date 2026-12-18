package vn.aio.core.data

import org.junit.Assert.assertTrue
import org.junit.Test
import vn.aio.core.model.Item
import vn.aio.core.model.Kind

class InterestsTest {
    @Test fun learnsChannelsAndTopics() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        Interests.init(dir)
        val football = Item("https://www.youtube.com/watch?v=a", "Arsenal vs Man City Premier League highlights", author = "SOFA Zone", kind = Kind.VIDEO)
        repeat(3) { Interests.learn(football, 1.0) }
        val sameTopic = Item("https://www.youtube.com/watch?v=b", "Premier League: top 10 goals", author = "Khác", kind = Kind.VIDEO)
        val other = Item("https://www.youtube.com/watch?v=c", "Cách nấu phở", author = "Bếp", kind = Kind.VIDEO)
        assertTrue(Interests.score(sameTopic) > Interests.score(other))
        assertTrue(Interests.score(football) > Interests.score(sameTopic))
    }
}
