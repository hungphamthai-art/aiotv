package vn.songtv.app.player

import vn.aio.core.designsystem.*
import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.view.Display
import android.view.WindowManager
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.DefaultDashChunkSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeOtfDashManifestCreator
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.ByteArrayInputStream

/**
 * Pure stream-selection rules, kept free of Android APIs so they can be unit-tested.
 */
object StreamRules {
    data class VideoCand(
        val key: Int, val codec: String?, val width: Int, val height: Int, val fps: Int, val bitrate: Int,
    )

    data class AudioCand(
        val key: Int, val trackId: String?, val original: Boolean, val language: String?, val bitrate: Int,
    )

    fun mimeOf(codec: String?): String? {
        val c = codec?.lowercase() ?: return null
        return when {
            c.startsWith("avc") -> "video/avc"
            c.startsWith("vp9") || c.startsWith("vp09") -> "video/x-vnd.on2.vp9"
            c.startsWith("av01") -> "video/av01"
            else -> null
        }
    }

    fun isHdr(codec: String?): Boolean {
        val c = codec?.lowercase() ?: return false
        return c.startsWith("vp09.02") || (c.startsWith("av01") && c.split('.').getOrNull(3) == "10")
    }

    private fun codecRank(mime: String) = when (mime) {
        "video/av01" -> 3
        "video/x-vnd.on2.vp9" -> 2
        else -> 1
    }

    /**
     * Best video the device can really decode: highest resolution ≤ [maxHeight], then fps, then
     * the most efficient codec. [canDecode] must answer for this exact size and frame rate.
     */
    fun pickVideo(
        cands: List<VideoCand>,
        maxHeight: Int,
        canDecode: (mime: String, w: Int, h: Int, fps: Int) -> Boolean,
        hdrAllowed: (mime: String, codec: String) -> Boolean,
    ): VideoCand? = cands
        .filter { it.height in 1..maxHeight }
        .filter { c ->
            val mime = mimeOf(c.codec) ?: return@filter false
            val w = if (c.width > 0) c.width else c.height * 16 / 9
            canDecode(mime, w, c.height, c.fps) && (!isHdr(c.codec) || hdrAllowed(mime, c.codec!!))
        }
        .sortedWith(
            compareByDescending<VideoCand> { it.height }
                .thenByDescending { it.fps }
                .thenByDescending { isHdr(it.codec) } // only HDR streams the TV accepted survive the filter
                .thenByDescending { codecRank(mimeOf(it.codec)!!) }
                .thenByDescending { it.bitrate }
        ).firstOrNull()

    /**
     * One stream per audio track (language/dub), best bitrate each. The original track comes
     * first; at most [max] tracks so we don't fetch indexes for a dozen dubs.
     */
    fun pickAudioTracks(cands: List<AudioCand>, preferredLang: String, max: Int = 3): List<AudioCand> {
        val best = cands.groupBy { it.trackId }.values.map { g -> g.maxBy { it.bitrate } }
        // The viewer's language first when the video has that dub (Vietnamese by default, like the
        // YouTube app set to Vietnamese), otherwise the original track.
        return best.sortedWith(
            compareByDescending<AudioCand> { preferredLang.isNotEmpty() && it.language?.startsWith(preferredLang) == true }
                .thenByDescending { it.original }
                .thenByDescending { it.language?.startsWith("en") == true }
                .thenByDescending { it.bitrate }
        ).take(max)
    }
}

/** Picks the best streams for this TV and builds ExoPlayer media sources (adapted from NewPipe). */
@UnstableApi
object Resolver {
    private val dashFactory = YoutubeHttpDataSource.Factory()
        .setRangeParameterEnabled(true).setRnParameterEnabled(true)
    private val progressiveFactory = YoutubeHttpDataSource.Factory()
        .setRangeParameterEnabled(false).setRnParameterEnabled(true)
    private val hlsFactory = YoutubeHttpDataSource.Factory()
        .setRangeParameterEnabled(false).setRnParameterEnabled(false)
    private val plainHttp = androidx.media3.datasource.DefaultHttpDataSource.Factory()
        .setUserAgent(vn.songtv.app.net.Net.USER_AGENT)

    data class Choice(
        val source: MediaSource,
        val video: VideoStream?,
        val audio: AudioStream?,
        val audioTracks: Int,
        val subtitles: Int,
    )

    // ---------- device capabilities ----------

    /** Hardware video decoders by MIME type. AVC also accepts software decoders as a last resort. */
    private val decoders: Map<String, List<MediaCodecInfo.CodecCapabilities>> by lazy {
        runCatching {
            val out = HashMap<String, MutableList<MediaCodecInfo.CodecCapabilities>>()
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
                .filter { !it.isEncoder }
                .forEach { info ->
                    val hw = if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated
                    else !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")
                    info.supportedTypes.forEach { t ->
                        val mime = t.lowercase()
                        if (mime.startsWith("video/") && (hw || mime == "video/avc")) {
                            runCatching { info.getCapabilitiesForType(t) }.getOrNull()
                                ?.let { out.getOrPut(mime) { mutableListOf() }.add(it) }
                        }
                    }
                }
            out
        }.getOrDefault(HashMap())
    }

