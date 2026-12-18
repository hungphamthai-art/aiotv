package vn.aio.core.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import vn.aio.core.model.Item
import vn.aio.core.model.Progress
import vn.aio.core.storage.JsonFileStore
import vn.aio.core.storage.Migration
import vn.aio.core.storage.Migrator
import java.io.File

/**
 * The user's local library: history, likes, watchlist ("Danh sách của tôi"), saved playlists,
 * followed channels, searches and watch progress. Stored only on the device, in
 * `files/library/` (same folder and file names as Sóng 1.0.0, so upgrades keep everything).
 *
 * Schema versions:
 *  - v1: Sóng 1.0.0 – AIO TV 1.2.0 (no schema file).
 *  - v2: adds watchlist.json; movies/series saved in favourites in 1.2.0 move to the watchlist;
 *        duplicate entries (same video via music and normal links) are removed.
 */
object Library {
    const val SCHEMA_VERSION = 2

    private lateinit var store: JsonFileStore

    val history = MutableStateFlow<List<Item>>(emptyList())
    /** "Đã thích": liked videos and songs. */
    val favorites = MutableStateFlow<List<Item>>(emptyList())
    /** "Danh sách của tôi": things to watch later (movies, series, videos). */
    val watchlist = MutableStateFlow<List<Item>>(emptyList())
    val playlists = MutableStateFlow<List<Item>>(emptyList())
    val channels = MutableStateFlow<List<Item>>(emptyList())
    val searches = MutableStateFlow<List<String>>(emptyList())
    val progress = MutableStateFlow<Map<String, Progress>>(emptyMap())
    /**
     * Watch history of the Google account (YouTube + YouTube Music), imported from Google Takeout,
     * newest first; [Item.count] = times watched. YouTube recommendations use this, not what was
     * played inside the app.
     */
    val googleHistory = MutableStateFlow<List<Item>>(emptyList())
    /** Songs saved in the account's YouTube Music library (from the same Takeout export). */
    val googleMusicLibrary = MutableStateFlow<List<Item>>(emptyList())
    /** Personal ratings of titles: +1 = Thích, -1 = Không thích (key → rating). Used by suggestions. */
    val ratings = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Result of the last migration (shown in Diagnostics). */
    @Volatile var migration: Migrator.Result? = null; private set

    /** Completes once the library has been read from disk. */
    val ready = CompletableDeferred<Unit>()
    private val lock = Any()
    @Volatile private var loaded = false

    /** [dir] is `filesDir/library`. Reads happen on a background thread. */
    fun init(dir: File, background: Boolean = true) {
        store = JsonFileStore(dir)
        if (background) Thread({ Interests.init(dir); ensureLoaded() }, "library-load").start() else { Interests.init(dir); ensureLoaded() }
    }

    internal val migrations = listOf(
        Migration(1, "watchlist + bỏ trùng lặp") { s ->
            fun items(name: String) = s.read(name) { parseItems(it) } ?: emptyList()
            fun put(name: String, l: List<Item>) = s.write(name, itemsJson(l))
            if (s.exists("history.json")) put("history.json", items("history.json").distinctBy { it.key })
            val fav = items("favorites.json").distinctBy { it.key }
            val titles = fav.filter { it.isTitle }
            if (s.exists("favorites.json")) put("favorites.json", fav.filterNot { it.isTitle })
            val wl = (titles + items("watchlist.json")).distinctBy { it.key }
            put("watchlist.json", wl)
            if (s.exists("playlists.json")) put("playlists.json", items("playlists.json").distinctBy { it.url })
            if (s.exists("channels.json")) put("channels.json", items("channels.json").distinctBy { it.url })
        },
    )

