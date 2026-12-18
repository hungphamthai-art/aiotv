package vn.aio.provider.stremio

import org.json.JSONArray
import org.json.JSONObject
import vn.aio.core.model.StreamOption
import vn.aio.core.model.SubtitleRef

/** Stremio add-on protocol v3: manifest, catalogs, streams. */
data class CatalogDef(val type: String, val id: String, val name: String, val requiredExtra: Boolean)

data class Manifest(
    val id: String, val name: String, val version: String, val description: String?,
    val types: List<String>, val catalogs: List<CatalogDef>,
    /** resource name → (types or null = all, idPrefixes or null = all) */
    val resources: Map<String, Pair<List<String>?, List<String>?>>,
    val raw: String,
) {
    fun supports(resource: String, type: String, id: String): Boolean {
        val r = resources[resource] ?: return false
        val types = r.first ?: this.types
        if (type !in types) return false
        val prefixes = r.second ?: return true
        return prefixes.any { id.startsWith(it) }
    }
}

data class Addon(val transportUrl: String, val manifest: Manifest) {
    /** "https://host/x/manifest.json" → "https://host/x" */
    val base: String get() = baseOf(transportUrl)

    companion object {
        fun baseOf(url: String) = normalize(url).removeSuffix("/manifest.json").trimEnd('/')
        fun normalize(url: String) = url.trim().replaceFirst(Regex("^stremio://", RegexOption.IGNORE_CASE), "https://")
    }
}

object Protocol {
    private fun strings(a: JSONArray?) = if (a == null) null else List(a.length()) { a.optString(it) }.filter { it.isNotBlank() }

    fun parseManifest(json: String): Manifest {
        val o = JSONObject(json)
        val globalPrefixes = strings(o.optJSONArray("idPrefixes"))
        val res = LinkedHashMap<String, Pair<List<String>?, List<String>?>>()
        o.optJSONArray("resources")?.let { a ->
            for (i in 0 until a.length()) {
                when (val r = a.get(i)) {
                    is String -> res[r] = null to globalPrefixes
                    is JSONObject -> res[r.optString("name")] = strings(r.optJSONArray("types")) to (strings(r.optJSONArray("idPrefixes")) ?: globalPrefixes)
                }
            }
        }
        val cats = o.optJSONArray("catalogs")?.let { a ->
            List(a.length()) { a.getJSONObject(it) }.map { c ->
                val extras = c.optJSONArray("extra")
                val required = (extras != null && (0 until extras.length()).any { extras.optJSONObject(it)?.optBoolean("isRequired") == true }) ||
                    (c.optJSONArray("extraRequired")?.length() ?: 0) > 0
                CatalogDef(c.optString("type"), c.optString("id"), c.optString("name").ifBlank { c.optString("id") }, required)
            }
        } ?: emptyList()
        return Manifest(
            id = o.optString("id"), name = o.optString("name").ifBlank { o.optString("id") }, version = o.optString("version"),
            description = o.optString("description").ifBlank { null },
            types = strings(o.optJSONArray("types")) ?: emptyList(), catalogs = cats, resources = res, raw = json,
        )
    }

    /**
     * Stremio "libraryItem" documents → (item, progress). Movies: "cinemeta:movie:tt…"; series:
     * the episode last watched ("cinemeta:series:tt…:s:e"). Removed/temporary entries are skipped.
     */
    fun parseLibrary(a: JSONArray): List<Pair<vn.aio.core.model.Item, vn.aio.core.model.Progress>> =
        List(a.length()) { a.optJSONObject(it) }.mapNotNull { o ->
            if (o == null) return@mapNotNull null
            // "temp" = watched but never added to the Stremio library: exactly Stremio's own
            // "Continue watching" items, so they are kept. Only removed library items are skipped.
            if (o.optBoolean("removed") && !o.optBoolean("temp")) return@mapNotNull null
            val id = o.optString("_id"); val type = o.optString("type")
            if (!id.startsWith("tt") || (type != "movie" && type != "series")) return@mapNotNull null
            val st = o.optJSONObject("state") ?: return@mapNotNull null
            val at = runCatching { java.time.Instant.parse(st.optString("lastWatched")).toEpochMilli() }.getOrNull() ?: return@mapNotNull null
            val pos = st.optLong("timeOffset", 0); val dur = st.optLong("duration", 0)
            val video = st.optString("video_id")
            val name = o.optString("name")
            val item = if (type == "series" && video.count { it == ':' } == 2) {
                val (_, s, e) = video.split(":")
                vn.aio.core.model.Item("cinemeta:series:$video", "$name · S$s:E$e", thumb = o.optString("poster").ifBlank { null }, kind = vn.aio.core.model.Kind.SERIES)
            } else vn.aio.core.model.Item("cinemeta:$type:$id", name, thumb = o.optString("poster").ifBlank { null },
                kind = if (type == "series") vn.aio.core.model.Kind.SERIES else vn.aio.core.model.Kind.MOVIE)
            item to vn.aio.core.model.Progress(pos, if (dur > 0) dur else 1, at)
        }

    /** {"subtitles":[{"id","url","lang"}]} → refs; label keeps the add-on name for the picker. */
    fun parseSubtitles(json: String, addonName: String): List<SubtitleRef> {
        val a = JSONObject(json).optJSONArray("subtitles") ?: return emptyList()
        return List(a.length()) { a.getJSONObject(it) }.mapNotNull { s ->
            val url = s.optString("url").takeIf { it.startsWith("http") } ?: return@mapNotNull null
            SubtitleRef(url, s.optString("lang").ifBlank { "und" }, addonName)
        }
    }

    /** Streams → options. Only direct HTTP(S) URLs are playable here; the rest are listed with the reason. */
    fun parseStreams(json: String, addonName: String): List<StreamOption> {
        val a = JSONObject(json).optJSONArray("streams") ?: return emptyList()
        return List(a.length()) { a.getJSONObject(it) }.mapNotNull { s ->
            val name = s.optString("name").ifBlank { addonName }
            val title = listOf(name, s.optString("title").ifBlank { s.optString("description") })
                .filter { it.isNotBlank() }.joinToString("\n")
            val headers = s.optJSONObject("behaviorHints")?.optJSONObject("proxyHeaders")?.optJSONObject("request")?.let { h ->
                h.keys().asSequence().associateWith { h.optString(it) }
            } ?: emptyMap()
            val subs = s.optJSONArray("subtitles")?.let { sa ->
                List(sa.length()) { sa.getJSONObject(it) }.mapNotNull { x ->
                    x.optString("url").takeIf { it.startsWith("http") }?.let { SubtitleRef(it, x.optString("lang"), x.optString("lang")) }
                }
            } ?: emptyList()
            val url = s.optString("url")
            when {
                url.startsWith("http://") || url.startsWith("https://") ->
                    StreamOption(url, title, source = addonName, headers = headers, subtitles = subs)
                s.optString("ytId").isNotBlank() ->
                    StreamOption("https://www.youtube.com/watch?v=${s.optString("ytId")}", title, source = addonName)
                s.optString("infoHash").isNotBlank() ->
                    StreamOption("magnet:?xt=urn:btih:${s.optString("infoHash")}", title, source = addonName,
                        unsupported = "Nguồn torrent: AIO TV chưa phát torrent. Dùng add-on có link trực tiếp (ví dụ qua dịch vụ debrid).")
                s.optString("externalUrl").isNotBlank() ->
                    StreamOption(s.optString("externalUrl"), title, source = addonName, unsupported = "Liên kết ngoài, phải mở bằng ứng dụng khác.")
                else -> null
            }
        }
    }
}
