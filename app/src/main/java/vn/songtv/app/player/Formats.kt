package vn.songtv.app.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes

/** Human names for codecs, channels and HDR (Dolby, DTS, HEVC…) shown in the player. */
object Formats {
    fun codec(mime: String?): String = when (mime) {
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus"
        MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos (DD+)"
        MimeTypes.AUDIO_AC4 -> "Dolby AC-4"
        MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
        MimeTypes.AUDIO_DTS -> "DTS"
        MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
        MimeTypes.AUDIO_DTS_EXPRESS -> "DTS Express"
        MimeTypes.AUDIO_DTS_X -> "DTS:X"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L2 -> "MP3"
        MimeTypes.AUDIO_RAW -> "PCM"
        MimeTypes.VIDEO_H264 -> "H.264"
        MimeTypes.VIDEO_H265 -> "HEVC"
        MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
        MimeTypes.VIDEO_VP9 -> "VP9"
        MimeTypes.VIDEO_AV1 -> "AV1"
        MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
        else -> mime?.substringAfter('/')?.uppercase() ?: ""
    }

    fun channels(n: Int) = when (n) { 1 -> "1.0"; 2 -> "2.0"; 6 -> "5.1"; 8 -> "7.1"; Format.NO_VALUE, 0 -> ""; else -> "${n}ch" }

    fun hdr(f: Format): String = when {
        f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION || f.codecs?.startsWith("dv") == true -> "Dolby Vision"
        f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
        f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
        else -> "SDR"
    }

    fun bitrate(b: Int) = if (b <= 0) "" else if (b >= 1_000_000) "%.1f Mbps".format(b / 1e6) else "${b / 1000} kbps"

    fun label(f: Format, type: Int): String = when (type) {
        C.TRACK_TYPE_AUDIO -> listOf(
            f.label ?: f.language?.let { Lang.name(it) } ?: "",
            codec(f.sampleMimeType), channels(f.channelCount),
        ).filter { it.isNotBlank() }.joinToString(" • ")
        C.TRACK_TYPE_VIDEO -> listOf(
            if (f.height > 0) "${f.height}p" else "", codec(f.sampleMimeType), hdr(f).takeIf { it != "SDR" } ?: "",
            if (f.frameRate > 0) "%.3g fps".format(f.frameRate) else "", bitrate(f.bitrate),
        ).filter { it.isNotBlank() }.joinToString(" • ")
        else -> listOfNotNull(f.label, f.language?.let { Lang.name(it) }).joinToString(" • ")
    }
}