    /** Loads once. Every write calls this first, so a write can never replace data not yet read. */
    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            migration = Migrator(store, SCHEMA_VERSION, migrations).migrate()
            history.value = load("history")
            favorites.value = load("favorites")
            watchlist.value = load("watchlist")
            playlists.value = load("playlists")
            channels.value = load("channels")
            googleHistory.value = load("google_history")
            googleMusicLibrary.value = load("google_music_library")
            ratings.value = store.read("ratings.json") { t -> val o = JSONObject(t); o.keys().asSequence().associateWith { o.getInt(it) } } ?: emptyMap()
            searches.value = store.read("searches.json") { t ->
                val a = JSONArray(t); List(a.length()) { a.getString(it) }
            } ?: emptyList()
            progress.value = store.read("progress.json") { t ->
                val o = JSONObject(t)
                o.keys().asSequence().associateWith { k ->
                    val a = o.getJSONArray(k); Progress(a.getLong(0), a.getLong(1), a.getLong(2))
                }
            } ?: emptyMap()
            loaded = true
            ready.complete(Unit)
        }
    }

    private fun load(name: String): List<Item> = store.read("$name.json") { parseItems(it) } ?: emptyList()

    internal fun parseItems(t: String): List<Item> {
        val a = JSONArray(t)
        return List(a.length()) { a.optJSONObject(it) }.mapNotNull { o -> o?.let { runCatching { Item.fromJson(it) }.getOrNull() } }
    }

    internal fun itemsJson(l: List<Item>): String = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()

    private fun update(flow: MutableStateFlow<List<Item>>, name: String, list: () -> List<Item>) {
        ensureLoaded()
        synchronized(lock) {
            val l = list(); flow.value = l
            store.writeAsync("$name.json", itemsJson(l))
        }
    }

    fun flush() = store.flush()

    // ---- history ----
    fun addHistory(item: Item) =
        update(history, "history") { (listOf(item) + history.value.filter { it.key != item.key }).take(400) }

    fun clearHistory() = update(history, "history") { emptyList() }

    /** Sets (or with 0 clears) the personal rating of a title. */
    fun rate(item: Item, value: Int) {
        ensureLoaded()
        synchronized(lock) {
            val m = if (value == 0) ratings.value - item.key else ratings.value + (item.key to value)
            ratings.value = m
            store.writeAsync("ratings.json", JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v) } }.toString())
        }
    }

    /** "Đánh dấu đã xem": full progress + history, like finishing it. */
    fun markWatched(item: Item, durMs: Long = 3_600_000) {
        saveProgress(item.key, durMs, durMs)
        if (history.value.none { it.key == item.key }) addHistory(item)
    }
    fun clearProgress(item: Item) {
        ensureLoaded()
        synchronized(lock) {
            val map = progress.value - item.key; progress.value = map
            val o = JSONObject(); map.forEach { (k, v) -> o.put(k, JSONArray().put(v.pos).put(v.dur).put(v.at)) }
            store.writeAsync("progress.json", o.toString())
        }
    }

    /** Deletes what was watched / played from YouTube inside this app (history and resume points). Films stay. */
    fun clearYouTubeHistory() {
        val yt = { i: Item -> i.url.contains("youtube.com/") || i.url.contains("youtu.be/") }
        val gone = history.value.filter(yt).map { it.key }.toSet()
        update(history, "history") { history.value.filterNot(yt) }
        if (gone.isNotEmpty()) synchronized(lock) {
            val map = progress.value - gone
            progress.value = map
            val o = JSONObject(); map.forEach { (k, v) -> o.put(k, JSONArray().put(v.pos).put(v.dur).put(v.at)) }
            store.writeAsync("progress.json", o.toString())
        }
    }

    /** Replaces the account history with a fresh Takeout import (it is the whole history each time). */
    fun setGoogleHistory(items: List<Item>) = update(googleHistory, "google_history") { items.take(8000) }
    fun setGoogleMusicLibrary(items: List<Item>) = update(googleMusicLibrary, "google_music_library") { items.take(2000) }

    // ---- likes ----
    fun isFavorite(item: Item) = favorites.value.any { it.key == item.key }
    fun toggleFavorite(item: Item) {
        val on = !isFavorite(item)
        if (item.kind == vn.aio.core.model.Kind.VIDEO) Interests.like(item, on)
        update(favorites, "favorites") { if (!on) favorites.value.filter { it.key != item.key } else listOf(item) + favorites.value }
    }

    // ---- watchlist ("Danh sách của tôi") ----
    fun inWatchlist(item: Item) = watchlist.value.any { it.key == item.key }
    fun toggleWatchlist(item: Item) {
        if (item.kind == vn.aio.core.model.Kind.VIDEO && !inWatchlist(item)) Interests.savedForLater(item)
        update(watchlist, "watchlist") { if (inWatchlist(item)) watchlist.value.filter { it.key != item.key } else listOf(item) + watchlist.value }
    }

    // ---- saved playlists / followed channels ----
    fun isSaved(item: Item) = playlists.value.any { it.url == item.url }
    fun toggleSaved(item: Item) = update(playlists, "playlists") {
        if (isSaved(item)) playlists.value.filter { it.url != item.url } else listOf(item) + playlists.value
    }

    fun isFollowing(url: String?) = url != null && channels.value.any { it.url == url }
    fun toggleFollow(item: Item) {
        Interests.subscribe(item, !isFollowing(item.url))
        update(channels, "channels") { if (isFollowing(item.url)) channels.value.filter { it.url != item.url } else listOf(item) + channels.value }
    }

    /** Adds channels followed elsewhere (YouTube account) to the local list; nothing is removed. */
    fun importChannels(list: List<Item>) {
        if (list.isEmpty()) return
        update(channels, "channels") { channels.value + list.filter { n -> channels.value.none { it.url == n.url } } }
    }

    // ---- progress / continue watching ----
    fun saveProgress(key: String, pos: Long, dur: Long) {
        if (dur <= 0) return
        ensureLoaded()
        synchronized(lock) {
            val map = (progress.value + (key to Progress(pos, dur, System.currentTimeMillis())))
                .entries.sortedByDescending { it.value.at }.take(300).associate { it.key to it.value }
            progress.value = map
            val o = JSONObject()
            map.forEach { (k, v) -> o.put(k, JSONArray().put(v.pos).put(v.dur).put(v.at)) }
            store.writeAsync("progress.json", o.toString())
        }
    }

    /**
     * Imports watch state from another app (Stremio account): an entry updates the local progress
     * only when it is newer, and unknown titles are added to the history. Nothing is removed.
     */
    fun importWatched(entries: List<Pair<Item, Progress>>) {
        if (entries.isEmpty()) return
        ensureLoaded()
        var changed = false
        synchronized(lock) {
            val prog = progress.value.toMutableMap()
            val hist = history.value.toMutableList()
            for ((item, p) in entries) {
                val cur = prog[item.key]
                if (cur == null || cur.at < p.at) { prog[item.key] = p; changed = true }
                if (hist.none { it.key == item.key }) { hist += item; changed = true }
            }
            if (!changed) return
            progress.value = prog.entries.sortedByDescending { it.value.at }.take(300).associate { it.key to it.value }
            history.value = hist.take(400)
            val o = JSONObject(); progress.value.forEach { (k, v) -> o.put(k, JSONArray().put(v.pos).put(v.dur).put(v.at)) }
            store.writeAsync("progress.json", o.toString())
            store.writeAsync("history.json", itemsJson(history.value))
        }
    }

    /** Replaces stored copies of [item] (same key) with a richer one: same url/title, more metadata. */
    fun refresh(item: Item) {
        ensureLoaded()
        synchronized(lock) {
            fun swap(flow: MutableStateFlow<List<Item>>, name: String) {
                if (flow.value.none { it.key == item.key }) return
                val l = flow.value.map { if (it.key == item.key) item else it }
                flow.value = l; store.writeAsync("$name.json", itemsJson(l))
            }
            swap(history, "history"); swap(watchlist, "watchlist")
        }
    }

    /** Titles (movies, episodes) watched recently, by last watch time. */
    fun recentTitles(): List<Item> {
        val p = progress.value
        return history.value.filter { it.isTitle }.sortedByDescending { p[it.key]?.at ?: 0L }.take(30)
    }

    /** History items the viewer stopped part-way through, most recent first. */
    fun continueWatching(): List<Pair<Item, Progress>> {
        val p = progress.value
        return history.value.mapNotNull { item -> p[item.key]?.takeIf { it.resumable }?.let { item to it } }
            .sortedByDescending { it.second.at }.take(20)
    }

    // ---- searches ----
    fun addSearch(q: String) {
        Interests.search(q)
        ensureLoaded()
        synchronized(lock) {
            val list = (listOf(q) + searches.value.filter { !it.equals(q, true) }).take(30)
            searches.value = list
            store.writeAsync("searches.json", JSONArray().also { a -> list.forEach { a.put(it) } }.toString())
        }
    }

    fun recentSongs(): StateFlow<List<Item>> = history

    /** For tests: forget in-memory state so [init] can load another folder. */
    internal fun resetForTest() {
        loaded = false
        listOf(history, favorites, watchlist, playlists, channels).forEach { it.value = emptyList() }
        searches.value = emptyList(); progress.value = emptyMap()
    }
}
