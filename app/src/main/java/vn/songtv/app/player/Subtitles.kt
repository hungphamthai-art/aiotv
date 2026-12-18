package vn.songtv.app.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.aio.core.model.SubtitleRef
import vn.songtv.app.data.Prefs
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** One timed line of a subtitle file. */
data class Cue(val start: Long, val end: Long, val text: String)

/** SRT, WebVTT and ASS/SSA → cues. Tolerant of the usual mistakes found in downloaded files. */
object SubtitleParser {
    private val time = Regex("""(?:(\d{1,2}):)?(\d{1,2}):(\d{2})[,.](\d{1,3})""")
    private val arrow = Regex("""^\s*(\S+)\s*-->\s*(\S+)""")
    private val tags = Regex("""<[^>]+>|\{\\[^}]*\}""")

    fun parse(text: String): List<Cue> {
        val t = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val cues = if (t.contains("[Events]") || t.lineSequence().any { it.startsWith("Dialogue:") }) parseAss(t) else parseSrtVtt(t)
        // YouTube auto-captions carry 10 ms "roll-up" cues; drop them.
        return cues.filter { it.end - it.start >= 50 && it.text.isNotBlank() }.sortedBy { it.start }
    }

    private fun ms(s: String): Long? {
        val m = time.find(s) ?: return null
        val h = m.groupValues[1].toLongOrNull() ?: 0
        val frac = m.groupValues[4].padEnd(3, '0').take(3).toLong()
        return ((h * 60 + m.groupValues[2].toLong()) * 60 + m.groupValues[3].toLong()) * 1000 + frac
    }

    private fun clean(s: String) = s.replace(tags, "").replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").trim()

    private fun parseSrtVtt(t: String): List<Cue> {
        val out = ArrayList<Cue>()
        val lines = t.split('\n')
        var i = 0
        while (i < lines.size) {
            val m = arrow.find(lines[i])
            if (m != null) {
                val s = ms(m.groupValues[1]); val e = ms(m.groupValues[2])
                val body = StringBuilder()
                i++
                while (i < lines.size && lines[i].isNotBlank()) { if (body.isNotEmpty()) body.append('\n'); body.append(clean(lines[i])); i++ }
                if (s != null && e != null) out += Cue(s, e, body.toString().trim())
            } else i++
        }
        return out
    }

    private fun parseAss(t: String): List<Cue> {
        var fields = listOf("Layer", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text")
        var inEvents = false
        val out = ArrayList<Cue>()
        for (line in t.lineSequence()) {
            val l = line.trim()
            if (l.startsWith("[")) { inEvents = l.equals("[Events]", true); continue }
            if (!inEvents) continue
            if (l.startsWith("Format:", true)) fields = l.substringAfter(':').split(',').map { it.trim() }
            else if (l.startsWith("Dialogue:", true)) {
                val parts = l.substringAfter(':').split(',', limit = fields.size)
                val s = ms(parts.getOrNull(fields.indexOf("Start")) ?: continue)
                val e = ms(parts.getOrNull(fields.indexOf("End")) ?: continue)
                val txt = clean((parts.getOrNull(fields.indexOf("Text")) ?: continue).replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " "))
                if (s != null && e != null) out += Cue(s, e, txt)
            }
        }
        return out
    }

    /** UTF-8 (with or without BOM), UTF-16 with BOM, else the legacy code page usual for the language. */
    fun decode(bytes: ByteArray, lang: String): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, Charsets.UTF_16LE).drop(1)
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, Charsets.UTF_16BE).drop(1)
        val utf8 = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        runCatching { return utf8.decode(ByteBuffer.wrap(bytes)).toString() }
        val legacy = when (Lang.code(lang)) {
            "vi" -> "windows-1258"; "ru", "uk", "bg" -> "windows-1251"; "el" -> "windows-1253"; "tr" -> "windows-1254"
            "ar" -> "windows-1256"; "zh" -> "GBK"; "ja" -> "Shift_JIS"; "ko" -> "EUC-KR"; "th" -> "TIS-620"; else -> "windows-1252"
        }
        return String(bytes, runCatching { Charset.forName(legacy) }.getOrDefault(Charsets.ISO_8859_1))
    }

    /** Last cue that covers [pos] (cues are sorted by start). */
    fun at(cues: List<Cue>, pos: Long): String {
        var lo = 0; var hi = cues.size - 1; var hit = -1
        while (lo <= hi) { val mid = (lo + hi) ushr 1; if (cues[mid].start <= pos) { hit = mid; lo = mid + 1 } else hi = mid - 1 }
        if (hit < 0) return ""
        val sb = StringBuilder()
        var i = hit
        // overlapping cues (rare): show all that cover pos, oldest first
        val lines = ArrayList<String>()
        while (i >= 0 && hit - i < 4) { val c = cues[i]; if (pos < c.end) lines.add(0, c.text); i-- }
        // Overlapping auto-captions repeat the previous line: keep each line once.
        return lines.flatMap { it.split('\n') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().takeLast(3).joinToString("\n")
    }
}

