package vn.aio.provider.youtube

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor
import vn.aio.provider.youtube.potoken.PoTokenProviderImpl

/** Set-up of the YouTube provider module: NewPipe Extractor, its HTTP downloader and PoToken. */
object YouTube {
    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"

    lateinit var appContext: Context; private set
    lateinit var client: OkHttpClient; private set
    var debug = false; private set
    val downloader: DownloaderImpl by lazy { DownloaderImpl(client) }

    fun init(ctx: Context, http: OkHttpClient, country: String, debug: Boolean) {
        appContext = ctx.applicationContext; client = http; this.debug = debug
        NewPipe.init(downloader, Localization("vi", "VN"), ContentCountry(country))
        runCatching { YoutubeStreamExtractor.setPoTokenProvider(PoTokenProviderImpl) }
    }

    /** Simple GET returning body text or null (SponsorBlock). */
    fun getText(url: String): String? = try {
        client.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", "AIO-TV").build())
            .execute().use { r -> if (r.isSuccessful) r.body.string() else null }
    } catch (_: Exception) { null }
}

class DownloaderImpl(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val body = request.dataToSend()?.toRequestBody()
        val builder = okhttp3.Request.Builder()
            .method(request.httpMethod(), body)
            .url(request.url())
            .addHeader("User-Agent", YouTube.USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            return Response(response.code, response.message, response.headers.toMultimap(), response.body.string(), response.request.url.toString())
        }
    }
}
