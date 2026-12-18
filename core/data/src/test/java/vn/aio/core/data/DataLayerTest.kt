package vn.aio.core.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.Row
import vn.aio.core.provider.AppError
import vn.aio.core.provider.Capability
import vn.aio.core.provider.MediaProvider
import vn.aio.core.provider.Section
import java.io.File

class DataLayerTest {
    @get:Rule val tmp = TemporaryFolder()

    @Before fun reset() { Library.resetForTest() }

    private fun v(id: String) = Item("https://www.youtube.com/watch?v=$id", "Video $id")
    private fun song(id: String) = Item("https://music.youtube.com/watch?v=$id", "Song $id", kind = Kind.SONG)

    /** Data exactly as Sóng 1.0.0 – AIO TV 1.2.0 left it (schema v1, no schema.json). */
    private fun legacyLibrary(): File {
        val dir = tmp.newFolder("library")
        val movie = Item("cinemeta:movie:tt0111161", "The Shawshank Redemption", kind = Kind.MOVIE)
        File(dir, "history.json").writeText(Library.itemsJson(listOf(v("aaaaaaaaaaa"), song("aaaaaaaaaaa"), v("bbbbbbbbbbb"))))
        File(dir, "favorites.json").writeText(Library.itemsJson(listOf(movie, v("ccccccccccc"))))
        File(dir, "channels.json").writeText(Library.itemsJson(listOf(Item("https://www.youtube.com/@x", "X", kind = Kind.CHANNEL))))
        File(dir, "searches.json").writeText("""["sơn tùng","đen vâu"]""")
        File(dir, "progress.json").writeText("""{"bbbbbbbbbbb":[600000,3600000,1]}""")
        return dir
    }

    @Test fun upgradeFromV1KeepsAllDataAndMigrates() {
        val dir = legacyLibrary()
        Library.init(dir, background = false)
        val m = Library.migration!!
        assertEquals(1, m.from); assertEquals(2, m.to); assertFalse(m.rolledBack)
        assertEquals(2, Library.history.value.size)               // duplicate video removed
        assertEquals(listOf("The Shawshank Redemption"), Library.watchlist.value.map { it.title })
        assertEquals(listOf("Video ccccccccccc"), Library.favorites.value.map { it.title })
        assertEquals(1, Library.channels.value.size)
        assertEquals(listOf("sơn tùng", "đen vâu"), Library.searches.value)
        assertEquals(1, Library.continueWatching().size)
        assertTrue(File(dir, "backup-v1/favorites.json").exists())  // rollback copy kept
    }

    @Test fun writesSurviveRestart() {
        val dir = tmp.newFolder("lib2")
        Library.init(dir, background = false)
        Library.toggleWatchlist(v("ddddddddddd")); Library.addHistory(v("eeeeeeeeeee"))
        Library.flush()
        Library.resetForTest(); Library.init(dir, background = false)
        assertTrue(Library.inWatchlist(v("ddddddddddd")))
        assertEquals(1, Library.history.value.size)
        assertEquals(0, Library.migration!!.applied.size) // fresh install already at v2
    }

    private class Fake(
        override val id: String,
        val rows: List<Row> = emptyList(),
        val fail: Throwable? = null,
        val slowMs: Long = 0,
    ) : MediaProvider {
        override val name = id
        override val capabilities = setOf(Capability.CATALOG)
        override fun handles(item: Item) = item.url.startsWith("$id:")
        override suspend fun rows(section: Section, page: Int): List<Row> {
            if (page > 0) return emptyList()
            if (slowMs > 0) delay(slowMs)
            fail?.let { throw it }
            return rows
        }
    }

    private fun row(id: String) = Row(id, listOf(Item("$id:1", "x")), id = id)

    @Test fun homeMergesProvidersInEditorialOrderAndIsolatesFailures() = runBlocking {
        Library.init(tmp.newFolder("lib3"), background = false)
        Media.providerTimeoutMs = 200
        Media.register(
            Fake("youtube", listOf(row("youtube:subscriptions"), row("youtube:for-you"))),
            Fake("cinemeta", listOf(row("cinemeta:movie:new"), row("cinemeta:movie:popular"), row("cinemeta:extra"))),
            Fake("broken", fail = java.net.UnknownHostException("no dns")),
            Fake("slow", listOf(row("slow:x")), slowMs = 2_000),
        )
        val ids = Media.section(Section.HOME).map { it.id }
        assertEquals(listOf("cinemeta:movie:popular", "youtube:for-you", "cinemeta:movie:new", "youtube:subscriptions", "cinemeta:extra"), ids)
        assertTrue(Media.lastErrors.value["broken"] is AppError.Network)
        assertTrue(Media.lastErrors.value.containsKey("slow"))
    }

    @Test fun sectionThrowsOnlyWhenNothingLoads() = runBlocking {
        Library.init(tmp.newFolder("lib4"), background = false)
        Media.register(Fake("youtube", fail = java.net.SocketTimeoutException()), Fake("cinemeta", fail = java.io.IOException()), Fake("slow"), Fake("broken"))
        val e = runCatching { Media.section(Section.MOVIES) }.exceptionOrNull()
        assertTrue(e is AppError)
    }

    private class Paging(override val id: String) : MediaProvider {
        override val name = id
        override val capabilities = setOf(Capability.CATALOG)
        override fun handles(item: Item) = false
        override suspend fun rows(section: Section, page: Int): List<Row> = when (page) {
            0 -> listOf(Row("a", listOf(Item("x:1", "1")), id = "$id:a"))
            1 -> listOf(Row("b", listOf(Item("x:2", "2")), id = "$id:b"))
            else -> emptyList()
        }
    }

    @Test fun pagesLoadMoreRowsWithoutRepeatingLocalRowsOrFailing() = runBlocking {
        Library.init(tmp.newFolder("lib5"), background = false)
        Library.toggleWatchlist(Item("cinemeta:movie:tt9", "Saved", kind = Kind.MOVIE))
        Media.register(Paging("cinemeta"), Fake("youtube"), Fake("slow"), Fake("broken"))
        assertTrue(Media.section(Section.HOME, 0).any { it.id == Media.LOCAL_MY_LIST })
        val p1 = Media.section(Section.HOME, 1)
        assertEquals(listOf("cinemeta:b"), p1.map { it.id })
        assertTrue(Media.section(Section.HOME, 2).isEmpty()) // no more pages: empty, not an error
    }

    @Test fun ownerRoutesByItem() {
        Media.register(Fake("cinemeta"), Fake("youtube"))
        assertEquals("cinemeta", Media.owner(Item("cinemeta:movie:tt1", "x")).id)
        assertTrue(runCatching { Media.owner(Item("jellyfin:1", "x")) }.exceptionOrNull() is AppError.Unsupported)
    }
}

class RatingsTest {
    @org.junit.Test fun rateAndMarkWatchedPersist() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        Library.init(dir, background = false)
        val m = vn.aio.core.model.Item("cinemeta:movie:tt0111161", "The Shawshank Redemption", kind = vn.aio.core.model.Kind.MOVIE)
        Library.rate(m, 1); Library.markWatched(m, 8_000_000)
        Library.flush()
        org.junit.Assert.assertEquals(1, Library.ratings.value[m.key])
        org.junit.Assert.assertTrue(Library.progress.value[m.key]!!.pos >= 8_000_000)
        Library.rate(m, 0)
        org.junit.Assert.assertNull(Library.ratings.value[m.key])
    }
}
