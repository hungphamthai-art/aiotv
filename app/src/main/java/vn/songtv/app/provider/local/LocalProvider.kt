package vn.songtv.app.provider.local

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Row
import vn.aio.core.model.StreamOption
import vn.aio.core.provider.Capability
import vn.aio.core.provider.MediaProvider
import vn.aio.core.provider.SearchScope
import vn.aio.core.provider.Section

/** Videos and music on this TV and on attached USB drives (Android MediaStore). Read-only. */
class LocalProvider(private val ctx: Context) : MediaProvider {
    override val id = "local"
    override val name = "Thiết bị này"
    override val capabilities = setOf(Capability.CATALOG, Capability.SEARCH, Capability.PLAYBACK)

    override fun handles(item: Item) = item.url.startsWith(PREFIX)

    fun permissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    fun granted() = permissions().any { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private suspend fun query(video: Boolean, filter: String? = null): List<Item> = withContext(Dispatchers.IO) {
        if (!granted()) return@withContext emptyList()
        val uri = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cols = if (video) arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.Video.Media.DURATION)
        else arrayOf(MediaStore.MediaColumns._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION)
        val sel = filter?.let { "${if (video) MediaStore.MediaColumns.DISPLAY_NAME else MediaStore.Audio.Media.TITLE} LIKE ?" }
        val args = filter?.let { arrayOf("%$it%") }
        val out = ArrayList<Item>()
        runCatching {
            ctx.contentResolver.query(uri, cols, sel, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext() && out.size < 200) {
                    val id = c.getLong(0)
                    val content = ContentUris.withAppendedId(uri, id).toString()
                    out += if (video) Item(PREFIX + content, c.getString(1) ?: "Video", duration = c.getLong(2) / 1000, kind = Kind.VIDEO, author = "Trên thiết bị")
                    else Item(PREFIX + content, c.getString(1) ?: "Bài hát", author = c.getString(2)?.takeIf { it != "<unknown>" } ?: "", duration = c.getLong(3) / 1000, kind = Kind.SONG)
                }
            }
        }
        out
    }

    override suspend fun rows(section: Section, page: Int): List<Row> {
        if (section != Section.PERSONAL || page != 0) return emptyList()
        return listOf(
            Row("Video trên thiết bị & USB", query(true), id = "local:video", source = id),
            Row("Nhạc trên thiết bị & USB", query(false), id = "local:audio", source = id),
        ).filter { it.items.isNotEmpty() }
    }

    override suspend fun search(query: String, scope: SearchScope): List<Row> = when (scope) {
        SearchScope.VIDEOS -> listOf(Row("Trên thiết bị", query(true, query), id = "local:search:video", source = id))
        SearchScope.MUSIC -> listOf(Row("Trên thiết bị", query(false, query), id = "local:search:audio", source = id))
        else -> emptyList()
    }

    override suspend fun streams(item: Item): List<StreamOption> =
        if (handles(item)) listOf(StreamOption(item.url.removePrefix(PREFIX), item.title, source = name)) else emptyList()

    companion object { const val PREFIX = "local:" }
}
