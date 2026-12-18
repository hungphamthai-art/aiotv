package vn.aio.core.data

import vn.aio.core.model.Item
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.tanh

/**
 * Personal ranking for video suggestions (hybrid):
 *  - interest: the taste profile (channel + topic words, long-term and recent days) — [Interests];
 *  - sequence: closeness to the last few videos watched (what the viewer is digging into now);
 *  - relatedness: how strongly YouTube's own "related" graph links it to the viewer's seeds
 *    ([Candidate.base], 0..1) — this graph already carries what similar viewers watch together;
 *  - popularity and freshness: small weights only, so a viral or brand-new video never wins on
 *    those alone.
 * Then diversity (MMR: no near-duplicates, at most [perChannel] per channel) and a share of
 * discovery: videos outside the viewer's known topics that are still well linked.
 * Every pick gets a reason the viewer can read ("Vì bạn hay xem kênh …").
 */
object Ranker {
    data class Candidate(val item: Item, val base: Double, val seedTitle: String? = null)
    data class Ranked(val item: Item, val score: Double, val reason: String, val discovery: Boolean)

    private fun jaccard(a: Set<String>, b: Set<String>): Double =
        if (a.isEmpty() || b.isEmpty()) 0.0 else a.intersect(b).size.toDouble() / a.union(b).size

    fun rank(
        candidates: List<Candidate>,
        limit: Int = 48,
        perChannel: Int = 2,
        discoveryShare: Double = 0.15,
        exclude: Set<String> = emptySet(),
        now: Long = System.currentTimeMillis(),
    ): List<Ranked> {
        val recent = Interests.recentWatches(6).filter { it.completion >= 0.3 }
        val recentTokens = recent.map { Interests.tokens(it.title).toSet() }
        val known = !Interests.isEmpty
        class S(val c: Candidate, val tokens: Set<String>, val interest: Double, val seq: Double, val total: Double, val parts: Interests.Parts)
        val scored = candidates.asSequence()
            .filter { it.item.isStream && !it.item.isLive && it.item.key !in exclude && !Interests.isBlocked(it.item) }
            .filter { it.item.duration !in 1..61 } // Shorts have their own row
            .distinctBy { it.item.key }
            .map { c ->
                val p = Interests.parts(c.item, now)
                val interest = if (known) tanh((p.channel * 0.6 + p.topic * 0.4) / 4.0).coerceAtLeast(-1.0) else 0.0
                val toks = Interests.tokens(c.item.title).toSet()
                // newer watches count more
                val seq = recentTokens.mapIndexed { i, t -> jaccard(toks, t) * (1.0 - i * 0.12) }.maxOrNull() ?: 0.0
                val pop = if (c.item.views > 0) min(1.0, log10(c.item.views.toDouble()) / 7.0) else 0.3
                val fresh = uploadedAgeDays(c.item.uploaded, now)?.let { if (it <= 7) 1.0 else if (it <= 30) 0.5 else 0.0 } ?: 0.0
                // Without any behaviour yet (cold start) relatedness and popularity carry the list.
                val total = if (known) 0.42 * interest + 0.22 * seq + 0.24 * c.base + 0.08 * pop + 0.04 * fresh
                            else 0.65 * c.base + 0.25 * pop + 0.10 * fresh
                S(c, toks, interest, seq, total, p)
            }.toList()

        val main = ArrayList<Ranked>(); val perCh = HashMap<String, Int>(); val pickedTokens = ArrayList<Set<String>>()
        val discoverySlots = if (known) (limit * discoveryShare).toInt() else 0
        val pool = scored.sortedByDescending { it.total }.toMutableList()
        fun channelOk(i: Item) = (perCh[Interests.channelKey(i)] ?: 0) < perChannel
        fun take(s: S, discovery: Boolean) {
            perCh.merge(Interests.channelKey(s.c.item), 1, Int::plus); pickedTokens += s.tokens
            val why = when {
                discovery -> Interests.DISCOVERY
                s.parts.recentChannel -> "Vì gần đây bạn hay xem kênh ${s.c.item.author}"
                s.parts.channel > 1.5 -> "Vì bạn hay xem kênh ${s.c.item.author}"
                s.seq > 0.2 && recent.isNotEmpty() -> "Giống video bạn vừa xem: “${recent.first().title.take(50)}”"
                s.parts.topWord != null && s.parts.topic > 0.8 -> "Vì bạn quan tâm “${s.parts.topWord}”"
                s.c.seedTitle != null -> "Liên quan đến “${s.c.seedTitle.take(50)}”"
                else -> "Phổ biến với người xem nội dung tương tự"
            }
            Interests.setReason(s.c.item.key, why)
            main += Ranked(s.c.item, s.total, why, discovery)
        }
        // MMR: best score minus similarity to what is already picked.
        while (main.size < limit - discoverySlots && pool.isNotEmpty()) {
            val best = pool.filter { channelOk(it.c.item) }.maxByOrNull { s ->
                s.total - 0.25 * (pickedTokens.maxOfOrNull { jaccard(s.tokens, it) } ?: 0.0)
            } ?: break
            pool.remove(best)
            if (best.interest < -0.3) continue // the viewer pushed this kind of video away
            take(best, false)
        }
        // Discovery: well linked, but outside the viewer's known channels and topics.
        if (discoverySlots > 0) {
            val disc = pool.filter { channelOk(it.c.item) && it.interest in -0.05..0.1 && it.c.base >= 0.3 }
                .sortedByDescending { it.c.base }.take(discoverySlots)
            // spread them through the list rather than at the end
            disc.forEach { take(it, true) }
            val d = main.filter { it.discovery }; val m = main.filter { !it.discovery }.toMutableList()
            d.forEachIndexed { i, r -> m.add(min(m.size, 5 + i * 6), r) }
            return m
        }
        return main
    }

    /** Days since upload, from an ISO date (YouTube API) or the app's "x ngày trước" text. */
    fun uploadedAgeDays(raw: String?, now: Long): Double? {
        if (raw.isNullOrBlank()) return null
        runCatching { return (now - java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli()) / 86_400_000.0 }
        val m = Regex("""(\d+)\s*(giờ|ngày|tuần|tháng|năm|hour|day|week|month|year)""", RegexOption.IGNORE_CASE).find(raw) ?: return null
        val n = m.groupValues[1].toDouble()
        return when (m.groupValues[2].lowercase().take(3)) {
            "giờ", "hou" -> n / 24; "ngà", "day" -> n; "tuầ", "wee" -> n * 7; "thá", "mon" -> n * 30; else -> n * 365
        }
    }
}
