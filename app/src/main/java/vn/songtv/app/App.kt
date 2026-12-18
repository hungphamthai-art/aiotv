package vn.songtv.app

import vn.aio.core.designsystem.*
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
import coil3.request.crossfade
import io.reactivex.rxjava3.plugins.RxJavaPlugins
import vn.aio.core.data.Library
import vn.aio.core.data.Media
import vn.songtv.app.data.Prefs
import vn.songtv.app.net.Net
import vn.songtv.app.player.PlayerManager

class App : Application(), SingletonImageLoader.Factory {
    /** Auto mode: low-RAM or ≤2 GB boxes → Mượt nhất; ≥4 GB with 6+ cores → Đẹp nhất; else Cân bằng. */
    fun suggestedPerfMode(): Int {
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val gb = mi.totalMem / (1024.0 * 1024 * 1024)
        return when {
            am.isLowRamDevice || gb < 2.2 -> 3
            gb >= 3.8 && Runtime.getRuntime().availableProcessors() >= 6 -> 1
            else -> 2
        }
    }

    fun effectivePerfMode() = Prefs.perfMode.takeIf { it in 1..3 } ?: suggestedPerfMode()

    companion object {
        lateinit var instance: App
            private set
        lateinit var accounts: vn.aio.core.data.Accounts; private set
        lateinit var stremio: vn.aio.provider.stremio.StremioProvider; private set
        lateinit var jellyfin: vn.aio.provider.jellyfin.JellyfinProvider; private set
        lateinit var subsonic: vn.aio.provider.subsonic.SubsonicProvider; private set
        lateinit var local: vn.songtv.app.provider.local.LocalProvider; private set
        lateinit var youtubeAccount: vn.aio.provider.youtube.YouTubeAccount; private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        CrashLog.install(this)
        if (BuildConfig.DEBUG) {
            // P0: catch any disk or network access on the main thread during development.
            android.os.StrictMode.setThreadPolicy(
                android.os.StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites()
                    .detectNetwork().penaltyLog().build()
            )
        }
        Prefs.init(this)
        // Translator cache + ML Kit start in the background (kept off the intro's frames).
        Thread({ runCatching { vn.songtv.app.data.ViText.init(this) } }, "vi-text-init").start()
        vn.aio.core.designsystem.Motion.level = effectivePerfMode()
        Library.init(java.io.File(filesDir, "library"))
        vn.songtv.app.ui.screens.Cache.init(this)
        // 2.2.0, asked by the owner: YouTube suggestions come from the Google account, so what was
        // watched on YouTube inside the app is cleared once (films and the Google account untouched).
        if (!Prefs.ytLocalCleared) Thread({
            kotlinx.coroutines.runBlocking { Library.ready.await() }
            Library.clearYouTubeHistory(); Prefs.ytLocalCleared = true
        }, "yt-history-reset").start()
        // P6/P8: provider sessions live in the Android-Keystore-encrypted store; no AIO TV account.
        accounts = vn.aio.core.data.Accounts(vn.aio.core.storage.SecureStore.create(this))
        stremio = vn.aio.provider.stremio.StremioProvider(Net.client, vn.aio.core.storage.JsonFileStore(java.io.File(filesDir, "stremio")), accounts)
        jellyfin = vn.aio.provider.jellyfin.JellyfinProvider(Net.client, accounts, Prefs.deviceId)
        subsonic = vn.aio.provider.subsonic.SubsonicProvider(Net.client, accounts)
        local = vn.songtv.app.provider.local.LocalProvider(this)
        youtubeAccount = vn.aio.provider.youtube.YouTubeAccount(Net.client, accounts) {
            if (BuildConfig.GOOGLE_CLIENT_ID.isNotBlank()) BuildConfig.GOOGLE_CLIENT_ID to BuildConfig.GOOGLE_CLIENT_SECRET
            else Prefs.googleClientId.takeIf { it.isNotBlank() }?.let { it to Prefs.googleClientSecret }
        }
        // P2: every content source is registered here; the UI reaches them only through Media.
        // Music provider first, so songs/albums/artists are served by YouTube Music.
        Media.register(
            vn.aio.provider.youtube.YouTubeMusicProvider(youtubeAccount),
            vn.aio.provider.youtube.YouTubeProvider(youtubeAccount),
            vn.aio.provider.cinemeta.CinemetaProvider(vn.songtv.app.net.Net.client),
            vn.songtv.app.provider.lyrics.LrcLibProvider(),
            vn.songtv.app.provider.iptv.IptvProvider(vn.songtv.app.net.Net.client) { Prefs.iptvUrl },
            stremio, jellyfin, subsonic,
            vn.aio.provider.radio.RadioProvider(Net.client),
            local,
        )
        CrashLog.step("youtube") { vn.aio.provider.youtube.YouTube.init(this, Net.client, Prefs.country, BuildConfig.DEBUG) }
        RxJavaPlugins.setErrorHandler { }
        CrashLog.step("player") { PlayerManager.init(this) }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val lowRam = (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { Net.client })) }
            // Artwork kept on disk (up to 400 MB, oldest dropped first) so screens open with images.
            .diskCache { coil3.disk.DiskCache.Builder().directory(okio.Path.Companion.run { java.io.File(context.cacheDir, "image_cache").absolutePath.toPath() }).maxSizeBytes(400L * 1024 * 1024).build() }
            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizePercent(context, if (lowRam) 0.15 else 0.25).build() }
            .crossfade(true)
            .allowRgb565(lowRam)
            .build()
    }
}
