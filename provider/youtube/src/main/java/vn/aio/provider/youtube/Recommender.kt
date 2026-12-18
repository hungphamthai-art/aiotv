package vn.aio.provider.youtube

import vn.aio.core.model.Item

/**
 * Builds a "for you" list from several candidate lists, each one the videos YouTube itself lists
 * next to a seed the viewer cares about (a video they liked or watched, a song they played).
 *
 * Score = how many seeds point at an item (agreement between the viewer's own tastes), plus the
 * seed's weight (recent and liked seeds count more), plus a bonus for channels they subscribe to.
 * Items they already watched / liked are dropped, shorts are dropped, and no channel may fill more
 * than [perChannel] places, so the list stays varied.
 */
object Recommender {
    data class Seeded(val items: List<Item>, val weight: Double)

    fun blend(
        sources: List<Seeded>,
        exclude: Set<String> = emptySet(),
        favouriteChannels: Set<String> = emptySet(),
        limit: Int = 40,
        perChannel: Int = 3,
        skipShorts: Boolean = true,
    ): List<Item> {
        class Acc(val item: Item, var score: Double, var hits: Int, val firstSeen: Int)
        val acc = LinkedHashMap<String, Acc>()
        var order = 0
        for (src in sources) {
            src.items.forEachIndexed { rank, it ->
                if (!it.isStream || it.isLive) return@forEachIndexed
                if (it.key in exclude) return@forEachIndexed
                if (skipShorts && it.duration in 1..61) return@forEachIndexed
                // Higher in YouTube's own list = closer to the seed.
                val s = src.weight * (1.0 - rank.coerceAtMost(30) / 40.0)
                val a = acc.getOrPut(it.key) { Acc(it, 0.0, 0, order++) }
                a.score += s; a.hits++
            }
        }
        for (a in acc.values) {
            if (a.hits > 1) a.score *= 1.0 + 0.6 * (a.hits - 1)
            if (channelKey(a.item) in favouriteChannels) a.score *= 1.35
            // Learnt while watching on this TV: channels and topics watched lately rank higher.
            a.score *= 1.0 + kotlin.math.min(1.5, vn.aio.core.data.Interests.score(a.item) * 0.25)
        }
        val perCh = HashMap<String, Int>()
        return acc.values.sortedWith(compareByDescending<Acc> { it.score }.thenBy { it.firstSeen })
            .filter { a -> val c = channelKey(a.item); val n = perCh.getOrDefault(c, 0); if (n >= perChannel) false else { perCh[c] = n + 1; true } }
            .take(limit).map { it.item }
    }

    /** Channel identity: its URL when known, else the uploader name. */
    fun channelKey(i: Item): String = i.authorUrl?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: i.author.lowercase()

    /** Seeds in the order they matter: alternate liked and watched, newest first, no repeats. */
    fun seeds(liked: List<Item>, watched: List<Item>, max: Int): List<Pair<Item, Double>> {
        val out = ArrayList<Pair<Item, Double>>(); val seen = HashSet<String>()
        val l = liked.iterator(); val w = watched.iterator(); var i = 0
        while (out.size < max && (l.hasNext() || w.hasNext())) {
            val fromLiked = (i % 2 == 0 && l.hasNext()) || !w.hasNext()
            val next = if (fromLiked) l.next() else w.next()
            i++
            if (!seen.add(next.key)) continue
            // Newest seeds weigh most; a like is a stronger signal than a watch.
            val recency = 1.0 - out.size * 0.07
            out += next to (if (fromLiked) 1.2 else 1.0) * recency.coerceAtLeast(0.5)
        }
        return out
    }
}