/** Language codes and Vietnamese display names ("vie"/"vi" → "Tiếng Việt"). */
object Lang {
    private val three = HashMap<String, String>().apply {
        Locale.getISOLanguages().forEach { two -> runCatching { put(Locale(two).isO3Language, two) } }
        put("fre", "fr"); put("ger", "de"); put("chi", "zh"); put("dut", "nl"); put("gre", "el"); put("per", "fa")
        put("rum", "ro"); put("cze", "cs"); put("slo", "sk"); put("may", "ms"); put("pob", "pt"); put("scc", "sr"); put("hrv", "hr")
    }

    fun code(lang: String?): String {
        val l = (lang ?: "").lowercase().substringBefore('-').substringBefore('_').trim()
        return when {
            l.isBlank() || l == "und" -> "und"
            l.length == 2 -> l
            else -> three[l] ?: l
        }
    }

    fun name(lang: String?): String {
        val c = code(lang)
        if (c == "und") return "Không rõ ngôn ngữ"
        val n = Locale(c).getDisplayLanguage(Locale("vi"))
        return if (n.isBlank() || n == c) c.uppercase() else n.replaceFirstChar { it.uppercase() }
    }
}

/** A subtitle the viewer can pick: off, a track inside the stream, or an external file. */
sealed interface SubChoice {
    val lang: String
    val label: String
    data object Off : SubChoice { override val lang = "off"; override val label = "Tắt phụ đề" }
    data class Embedded(val track: PlayerManager.TrackChoice, override val lang: String) : SubChoice {
        override val label get() = "Trong video • ${track.label}"
    }
    data class External(val ref: SubtitleRef, val index: Int) : SubChoice {
        override val lang get() = ref.lang
        override val label get() = "${ref.label.ifBlank { "Phụ đề ngoài" }} #$index"
    }
}

/**
 * Subtitle engine (Stremio-like). External files are downloaded only when chosen, parsed here and
 * drawn by the app (so they can be shifted in time and styled); embedded tracks are rendered by
 * Media3. The chosen language is remembered and picked automatically next time.
 */
object Subs {
    val choices = MutableStateFlow<List<SubChoice>>(emptyList())
    val selected = MutableStateFlow<SubChoice>(SubChoice.Off)
    val text = MutableStateFlow("")
    val delayMs = MutableStateFlow(0L)
    val loading = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    private var embedded: List<SubChoice.Embedded> = emptyList()
    private var external: List<SubChoice.External> = emptyList()
    private var externalReady = false
    private var tracksReady = false
    private var autoDone = false
    private var cues: List<Cue> = emptyList()
    private var ticker: Job? = null
    private val cache = HashMap<String, List<Cue>>()

    /** New media: forget everything about the previous one. */
    fun reset() {
        embedded = emptyList(); external = emptyList(); externalReady = false; tracksReady = false; autoDone = false
        cues = emptyList(); text.value = ""; delayMs.value = 0; selected.value = SubChoice.Off; message.value = null
        ticker?.cancel(); publish()
    }

    fun setExternal(list: List<SubtitleRef>) {
        val counts = HashMap<String, Int>()
        external = list.map { r -> val c = Lang.code(r.lang); val n = (counts[c] ?: 0) + 1; counts[c] = n; SubChoice.External(r, n) }
        externalReady = true; publish(); maybeAuto()
    }

    fun onTracks(tracks: List<PlayerManager.TrackChoice>, langOf: (PlayerManager.TrackChoice) -> String) {
        embedded = tracks.map { SubChoice.Embedded(it, langOf(it)) }
        tracksReady = true; publish(); maybeAuto()
    }

