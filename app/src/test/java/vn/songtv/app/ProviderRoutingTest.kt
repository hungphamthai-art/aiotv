package vn.songtv.app

import vn.aio.core.designsystem.*
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import vn.aio.core.data.Media
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.provider.cinemeta.CinemetaProvider
import vn.songtv.app.provider.lyrics.LrcLibProvider
import vn.aio.provider.youtube.YouTubeMusicProvider
import vn.aio.provider.youtube.YouTubeProvider

private class MapBacking : vn.aio.core.storage.SecureStore.Backing {
    val m = HashMap<String, String>()
    override fun get(key: String) = m[key]
    override fun put(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value }
    override fun keys() = m.keys.toSet()
}

private class PlainCrypto : vn.aio.core.storage.Crypto {
    override fun encrypt(plain: ByteArray) = plain.reversedArray()
    override fun decrypt(data: ByteArray) = data.reversedArray()
}

/** Regression: every kind of item saved by older versions still reaches the right provider. */
class ProviderRoutingTest {
    init {
        // Same registration order as App.onCreate
        val accounts = vn.aio.core.data.Accounts(vn.aio.core.storage.SecureStore(MapBacking(), PlainCrypto()))
        val http = OkHttpClient()
        Media.register(
            YouTubeMusicProvider(), YouTubeProvider(), CinemetaProvider(http), LrcLibProvider(),
            vn.songtv.app.provider.iptv.IptvProvider(http) { "" },
            vn.aio.provider.stremio.StremioProvider(http, vn.aio.core.storage.JsonFileStore(java.nio.file.Files.createTempDirectory("st").toFile()), accounts),
            vn.aio.provider.jellyfin.JellyfinProvider(http, accounts, "test"),
            vn.aio.provider.subsonic.SubsonicProvider(http, accounts),
            vn.aio.provider.radio.RadioProvider(http),
        )
    }

    private fun owner(url: String, kind: Kind) = Media.owner(Item(url, "x", kind = kind)).id

    @Test fun routes() {
        assertEquals("youtube", owner("https://www.youtube.com/watch?v=dQw4w9WgXcQ", Kind.VIDEO))
        assertEquals("youtube", owner("https://youtu.be/dQw4w9WgXcQ", Kind.VIDEO))
        assertEquals("youtube", owner("https://www.youtube.com/playlist?list=PLx", Kind.PLAYLIST))
        assertEquals("youtube", owner("https://www.youtube.com/channel/UC123", Kind.CHANNEL))
        assertEquals("ytmusic", owner("https://music.youtube.com/watch?v=dQw4w9WgXcQ", Kind.SONG))
        assertEquals("ytmusic", owner("https://www.youtube.com/playlist?list=OLAK5uy_x", Kind.ALBUM))
        assertEquals("ytmusic", owner("https://www.youtube.com/channel/UC123", Kind.ARTIST))
        assertEquals("ytmusic", owner("https://music.youtube.com/playlist?list=PLx", Kind.PLAYLIST))
        assertEquals("cinemeta", owner("cinemeta:series:tt0903747", Kind.SERIES))
        assertEquals("cinemeta", owner("cinemeta:series:tt0903747:1:2", Kind.SERIES))
        assertEquals("iptv", owner("iptv:http://s/a.m3u8", Kind.VIDEO))
        assertEquals("stremio", owner("stremio:org.x|series|kitsu:1", Kind.SERIES))
        assertEquals("jellyfin", owner("jellyfin:movie:abc", Kind.MOVIE))
        assertEquals("subsonic", owner("subsonic:album:1", Kind.ALBUM))
        assertEquals("radio", owner("radio:https://r/x", Kind.SONG))
    }
}
