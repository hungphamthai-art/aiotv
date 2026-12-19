package vn.songtv.app.music

import android.content.Context
import android.util.Log
import coil3.request.allowHardware
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vn.aio.core.model.Item
import vn.songtv.app.data.Prefs
import vn.songtv.app.player.MusicTheme
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

enum class Mood(val vi: String) {
    CHILL("Thư giãn"), SAD("Buồn"), ROMANTIC("Lãng mạn"), ENERGETIC("Sôi động"), DREAMY("Mơ màng"),
    MELANCHOLIC("Sâu lắng"), PEACEFUL("Bình yên"), DARK("Tối"), HAPPY("Vui tươi"), NOSTALGIC("Hoài niệm"),
}

enum class Genre(val vi: String) {
    LOFI("Lo-fi"), BALLAD("Ballad"), JAZZ("Jazz"), RNB("R&B / Soul"), EDM("EDM"), ACOUSTIC("Acoustic"), HIPHOP("Hip-hop"),
    CLASSICAL("Cổ điển"), ROCK("Rock"), CITYPOP("City pop / Retro"), AMBIENT("Ambient / Nhạc phim"), POP("Pop"),
}

/**
 * What the artwork shows, from Google's on-device image labeller (bundled model: no network,
 * no account, nothing leaves the TV). Labels with their confidence, plus the artwork's colours.
 */
object ArtworkAnalyzer {
    private val cache = object : LinkedHashMap<String, List<Pair<String, Float>>>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, List<Pair<String, Float>>>?) = size > 120
    }

    suspend fun labels(ctx: Context, url: String?): List<Pair<String, Float>> {
        if (url.isNullOrBlank() || android.os.Build.FINGERPRINT == "robolectric") return emptyList()
        synchronized(cache) { cache[url] }?.let { return it }
        val out = withContext(Dispatchers.Default) {
            runCatching {
                val req = coil3.request.ImageRequest.Builder(ctx).data(url).size(256).allowHardware(false).build()
                val res = coil3.SingletonImageLoader.get(ctx).execute(req) as? coil3.request.SuccessResult ?: return@runCatching emptyList()
                val bmp = (res.image as coil3.BitmapImage).bitmap
                val labeler = com.google.mlkit.vision.label.ImageLabeling.getClient(
                    com.google.mlkit.vision.label.defaults.ImageLabelerOptions.Builder().setConfidenceThreshold(0.55f).build())
                val img = com.google.mlkit.vision.common.InputImage.fromBitmap(bmp, 0)
                suspendCoroutine { c ->
                    labeler.process(img)
                        .addOnSuccessListener { l -> c.resume(l.map { it.text.lowercase() to it.confidence }) }
                        .addOnFailureListener { c.resume(emptyList()) }
                }.also { labeler.close() }
            }.getOrElse { Log.w("Artwork", "labelling failed", it); emptyList() }
        }
        synchronized(cache) { cache[url] = out }
        return out
    }
}

/**
 * Picks the mood, genre, scene and type style of a song from what is really known about it:
 * its title / artist / album words, the artwork (labels + colours), and the tempo measured from
 * the audio (0 = not measured yet). The viewer can correct the mood per song; that wins.
 */
object MusicMood {
    data class Reading(
        val mood: Mood, val genre: Genre?, val sceneId: String,
        /** Why: shown in the "Album Story" panel so the choice is never a mystery. */
        val why: List<String>,
        val corrected: Boolean,
    )

