package vn.aio.core.data

import org.json.JSONArray
import org.json.JSONObject
import vn.aio.core.model.Item
import java.io.File
import kotlin.math.exp
import kotlin.math.ln

/**
 * The viewer's taste profile, learnt on this TV from what they actually do (nothing invented: with
 * no behaviour it stays empty and says so).
 *
 * Two layers, each over channels and topic words (from titles):
 *  - long-term: slow to change (fades ~0.5 % per event) — favourite channels and subjects;
 *  - short-term: what they are into these days (halves every 3 days).
 *
 * Signals and weights (see [learnWatch] and the other entry points): watched to the end +3, over
 * 80 % +2.2, over 50 % +1.2, over 10 % +0.3, under 10 % after a short look −0.8 (a skip); a replay
 * ×1.5; audio-only ×0.6 (it may be playing in the background); like +3, subscribe +4, saved for
 * later +2, search words +1.5 (short-term), "not interested" −2 and blocked, "don't recommend this
 * channel" blocks the channel. The viewer can also raise or lower a topic by hand, pause learning,
 * or reset everything.
 */
object Interests {
    private var file: File? = null
    private val lock = Any()

    private val longCh = HashMap<String, Double>()
    private val longWords = HashMap<String, Double>()
    /** value, time of last update (ms) */
    private val shortCh = HashMap<String, Pair<Double, Long>>()
    private val shortWords = HashMap<String, Pair<Double, Long>>()
    private val boosts = HashMap<String, Double>()
    private val blockedVideos = LinkedHashSet<String>()
    private val blockedChannels = LinkedHashSet<String>()
    /** Recent watches (newest last): key, channel, title, completion — the "sequence" signal. */
    private val recent = ArrayDeque<Watched>()
    /** Why each recommended video was suggested (shown in its menu). */
    private val reasons = LinkedHashMap<String, String>()

    data class Watched(val key: String, val url: String, val channel: String, val title: String, val completion: Double, val at: Long)

    // ---- evaluation counters (real events only) ----
    data class Metrics(
        var impressions: Long = 0, var clicks: Long = 0, var plays: Long = 0, var completions: Long = 0,
        var skips: Long = 0, var replays: Long = 0, var watchMs: Long = 0, var recPlays: Long = 0,
        var discoveryPlays: Long = 0,
    )
    val metrics = Metrics()

    @Volatile var paused = false
        set(v) { field = v; saveAsync() }

    private const val HALF_LIFE_MS = 3 * 24 * 3600_000.0
    private val stop = setOf(
        "the", "and", "for", "with", "from", "this", "that", "you", "your", "official", "video", "music", "full", "new", "part",
        "của", "và", "các", "những", "cho", "với", "trong", "này", "khi", "một", "không", "được", "là", "có", "người", "mới",
        "tập", "phần", "ft", "feat", "mv", "lyrics", "lyric", "hd", "4k", "live", "shorts", "short", "vs", "how", "why", "what",
        "về", "đã", "sẽ", "thì", "mà", "nhất", "rất", "quá", "bạn", "tôi", "anh", "em", "nào", "gì", "sao", "như", "thế",
    )

    // ------------------------------------------------------------------ persistence

    fun init(dir: File) {
        file = File(dir, "interests.json")
        runCatching {
            val f = file ?: return
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            synchronized(lock) {
                fun map(name: String, into: HashMap<String, Double>) = o.optJSONObject(name)?.let { c -> c.keys().forEach { k -> into[k] = c.getDouble(k) } }
                fun tmap(name: String, into: HashMap<String, Pair<Double, Long>>) = o.optJSONObject(name)?.let { c ->
                    c.keys().forEach { k -> val a = c.getJSONArray(k); into[k] = a.getDouble(0) to a.getLong(1) }
                }
                // v1 files had "channels"/"words" only: they become the long-term layer.
                map("channels", longCh); map("words", longWords)
                map("longCh", longCh); map("longWords", longWords); map("boosts", boosts)
                tmap("shortCh", shortCh); tmap("shortWords", shortWords)
                o.optJSONArray("blockedVideos")?.let { a -> for (i in 0 until a.length()) blockedVideos += a.getString(i) }
                o.optJSONArray("blockedChannels")?.let { a -> for (i in 0 until a.length()) blockedChannels += a.getString(i) }
                o.optJSONArray("recent")?.let { a ->
                    for (i in 0 until a.length()) {
                        val r = a.getJSONObject(i)
                        recent += Watched(r.getString("k"), r.optString("u"), r.getString("c"), r.getString("t"), r.getDouble("p"), r.getLong("a"))
                    }
                }
                o.optJSONObject("metrics")?.let { m ->
                    metrics.impressions = m.optLong("impressions"); metrics.clicks = m.optLong("clicks"); metrics.plays = m.optLong("plays")
                    metrics.completions = m.optLong("completions"); metrics.skips = m.optLong("skips"); metrics.replays = m.optLong("replays")
                    metrics.watchMs = m.optLong("watchMs"); metrics.recPlays = m.optLong("recPlays"); metrics.discoveryPlays = m.optLong("discoveryPlays")
                }
                paused = o.optBoolean("paused")
            }
        }
    }

