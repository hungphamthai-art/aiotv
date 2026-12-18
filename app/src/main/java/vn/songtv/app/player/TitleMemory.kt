package vn.songtv.app.player

import org.json.JSONObject
import vn.aio.core.model.Item
import vn.aio.core.model.StreamOption
import vn.aio.core.model.StreamTags
import vn.songtv.app.data.Prefs

/**
 * What the viewer chose for one film or one series (all its episodes share it): the source and the
 * kind of file (add-on, quality, HDR, codec, audio, Vietsub, release group), the subtitle language
 * and the audio language. Used to pick the same again when resuming or moving to the next episode;
 * when no source of the new episode matches closely enough, the viewer chooses again.
 */
object TitleMemory {
    data class Choice(
        val url: String = "", val source: String = "", val height: Int = 0, val hdr: String = "", val codec: String = "",
        val audio: String = "", val vietsub: Boolean = false, val group: String = "",
        val subLang: String = "", val audioLang: String = "",
        /** Which subtitle of that language: "emb:<track label>" or "ext:<add-on label>" (the add-on / file it came from). */
        val subSrc: String = "",
    )

    private val epRx = Regex(""":\d+:\d+$""")
    private val groupRx = Regex("""-([A-Za-z0-9]{2,16})(?:\.(?:mkv|mp4|avi|m2ts|ts))?(?=\s|$)""")

    /** The film, or the series an episode belongs to. */
    fun titleKey(item: Item): String = if (epRx.containsMatchIn(item.url)) item.url.replace(epRx, "") else item.key

    fun isVietsub(text: String): Boolean {
        val t = text.lowercase()
        return "vietsub" in t || "viet sub" in t || "viet-sub" in t || "thuyết minh" in t || "thuyet minh" in t || "lồng tiếng" in t || "long tieng" in t
    }

    private fun group(text: String) = text.lineSequence().mapNotNull { groupRx.findAll(it).lastOrNull()?.groupValues?.get(1) }.lastOrNull().orEmpty()

    fun get(item: Item): Choice? = runCatching {
        val raw = Prefs.memo(titleKey(item)) ?: return null
        val o = JSONObject(raw)
        Choice(o.optString("url"), o.optString("source"), o.optInt("height"), o.optString("hdr"), o.optString("codec"),
            o.optString("audio"), o.optBoolean("vietsub"), o.optString("group"), o.optString("subLang"), o.optString("audioLang"), o.optString("subSrc"))
    }.getOrNull()

    private fun put(item: Item, c: Choice) {
        val o = JSONObject()
            .put("url", c.url).put("source", c.source).put("height", c.height).put("hdr", c.hdr).put("codec", c.codec)
            .put("audio", c.audio).put("vietsub", c.vietsub).put("group", c.group).put("subLang", c.subLang).put("audioLang", c.audioLang).put("subSrc", c.subSrc)
        Prefs.setMemo(titleKey(item), o.toString())
    }

    fun saveStream(item: Item, s: StreamOption) {
        val t = StreamTags.parse(s.title)
        val old = get(item) ?: Choice()
        put(item, old.copy(url = s.url, source = s.source, height = t.height, hdr = t.hdr, codec = t.codec, audio = t.audio,
            vietsub = isVietsub(s.title + " " + (s.description ?: "")), group = group(s.title)))
    }

    fun saveSub(item: Item, lang: String, src: String = "") { put(item, (get(item) ?: Choice()).copy(subLang = lang, subSrc = src)) }
    fun subSrc(item: Item?): String? = item?.let { get(it) }?.subSrc?.ifBlank { null }
    fun saveAudio(item: Item, lang: String) { put(item, (get(item) ?: Choice()).copy(audioLang = lang)) }
    fun subLang(item: Item?): String? = item?.let { get(it) }?.subLang?.ifBlank { null }
    fun audioLang(item: Item?): String? = item?.let { get(it) }?.audioLang?.ifBlank { null }

    /** How close [s] is to the remembered choice; -1 = not close (different add-on or quality). */
    fun score(c: Choice, s: StreamOption): Int {
        if (s.url == c.url && c.url.isNotEmpty()) return 100
        val t = StreamTags.parse(s.title)
        if (c.source.isNotEmpty() && s.source != c.source) return -1
        if (c.height > 0 && t.height != c.height) return -1
        if (c.vietsub && !isVietsub(s.title + " " + (s.description ?: ""))) return -1
        var n = 10
        if (t.hdr == c.hdr) n += 4
        if (t.codec == c.codec) n += 2
        if (t.audio == c.audio) n += 2
        if (c.group.isNotEmpty() && group(s.title).equals(c.group, ignoreCase = true)) n += 5
        return n
    }

    /** The remembered kind of file among [list], or null when nothing matches closely enough. */
    fun best(item: Item, list: List<StreamOption>): StreamOption? {
        val c = get(item) ?: return null
        return list.map { it to score(c, it) }.filter { it.second >= 0 }.maxByOrNull { it.second }?.first
    }

    fun hasStream(item: Item) = get(item)?.source?.isNotEmpty() == true
}