    private val genreWords = mapOf(
        Genre.LOFI to listOf("lofi", "lo-fi", "lo fi", "chill", "chillhop", "study", "beats to"),
        Genre.JAZZ to listOf("jazz", "swing", "bossa", "blues", "saxophone", "sax"),
        Genre.EDM to listOf("edm", "remix", "house", "techno", "trance", "dubstep", "bass boosted", "nightcore", "vinahouse", "dj ", "club", "rave"),
        Genre.HIPHOP to listOf("rap", "hip hop", "hiphop", "hip-hop", "trap", "drill", "freestyle", "diss"),
        Genre.ACOUSTIC to listOf("acoustic", "unplugged", "guitar", "mộc", "cover acoustic"),
        Genre.CLASSICAL to listOf("piano", "classical", "symphony", "sonata", "concerto", "orchestra", "mozart", "beethoven", "chopin", "bach", "nocturne"),
        Genre.BALLAD to listOf("ballad", "bolero", "trữ tình", "love song"),
        Genre.RNB to listOf("r&b", "rnb", "soul", "neo soul", "neo-soul", "motown"),
        Genre.ROCK to listOf("rock", "metal", "punk", "grunge", "hardcore", "metalcore"),
        Genre.CITYPOP to listOf("city pop", "citypop", "synthwave", "retrowave", "vaporwave", "outrun", "シティポップ", "anime"),
        Genre.AMBIENT to listOf("ambient", "soundtrack", "ost", "nhạc phim", "cinematic", "epic music", "fantasy", "meditation", "thiền"),
        Genre.POP to listOf("kpop", "k-pop", "j-pop", "jpop", "vpop", "v-pop", "dance", "pop", "idol"),
    )
    /** Scenes that suit each genre, best first. */
    private val genreScenes = mapOf(
        Genre.POP to listOf("stage", "neon", "fluid", "tunnel"),
        Genre.BALLAD to listOf("rain", "cozy", "sunset", "fireplace", "clouds", "blossom"),
        Genre.JAZZ to listOf("smoke", "lounge", "neon"), Genre.RNB to listOf("smoke", "lounge", "neon", "cozy"),
        Genre.HIPHOP to listOf("neon", "tunnel", "smoke"), Genre.EDM to listOf("tunnel", "stage", "fluid", "nebula"),
        Genre.LOFI to listOf("cozy", "rain", "snow", "fireplace", "japan"), Genre.ACOUSTIC to listOf("sunset", "mist", "fireflies", "fireplace", "blossom"),
        Genre.CLASSICAL to listOf("hall", "cinema", "galaxy", "mist"), Genre.ROCK to listOf("stage", "smoke", "neon"),
        Genre.CITYPOP to listOf("highway", "japan", "neon"), Genre.AMBIENT to listOf("nebula", "aurora", "mist", "galaxy", "underwater"),
    )
    private val moodWords = mapOf(
        Mood.SAD to listOf("sad", "buồn", "khóc", "cry", "tears", "nước mắt", "chia tay", "goodbye", "lonely", "cô đơn", "tổn thương", "hurt", "broken", "đau"),
        Mood.ROMANTIC to listOf("love", "yêu", "thương", "romantic", "kiss", "honey", "darling", "valentine", "người ấy", "em ơi", "anh ơi"),
        Mood.ENERGETIC to listOf("party", "dance", "quẩy", "remix", "energy", "workout", "gym", "fire", "bùng", "hype"),
        Mood.CHILL to listOf("chill", "lofi", "relax", "thư giãn", "calm", "cafe", "coffee", "sleep", "ngủ", "study"),
        Mood.DREAMY to listOf("dream", "mơ", "sky", "trời", "star", "sao", "moon", "trăng", "cloud", "mây", "galaxy"),
        Mood.MELANCHOLIC to listOf("rain", "mưa", "memory", "kỷ niệm", "nhớ", "miss", "mùa thu", "autumn", "cũ", "xa"),
        Mood.PEACEFUL to listOf("peace", "bình yên", "nature", "ocean", "biển", "sea", "forest", "rừng", "piano", "morning", "sáng"),
        Mood.DARK to listOf("dark", "night", "đêm", "shadow", "ghost", "evil", "devil", "black", "villain"),
        Mood.HAPPY to listOf("happy", "vui", "sunshine", "nắng", "smile", "cười", "summer", "hè", "tết", "xuân", "spring"),
        Mood.NOSTALGIC to listOf("90s", "80s", "retro", "vintage", "xưa", "ngày xưa", "classic", "tuổi thơ", "old"),
    )
    /** Artwork labels (ML Kit vocabulary) → scenes they suggest. */
    private val labelScenes = mapOf(
        "sky" to listOf("clouds", "galaxy"), "cloud" to listOf("clouds"), "sea" to listOf("ocean", "sunset"),
        "ocean" to listOf("ocean"), "beach" to listOf("sunset", "ocean"), "lake" to listOf("ocean", "mist"),
        "water" to listOf("ocean", "rain"), "sunset" to listOf("sunset"), "city" to listOf("neon", "rain"),
        "skyscraper" to listOf("neon"), "building" to listOf("neon", "rain"), "night" to listOf("neon", "galaxy"),
        "car" to listOf("neon", "rain"), "road" to listOf("rain", "neon"), "mountain" to listOf("mist", "aurora"),
        "forest" to listOf("fireflies", "mist"), "tree" to listOf("mist", "fireflies"), "plant" to listOf("fireflies", "blossom"),
        "flower" to listOf("blossom"), "petal" to listOf("blossom"), "garden" to listOf("blossom"),
        "fire" to listOf("fireplace"), "candle" to listOf("fireplace", "lounge"), "snow" to listOf("snow"),
        "star" to listOf("galaxy"), "space" to listOf("nebula", "galaxy"), "moon" to listOf("ocean", "japan"),
        "cartoon" to listOf("clouds", "japan"), "comics" to listOf("clouds", "japan"), "anime" to listOf("japan", "clouds"),
        "musical instrument" to listOf("lounge"), "guitar" to listOf("lounge", "cozy"), "piano" to listOf("lounge", "cinema"),
        "person" to listOf("lounge", "cinema"), "smile" to listOf("lounge", "sunset"), "hair" to listOf("lounge"),
        "room" to listOf("cozy"), "bedroom" to listOf("cozy"), "lamp" to listOf("cozy", "lounge"),
    )
    private val chillScenes = listOf("rain", "lounge", "cozy", "fireplace", "mist", "snow")