    private fun json(): String = synchronized(lock) {
        fun top(m: Map<String, Double>, n: Int) = JSONObject(m.entries.sortedByDescending { kotlin.math.abs(it.value) }.take(n).associate { it.key to it.value })
        fun ttop(m: Map<String, Pair<Double, Long>>, n: Int) = JSONObject().also { o ->
            m.entries.sortedByDescending { it.value.first }.take(n).forEach { (k, v) -> o.put(k, JSONArray().put(v.first).put(v.second)) }
        }
        JSONObject()
            .put("v", 2)
            .put("longCh", top(longCh, 400)).put("longWords", top(longWords, 800)).put("boosts", JSONObject(boosts as Map<*, *>))
            .put("shortCh", ttop(shortCh, 200)).put("shortWords", ttop(shortWords, 400))
            .put("blockedVideos", JSONArray(blockedVideos.toList().takeLast(2000))).put("blockedChannels", JSONArray(blockedChannels.toList()))
            .put("recent", JSONArray().also { a -> recent.forEach { r -> a.put(JSONObject().put("k", r.key).put("u", r.url).put("c", r.channel).put("t", r.title).put("p", r.completion).put("a", r.at)) } })
            .put("metrics", JSONObject().put("impressions", metrics.impressions).put("clicks", metrics.clicks).put("plays", metrics.plays)
                .put("completions", metrics.completions).put("skips", metrics.skips).put("replays", metrics.replays).put("watchMs", metrics.watchMs)
                .put("recPlays", metrics.recPlays).put("discoveryPlays", metrics.discoveryPlays))
            .put("paused", paused)
            .toString()
    }

    private fun saveAsync() { val f = file ?: return; Thread { runCatching { f.writeText(json()) } }.start() }

    // ------------------------------------------------------------------ features

    fun channelKey(i: Item) = (i.authorUrl?.substringAfterLast('/') ?: i.author).lowercase().removeSuffix(" - topic").trim()

