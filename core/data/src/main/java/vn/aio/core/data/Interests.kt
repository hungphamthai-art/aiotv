package vn.aio.core.data

import org.json.JSONObject
import vn.aio.core.model.Item
import java.io.File

/**
 * What the viewer is into, learnt while they watch on this TV: every video watched for a while
 * adds weight to its channel and to the words of its title (longer watching, more weight; a like
 * counts more). Old interests fade a little with every new one, so recommendations follow what the
 * viewer watches now. Used to rank suggestions; stored only on this TV.
 */
object Interests {
    private var file: File? = null
    private val channels = HashMap<String, Double>()
    private val words = HashMap<String, Double>()
    private val lock = Any()

    private val stop = setOf(
        "the", "and", "for", "with", "from", "this", "that", "you", "your", "official", "video", "music", "full", "new", "part",
        "của", "và", "các", "những", "cho", "với", "trong", "này", "khi", "một", "không", "được", "là", "có", "người", "mới",
        "tập", "phần", "ft", "feat", "mv", "lyrics", "lyric", "hd", "4k", "live", "shorts", "short",
    )

    fun init(dir: File) {
        file = File(dir, "interests.json")
        runCatching {
            val f = file ?: return
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            synchronized(lock) {
                o.optJSONObject("channels")?.let { c -> c.keys().forEach { k -> channels[k] = c.getDouble(k) } }
                o.optJSONObject("words")?.let { w -> w.keys().forEach { k -> words[k] = w.getDouble(k) } }
            }
        }
    }

    private fun save() = runCatching {
        val o = JSONObject()
        synchronized(lock) {
            o.put("channels", JSONObject(channels.entries.sortedByDescending { it.value }.take(300).associate { it.key to it.value }))
            o.put("words", JSONObject(words.entries.sortedByDescending { it.value }.take(600).associate { it.key to it.value }))
        }
        file?.writeText(o.toString())
    }

    fun channelKey(i: Item) = (i.authorUrl?.substringAfterLast('/') ?: i.author).lowercase().removeSuffix(" - topic").trim()

    fun tokens(title: String): List<String> = title.lowercase()
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 && it !in stop && !it.all(Char::isDigit) }.distinct()

    /** The viewer watched [item] (weight ~1 for 30 s, more for long watches and likes). */
    fun learn(item: Item, weight: Double) {
        if (item.author.isBlank() && item.title.isBlank()) return
        synchronized(lock) {
            // fade older interests a little
            channels.replaceAll { _, v -> v * 0.985 }; words.replaceAll { _, v -> v * 0.985 }
            val ck = channelKey(item)
            if (ck.isNotBlank()) channels[ck] = (channels[ck] ?: 0.0) + weight
            tokens(item.title).forEach { w -> words[w] = (words[w] ?: 0.0) + weight * 0.35 }
        }
        Thread { save() }.start()
    }

    /** How well [item] matches what the viewer has been watching (0 = nothing known). */
    fun score(item: Item): Double = synchronized(lock) {
        if (channels.isEmpty() && words.isEmpty()) return 0.0
        val c = channels[channelKey(item)] ?: 0.0
        val w = tokens(item.title).sumOf { words[it] ?: 0.0 }
        c * 0.6 + w * 0.4
    }

    val isEmpty get() = synchronized(lock) { channels.isEmpty() && words.isEmpty() }
}
