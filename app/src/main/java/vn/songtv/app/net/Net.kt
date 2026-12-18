package vn.songtv.app.net

import vn.aio.core.designsystem.*
import okhttp3.CompressionInterceptor
import okhttp3.Gzip
import okhttp3.OkHttpClient
import okhttp3.brotli.Brotli
import java.util.concurrent.TimeUnit

object Net {
    const val USER_AGENT = vn.aio.provider.youtube.YouTube.USER_AGENT

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(CompressionInterceptor(Brotli, Gzip))
            .build()
    }


    /** Simple GET returning body text or null (used for SponsorBlock / lyrics). */
    fun getText(url: String): String? = try {
        client.newCall(
            okhttp3.Request.Builder().url(url).header("User-Agent", "SongTV/1.0").build()
        ).execute().use { r -> if (r.isSuccessful) r.body.string() else null }
    } catch (_: Exception) {
        null
    }
}