    fun tokens(title: String): List<String> = title.lowercase()
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 && it !in stop && !it.all(Char::isDigit) }.distinct()

    private fun shortVal(p: Pair<Double, Long>?, now: Long): Double = p?.let { it.first * exp(-ln(2.0) * (now - it.second) / HALF_LIFE_MS) } ?: 0.0

    private fun addShort(m: HashMap<String, Pair<Double, Long>>, k: String, w: Double, now: Long) {
        m[k] = (shortVal(m[k], now) + w) to now
    }

    /** One learning step on channel + title words, both layers. */
    private fun learn(item: Item, weight: Double, now: Long = System.currentTimeMillis()) {
        if (paused || (item.author.isBlank() && item.title.isBlank())) return
        synchronized(lock) {
            longCh.replaceAll { _, v -> v * 0.995 }; longWords.replaceAll { _, v -> v * 0.995 }
            val ck = channelKey(item)
            val words = tokens(item.title)
            if (ck.isNotBlank()) { longCh[ck] = (longCh[ck] ?: 0.0) + weight; addShort(shortCh, ck, weight, now) }
            words.forEach { w -> longWords[w] = (longWords[w] ?: 0.0) + weight * 0.35; addShort(shortWords, w, weight * 0.5, now) }
        }
        saveAsync()
    }

    // ------------------------------------------------------------------ signals

    /**
     * A video ended (or the viewer moved on): [watchedMs] of real playing time out of [durMs].
     * Returns the weight learnt (for tests).
     */
    fun learnWatch(item: Item, watchedMs: Long, durMs: Long, audioOnly: Boolean = false, fromRecommendation: Boolean = false): Double {
        if (paused || watchedMs < 3_000) return 0.0
        val p = if (durMs > 0) (watchedMs.toDouble() / durMs).coerceIn(0.0, 1.0) else 0.0
        val replay = synchronized(lock) { recent.any { it.key == item.key } }
        var w = when {
            p >= 0.95 -> 3.0
            p >= 0.8 -> 2.2
            p >= 0.5 -> 1.2
            p >= 0.1 -> 0.3
            watchedMs < 45_000 -> -0.8 // opened and left quickly: a skip
            else -> 0.2
        }
        if (replay && w > 0) w *= 1.5
        if (audioOnly) w *= 0.6
        synchronized(lock) {
            metrics.plays++; metrics.watchMs += watchedMs
            if (p >= 0.8) metrics.completions++
            if (w < 0) metrics.skips++
            if (replay) metrics.replays++
            if (fromRecommendation) metrics.recPlays++
            if (fromRecommendation && reasons[item.key] == DISCOVERY) metrics.discoveryPlays++
            recent.removeAll { it.key == item.key }
            recent.addLast(Watched(item.key, item.url, channelKey(item), item.title, p, System.currentTimeMillis()))
            while (recent.size > 60) recent.removeFirst()
        }
        learn(item, w)
        return w
    }

    fun like(item: Item, on: Boolean) = learn(item, if (on) 3.0 else -1.5)
    fun subscribe(item: Item, on: Boolean) {
        if (paused) return
        val ck = (item.url.substringAfterLast('/')).lowercase()
        synchronized(lock) { longCh[ck] = (longCh[ck] ?: 0.0) + if (on) 4.0 else -3.0 }
        saveAsync()
    }
    fun savedForLater(item: Item) = learn(item, 2.0)

    /** Search words are a clear, current need: short-term only. */
    fun search(query: String) {
        if (paused) return
        val now = System.currentTimeMillis()
        synchronized(lock) { tokens(query).forEach { addShort(shortWords, it, 1.5, now) } }
        saveAsync()
    }

    fun notInterested(item: Item) {
        synchronized(lock) { blockedVideos += item.key }
        learn(item, -2.0)
        saveAsync()
    }

    fun blockChannel(item: Item) { synchronized(lock) { blockedChannels += channelKey(item) }; saveAsync() }
    fun unblockChannel(key: String) { synchronized(lock) { blockedChannels -= key }; saveAsync() }

    /** The viewer raises (+) or lowers (−) a topic word by hand. */
    fun boostTopic(word: String, up: Boolean) {
        synchronized(lock) { boosts[word] = ((boosts[word] ?: 0.0) + if (up) 2.0 else -2.0).coerceIn(-6.0, 6.0) }
        saveAsync()
    }

    fun isBlocked(item: Item) = synchronized(lock) { item.key in blockedVideos || channelKey(item) in blockedChannels }

    fun impression(n: Int = 1) { synchronized(lock) { metrics.impressions += n } }
    fun click() { synchronized(lock) { metrics.clicks++ }; saveAsync() }

    fun reset() {
        synchronized(lock) {
            longCh.clear(); longWords.clear(); shortCh.clear(); shortWords.clear(); boosts.clear()
            blockedVideos.clear(); blockedChannels.clear(); recent.clear(); reasons.clear()
            metrics.impressions = 0; metrics.clicks = 0; metrics.plays = 0; metrics.completions = 0; metrics.skips = 0
            metrics.replays = 0; metrics.watchMs = 0; metrics.recPlays = 0; metrics.discoveryPlays = 0
        }
        saveAsync()
    }

    /** Kept for the older call sites (a 30 s look counts like a light watch). */
    fun learn(item: Item, weight: Double) = learn(item, weight, System.currentTimeMillis())

    // ------------------------------------------------------------------ reading the profile

    data class Parts(val channel: Double, val topic: Double, val topWord: String?, val recentChannel: Boolean)

    fun parts(item: Item, now: Long = System.currentTimeMillis()): Parts = synchronized(lock) {
        val ck = channelKey(item)
        val ch = (longCh[ck] ?: 0.0) * 0.6 + shortVal(shortCh[ck], now) * 1.0
        var best: String? = null; var bestV = 0.0; var sum = 0.0
        for (w in tokens(item.title)) {
            val v = (longWords[w] ?: 0.0) * 0.6 + shortVal(shortWords[w], now) * 1.0 + (boosts[w] ?: 0.0)
            sum += v
            if (v > bestV) { bestV = v; best = w }
        }
        Parts(ch, sum, best, shortVal(shortCh[ck], now) > 1.0)
    }

    /** How well [item] matches the viewer (0 = nothing known). */
    fun score(item: Item): Double = parts(item).let { it.channel * 0.6 + it.topic * 0.4 }

    val isEmpty get() = synchronized(lock) { longCh.isEmpty() && longWords.isEmpty() && shortCh.isEmpty() && shortWords.isEmpty() }

    fun recentWatches(n: Int = 10): List<Watched> = synchronized(lock) { recent.toList().takeLast(n).reversed() }

    fun topChannels(n: Int = 8): List<Pair<String, Double>> = synchronized(lock) {
        val now = System.currentTimeMillis()
        (longCh.keys + shortCh.keys).associateWith { (longCh[it] ?: 0.0) * 0.6 + shortVal(shortCh[it], now) }
            .entries.filter { it.value > 0.3 }.sortedByDescending { it.value }.take(n).map { it.key to it.value }
    }

    fun topTopics(n: Int = 10, shortTerm: Boolean = false): List<Pair<String, Double>> = synchronized(lock) {
        val now = System.currentTimeMillis()
        val keys = if (shortTerm) shortWords.keys else (longWords.keys + shortWords.keys + boosts.keys)
        keys.associateWith { if (shortTerm) shortVal(shortWords[it], now) else (longWords[it] ?: 0.0) * 0.6 + shortVal(shortWords[it], now) + (boosts[it] ?: 0.0) }
            .entries.filter { it.value > 0.3 }.sortedByDescending { it.value }.take(n).map { it.key to it.value }
    }

    fun boostOf(word: String) = synchronized(lock) { boosts[word] ?: 0.0 }
    fun blockedChannelList() = synchronized(lock) { blockedChannels.toList() }

    fun reasonFor(key: String): String? = synchronized(lock) { reasons[key] }
    internal fun setReason(key: String, why: String) = synchronized(lock) {
        reasons[key] = why
        while (reasons.size > 3000) reasons.remove(reasons.keys.first())
    }

    const val DISCOVERY = "Khám phá: chủ đề mới bạn có thể thích"
}