    private fun publish() {
        val pref = Prefs.subLang.ifBlank { "vi" }
        val all: List<SubChoice> = embedded + external
        // Preferred language first, then Vietnamese, English, then the rest by name.
        choices.value = listOf<SubChoice>(SubChoice.Off) + all.sortedWith(compareBy<SubChoice>(
            { if (Lang.code(it.lang) == Lang.code(pref)) 0 else if (Lang.code(it.lang) == "vi") 1 else if (Lang.code(it.lang) == "en") 2 else 3 },
            { Lang.name(it.lang) }, { if (it is SubChoice.Embedded) 0 else 1 },
        ))
    }

    private fun maybeAuto() {
        if (autoDone || !externalReady || !tracksReady) return
        autoDone = true
        val pref = TitleMemory.subLang(PlayerManager.current.value) ?: Prefs.subLang
        if (pref == "off") { select(SubChoice.Off, remember = false); return }
        val want = Lang.code(pref.ifBlank { "vi" })
        // The same subtitle as last time for this film / series (same add-on or same embedded track),
        // then any of that language.
        val src = TitleMemory.subSrc(PlayerManager.current.value)
        val same = embedded.filter { Lang.code(it.lang) == want } + external.filter { Lang.code(it.lang) == want }
        val pick = same.firstOrNull { srcKey(it) == src }
            ?: src?.let { s -> if (s.startsWith("ext:")) same.firstOrNull { it is SubChoice.External } else same.firstOrNull { it is SubChoice.Embedded } }
            ?: same.firstOrNull()
        if (pick != null) select(pick, remember = false)
        else if (embedded.isNotEmpty() || external.isNotEmpty()) message.value = "Không có phụ đề ${Lang.name(want)}. Bấm Menu → Phụ đề để chọn ngôn ngữ khác."
    }

    /** Identifies which subtitle this is, independent of the episode (add-on name / track label). */
    fun srcKey(c: SubChoice): String = when (c) {
        SubChoice.Off -> ""
        is SubChoice.Embedded -> "emb:" + c.track.label
        is SubChoice.External -> "ext:" + c.ref.label
    }

    /** Picks a subtitle; [remember] stores its language as the default for the next videos. */
    fun select(c: SubChoice, remember: Boolean = true) {
        selected.value = c
        if (remember) {
            val code = if (c is SubChoice.Off) "off" else Lang.code(c.lang)
            Prefs.subLang = code
            PlayerManager.current.value?.let { TitleMemory.saveSub(it, code, srcKey(c)) }
        }
        text.value = ""; ticker?.cancel(); cues = emptyList()
        when (c) {
            SubChoice.Off -> PlayerManager.selectTrack(androidx.media3.common.C.TRACK_TYPE_TEXT, null)
            is SubChoice.Embedded -> PlayerManager.selectTrack(androidx.media3.common.C.TRACK_TYPE_TEXT, c.track)
            is SubChoice.External -> {
                PlayerManager.selectTrack(androidx.media3.common.C.TRACK_TYPE_TEXT, null)
                load(c)
            }
        }
    }

    private fun load(c: SubChoice.External) {
        val scope = PlayerManager.scope
        loading.value = true
        scope.launch {
            val list = cache[c.ref.url] ?: runCatching {
                withContext(Dispatchers.IO) {
                    vn.songtv.app.net.Net.client.newCall(okhttp3.Request.Builder().url(c.ref.url).build()).execute().use { r ->
                        if (!r.isSuccessful) error("HTTP ${r.code}")
                        var bytes = r.body.bytes()
                        if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) bytes = java.util.zip.GZIPInputStream(bytes.inputStream()).readBytes()
                        SubtitleParser.parse(SubtitleParser.decode(bytes, c.ref.lang))
                    }
                }
            }.getOrNull()
            loading.value = false
            if (selected.value != c) return@launch
            if (list.isNullOrEmpty()) { message.value = "Không đọc được phụ đề này, thử bản khác."; return@launch }
            cache[c.ref.url] = list
            cues = list
            startTicker(scope)
        }
    }

    private fun startTicker(scope: CoroutineScope) {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                if (PlayerManager.isReady) {
                    // Positive delay = subtitles later.
                    text.value = SubtitleParser.at(cues, PlayerManager.exo.currentPosition - delayMs.value)
                }
                delay(80)
            }
        }
    }

    fun shift(byMs: Long) { delayMs.value += byMs }
}