    private fun canDecode(mime: String, w: Int, h: Int, fps: Int): Boolean {
        val list = decoders[mime] ?: return false
        return list.any { caps ->
            val vc = caps.videoCapabilities ?: return@any false
            // Rotated sizes are accepted too: some decoders only list portrait.
            val ok = { a: Int, b: Int ->
                runCatching {
                    if (fps > 0) vc.areSizeAndRateSupported(a, b, fps.toDouble()) else vc.isSizeSupported(a, b)
                }.getOrDefault(false)
            }
            ok(w, h) || ok(h, w)
        }
    }

    private fun hdrAllowed(mime: String, codec: String): Boolean {
        if (!displayHdr) return false
        val wanted = when {
            mime == "video/x-vnd.on2.vp9" -> listOf(
                MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR,
                MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus,
            )
            mime == "video/av01" && Build.VERSION.SDK_INT >= 29 -> listOf(
                MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10,
                MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus,
            )
            else -> return false
        }
        return decoders[mime].orEmpty().any { caps -> caps.profileLevels.any { it.profile in wanted } }
    }

    private var displayHdr = false
    private var displayMaxHeight = 1080

    fun initDisplay(ctx: Context) {
        runCatching {
            @Suppress("DEPRECATION")
            val d: Display = (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
            displayMaxHeight = d.supportedModes.maxOf { minOf(it.physicalHeight, it.physicalWidth) }
                .coerceAtLeast(720)
            displayHdr = Build.VERSION.SDK_INT >= 24 &&
                (d.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true)
        }
    }

    /** Short description of what this device can decode, for the diagnostics screen / reports. */
    fun capabilitySummary(): String = buildString {
        append("Màn hình tối đa ${displayMaxHeight}p, HDR: ${if (displayHdr) "có" else "không"}. ")
        listOf("video/avc" to "H.264", "video/x-vnd.on2.vp9" to "VP9", "video/av01" to "AV1").forEach { (m, n) ->
            val top = listOf(2160, 1440, 1080, 720).firstOrNull { h -> canDecode(m, h * 16 / 9, h, 30) }
            append("$n: ${top?.let { "${it}p" } ?: "không"}. ")
        }
    }

    /** "" in settings = Vietnamese when the video has it; "orig" = always the original track. */
    fun preferredAudioLang(): String = when (val p = vn.songtv.app.data.Prefs.audioLang) { "" -> "vi"; "orig" -> ""; else -> p }

    // ---------- media sources ----------
    fun build(info: StreamInfo, audioOnly: Boolean, maxHeight: Int, item: MediaItem): Choice {
        val live = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
        if (live) {
            val hls = info.hlsUrl
            require(!hls.isNullOrEmpty()) { "Không có luồng trực tiếp" }
            val src = HlsMediaSource.Factory(hlsFactory).setAllowChunklessPreparation(true)
                .createMediaSource(item.buildUpon().setUri(hls).build())
            return Choice(src, null, null, 1, 0)
        }

        val audioStreams = info.audioStreams.filter {
            it.deliveryMethod != DeliveryMethod.TORRENT && !it.content.isNullOrEmpty()
        }
        val audioCands = audioStreams.mapIndexed { i, a ->
            StreamRules.AudioCand(
                key = i, trackId = a.audioTrackId,
                original = a.audioTrackType == null || a.audioTrackType == AudioTrackType.ORIGINAL,
                language = a.audioLocale?.language,
                bitrate = if (a.averageBitrate > 0) a.averageBitrate else a.bitrate,
            )
        }
        val audioPicked = StreamRules.pickAudioTracks(audioCands, preferredAudioLang())
            .map { audioStreams[it.key] }
        val mainAudio = audioPicked.firstOrNull()

        if (audioOnly && mainAudio != null) {
            return Choice(ytSource(mainAudio, info, item), null, mainAudio, 1, 0)
        }

        val videoOnly = info.videoOnlyStreams.filter { it.deliveryMethod != DeliveryMethod.TORRENT }
        val vc = videoOnly.mapIndexed { i, v ->
            StreamRules.VideoCand(i, v.codec, v.width, v.height, v.fps, v.bitrate)
        }
        val limit = minOf(maxHeight, displayMaxHeight)
        val video = StreamRules.pickVideo(vc, limit, ::canDecode, ::hdrAllowed)?.let { videoOnly[it.key] }
        // Subtitles no longer go into the media source (raw VTT samples crash Media3's new text
        // pipeline with "failed runtime check" when selected); they go to the Subs engine instead.
        val subs = emptyList<MediaSource>()

        if (video != null && mainAudio != null) {
            val parts = buildList {
                add(ytSource(video, info, item))
                audioPicked.forEach { add(ytSource(it, info, item)) }
                addAll(subs)
            }
            return Choice(MergingMediaSource(true, *parts.toTypedArray()), video, mainAudio, audioPicked.size, subs.size)
        }
        // Fallback: legacy muxed stream (≤360p)
        val muxed = info.videoStreams.filter { !it.isVideoOnly && it.isUrl }.maxByOrNull { it.height }
            ?: error("Không tìm thấy luồng phát phù hợp với thiết bị này")
        val src = ProgressiveMediaSource.Factory(progressiveFactory)
            .createMediaSource(item.buildUpon().setUri(muxed.content).build())
        return Choice(
            if (subs.isEmpty()) src else MergingMediaSource(true, src, *subs.toTypedArray()),
            muxed, null, 1, subs.size,
        )
    }

    /** YouTube captions as external subtitles for the Subs engine (manual first, then auto). */
    /** The legacy muxed stream (video + audio in one file, ≤360p): the safest thing to play. */
    fun muxedSource(info: StreamInfo, item: MediaItem): MediaSource? {
        val muxed = info.videoStreams.filter { !it.isVideoOnly && it.isUrl }.maxByOrNull { it.height } ?: return null
        return ProgressiveMediaSource.Factory(progressiveFactory).createMediaSource(item.buildUpon().setUri(muxed.content).build())
    }

    fun youtubeSubtitles(info: StreamInfo): List<vn.aio.core.model.SubtitleRef> =
        (info.subtitles ?: emptyList())
            .filter { it.isUrl && !it.content.isNullOrEmpty() && it.format == MediaFormat.VTT }
            .sortedBy { it.isAutoGenerated }
            .distinctBy { (it.languageTag ?: "") + it.isAutoGenerated }
            .map { vn.aio.core.model.SubtitleRef(it.content, it.languageTag ?: "und", if (it.isAutoGenerated) "YouTube (tự động)" else "YouTube") }

    /** Real subtitle tracks (P0: the subtitle button only shows when tracks exist). */
    private fun subtitleSources(list: List<SubtitlesStream>?): List<MediaSource> {
        if (list.isNullOrEmpty()) return emptyList()
        val lang = java.util.Locale.getDefault().language
        val usable = list.filter { it.isUrl && !it.content.isNullOrEmpty() }
            .filter { it.format == MediaFormat.VTT || it.format == MediaFormat.TTML }
            .sortedWith(
                compareBy<SubtitlesStream> { it.isAutoGenerated }
                    .thenByDescending { it.languageTag?.startsWith(lang) == true }
                    .thenByDescending { it.languageTag?.startsWith("en") == true }
            )
            .distinctBy { it.languageTag + it.isAutoGenerated }
            .take(8)
        return usable.map { s ->
            val cfg = MediaItem.SubtitleConfiguration.Builder(Uri.parse(s.content))
                .setMimeType(if (s.format == MediaFormat.VTT) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_TTML)
                .setLanguage(s.languageTag)
                .setLabel(s.displayLanguageName + if (s.isAutoGenerated) " (tự động)" else "")
                .setSelectionFlags(0)
                .build()
            SingleSampleMediaSource.Factory(plainHttp).createMediaSource(cfg, C.TIME_UNSET)
        }
    }

    private fun ytSource(stream: Stream, info: StreamInfo, item: MediaItem): MediaSource {
        val uriItem = item.buildUpon().setUri(Uri.parse(stream.content)).build()
        return when (stream.deliveryMethod) {
            DeliveryMethod.PROGRESSIVE_HTTP -> try {
                val manifest = YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(
                    stream.content, requireNotNull(stream.itagItem), info.duration
                )
                dash(manifest, uriItem)
            } catch (e: Exception) {
                ProgressiveMediaSource.Factory(progressiveFactory).createMediaSource(uriItem)
            }
            DeliveryMethod.DASH -> dash(
                YoutubeOtfDashManifestCreator.fromOtfStreamingUrl(
                    stream.content, requireNotNull(stream.itagItem), info.duration
                ), uriItem
            )
            DeliveryMethod.HLS -> HlsMediaSource.Factory(hlsFactory).createMediaSource(uriItem)
            else -> error("Định dạng không hỗ trợ: ${stream.deliveryMethod}")
        }
    }

    private fun dash(manifest: String, item: MediaItem): MediaSource {
        val parsed = DashManifestParser().parse(
            Uri.parse(""), ByteArrayInputStream(manifest.toByteArray(Charsets.UTF_8))
        )
        return DashMediaSource.Factory(DefaultDashChunkSource.Factory(dashFactory), dashFactory)
            .createMediaSource(parsed, item)
    }
}