    private val wordRe = HashMap<String, Regex>()
    /** Whole-word matches only ("ost" must not match "lost", "rock" not "rockstar"). */
    private fun has(text: String, words: List<String>) = words.count { w ->
        synchronized(wordRe) { wordRe.getOrPut(w) { Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(w.trim()) + "(?![\\p{L}\\p{N}])") } }.containsMatchIn(text)
    }

    fun genreOf(item: Item): Genre? {
        val t = " " + (item.title + " " + item.author + " " + item.genres.orEmpty()).lowercase() + " "
        return genreWords.maxByOrNull { has(t, it.value) }?.takeIf { has(t, it.value) > 0 }?.key
    }

    fun read(item: Item, labels: List<Pair<String, Float>>, bpm: Float): Reading {
        val t = (item.title + " " + item.author + " " + item.genres.orEmpty() + " " + item.description.orEmpty().take(200)).lowercase()
        val why = ArrayList<String>()
        val score = HashMap<Mood, Float>()
        val sceneVotes = HashMap<String, Float>()
        fun add(m: Mood, v: Float) { score[m] = (score[m] ?: 0f) + v }
        moodWords.forEach { (m, w) -> val n = has(t, w); if (n > 0) { add(m, 1.4f * n); why += "lời/tên: ${m.vi}" } }
        val genre = genreOf(item)
        when (genre) {
            Genre.LOFI -> add(Mood.CHILL, 2f); Genre.JAZZ -> { add(Mood.NOSTALGIC, 1.2f); add(Mood.CHILL, 1f) }
            Genre.EDM -> add(Mood.ENERGETIC, 2f); Genre.HIPHOP -> { add(Mood.ENERGETIC, 1f); add(Mood.DARK, 0.8f) }
            Genre.ACOUSTIC -> add(Mood.PEACEFUL, 1.5f); Genre.CLASSICAL -> { add(Mood.PEACEFUL, 1.2f); add(Mood.DREAMY, 0.8f) }
            Genre.BALLAD -> { add(Mood.MELANCHOLIC, 1f); add(Mood.ROMANTIC, 0.8f) }
            Genre.RNB -> { add(Mood.ROMANTIC, 1.2f); add(Mood.CHILL, 0.8f) }
            Genre.ROCK -> { add(Mood.ENERGETIC, 1.5f); add(Mood.DARK, 0.6f) }
            Genre.CITYPOP -> { add(Mood.NOSTALGIC, 1.5f); add(Mood.HAPPY, 0.6f) }
            Genre.AMBIENT -> { add(Mood.DREAMY, 1.4f); add(Mood.PEACEFUL, 0.8f) }
            Genre.POP -> { add(Mood.HAPPY, 1.2f); add(Mood.ENERGETIC, 0.8f) }
            else -> {}
        }
        if (genre != null) why += "thể loại: ${genre.vi}"
        if (bpm > 0f) {
            when {
                bpm >= 124 -> add(Mood.ENERGETIC, 1.5f)
                bpm <= 82 -> { add(Mood.CHILL, 0.8f); add(Mood.MELANCHOLIC, 0.6f) }
                else -> {}
            }
            why += "nhịp đo được: ${bpm.toInt()} BPM"
        }
        // Artwork colours: dark & desaturated → dark/melancholic, warm → romantic/happy, blue → peaceful/sad, vivid purple/pink → energetic/dreamy.
        val pal = MusicTheme.current.value
        val hsv = FloatArray(3); android.graphics.Color.colorToHSV(pal.accent.toArgb(), hsv)
        val baseHsv = FloatArray(3); android.graphics.Color.colorToHSV(pal.base.toArgb(), baseHsv)
        val hue = hsv[0]; val sat = hsv[1]
        when {
            baseHsv[2] < 0.12f && sat < 0.35f -> { add(Mood.DARK, 0.8f); add(Mood.MELANCHOLIC, 0.5f) }
            hue < 50 || hue > 330 -> { add(Mood.ROMANTIC, 0.6f); add(Mood.HAPPY, 0.4f) }
            hue in 180f..250f -> { add(Mood.PEACEFUL, 0.6f); add(Mood.SAD, 0.3f) }
            hue in 250f..330f && sat > 0.5f -> { add(Mood.ENERGETIC, 0.5f); add(Mood.DREAMY, 0.5f) }
            hue in 70f..170f -> add(Mood.PEACEFUL, 0.6f)
        }
        why += "màu bìa"
        labels.forEach { (l, c) -> labelScenes.entries.filter { l.contains(it.key) }.forEach { e -> e.value.forEachIndexed { i, s -> sceneVotes[s] = (sceneVotes[s] ?: 0f) + c * (if (i == 0) 2f else 1.2f) } } }
        if (labels.isNotEmpty()) why += "ảnh bìa có: " + labels.take(4).joinToString(", ") { it.first }

        genre?.let { g -> genreScenes[g]?.forEachIndexed { i, id -> sceneVotes[id] = (sceneVotes[id] ?: 0f) + 2.6f - i * 0.3f } }
        // The artwork's own colour: blue → water, red → warm fire/stage, purple → cosmos,
        // gold → sunset/hall, near-grey → monochrome cinema.
        val colourScenes = when {
            sat < 0.15f -> listOf("cinema", "mist")
            hue in 180f..250f -> listOf("ocean", "underwater", "rain")
            hue in 250f..320f -> listOf("nebula", "galaxy", "tunnel")
            hue < 20f || hue > 340f -> listOf("fireplace", "stage", "smoke")
            hue in 20f..65f -> listOf("sunset", "hall", "lounge")
            hue in 65f..170f -> listOf("mist", "fireflies", "aurora")
            else -> emptyList()
        }
        colourScenes.forEachIndexed { i, id -> sceneVotes[id] = (sceneVotes[id] ?: 0f) + 1.0f - i * 0.2f }

        val auto = score.maxByOrNull { it.value }?.key ?: Mood.CHILL
        val fixed = override(item)
        val mood = fixed ?: auto
        return Reading(mood, genre, pickScene(item, mood, sceneVotes), why.distinct(), fixed != null)
    }

    private fun pickScene(item: Item, mood: Mood, votes: Map<String, Float>): String {
        val mode = Prefs.sceneMode
        val seed = (item.key.hashCode() and 0x7fffffff)
        if (Prefs.chillMode) return chillScenes[seed % chillScenes.size]
        if (mode == "random") {
            val pool = Prefs.sceneFavs.filter { Scenes.byId(it) != null || it == Scenes.ARTWORK }.ifEmpty { Scenes.ALL.map { it.id } }
            return pool[seed % pool.size]
        }
        if (mode != "auto") return mode
        val ranked = Scenes.ALL.filter { it.id != "oled" }.map { s ->
            s.id to ((if (mood in s.moods) 2f else 0f) + (votes[s.id] ?: 0f) + (if (s.id in Prefs.sceneFavs) 0.6f else 0f))
        }.sortedByDescending { it.second }
        // A little variety between songs of the same mood, never a scene unrelated to it.
        val top = ranked.take(3).filter { it.second >= ranked.first().second - 0.8f }
        return top[seed % top.size].first
    }

    fun override(item: Item): Mood? = Prefs.moodOverrides[item.key]?.let { n -> Mood.entries.firstOrNull { it.name == n } }
    fun setOverride(item: Item, mood: Mood?) {
        val m = Prefs.moodOverrides.toMutableMap()
        if (mood == null) m.remove(item.key) else m[item.key] = mood.name
        Prefs.moodOverrides = m
    }

    fun color(c: Color) = floatArrayOf(c.red, c.green, c.blue)
}
