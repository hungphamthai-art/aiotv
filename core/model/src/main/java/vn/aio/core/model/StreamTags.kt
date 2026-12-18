package vn.aio.core.model

/**
 * What a stream title says about the file, parsed from the text add-ons put in name/title
 * (e.g. "Torrentio 4K DV | HDR\nMovie.2160p.REMUX.HEVC.TrueHD.Atmos.7.1 💾 58.2 GB 👤 120").
 */
data class StreamTags(
    /** 2160, 1080, 720, 480 or 0 when unknown */
    val height: Int,
    /** bytes, 0 when unknown */
    val size: Long,
    /** "Dolby Vision", "HDR10+", "HDR", "" */
    val hdr: String,
    /** "HEVC", "AV1", "H.264", "" */
    val codec: String,
    /** "Atmos", "TrueHD", "DTS-HD MA", "DTS", "DD+", "DD", "AAC", plus channels "7.1"/"5.1" */
    val audio: String,
    /** "REMUX", "BluRay", "WEB-DL", "WEBRip", "HDTV", "CAM", "" */
    val source: String,
    val seeders: Int,
) {
    val qualityLabel get() = when { height >= 2160 -> "4K"; height > 0 -> "${height}p"; else -> "?" }
    val sizeLabel get() = if (size <= 0) "" else if (size >= 1L shl 30) "%.1f GB".format(size / 1073741824.0) else "%.0f MB".format(size / 1048576.0)

    companion object {
        private val sizeRx = Regex("""(\d+(?:[.,]\d+)?)\s*(TB|GB|MB|GiB|MiB)""", RegexOption.IGNORE_CASE)
        private val seedRx = Regex("""(?:👤|seeds?:?|seeders?:?)\s*(\d+)""", RegexOption.IGNORE_CASE)

        fun parse(text: String): StreamTags {
            val t = text
            val up = t.uppercase()
            val height = when {
                Regex("""\b(2160P|4K|UHD)\b""").containsMatchIn(up) -> 2160
                Regex("""\b1440P\b""").containsMatchIn(up) -> 1440
                Regex("""\b(1080P|FHD|FULL ?HD)\b""").containsMatchIn(up) -> 1080
                Regex("""\b720P\b""").containsMatchIn(up) -> 720
                Regex("""\b(576P|480P|SD)\b""").containsMatchIn(up) -> 480
                Regex("""\b360P\b""").containsMatchIn(up) -> 360
                else -> 0
            }
            val size = sizeRx.findAll(t).map { m ->
                val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 0.0
                val mul = when (m.groupValues[2].uppercase()) { "TB" -> 1L shl 40; "GB", "GIB" -> 1L shl 30; else -> 1L shl 20 }
                (n * mul).toLong()
            }.maxOrNull() ?: 0L
            val hdr = when {
                Regex("""\b(DV|DOVI|DOLBY ?VISION)\b""").containsMatchIn(up) -> "Dolby Vision"
                up.contains("HDR10+") || up.contains("HDR10PLUS") -> "HDR10+"
                Regex("""\bHDR(10)?\b""").containsMatchIn(up) -> "HDR"
                else -> ""
            }
            val codec = when {
                Regex("""\b(HEVC|X265|H\.?265)\b""").containsMatchIn(up) -> "HEVC"
                Regex("""\bAV1\b""").containsMatchIn(up) -> "AV1"
                Regex("""\b(X264|H\.?264|AVC)\b""").containsMatchIn(up) -> "H.264"
                else -> ""
            }
            val audioCodec = when {
                up.contains("ATMOS") -> "Atmos"
                up.contains("TRUEHD") -> "TrueHD"
                Regex("""DTS[- ]?HD|DTS[- ]?MA|DTS-X|DTSX""").containsMatchIn(up) -> "DTS-HD"
                Regex("""\bDTS\b""").containsMatchIn(up) -> "DTS"
                Regex("""DD\+|DDP|E-?AC-?3|EAC3""").containsMatchIn(up) -> "DD+"
                Regex("""\b(DD|AC-?3|DOLBY DIGITAL)\b""").containsMatchIn(up) -> "DD"
                Regex("""\bAAC\b""").containsMatchIn(up) -> "AAC"
                else -> ""
            }
            val ch = Regex("""(?<![0-9])([257])[. ]1(?![0-9])""").find(up)?.let { "${it.groupValues[1]}.1" } ?: ""
            val source = when {
                up.contains("REMUX") -> "REMUX"
                Regex("""BLU-?RAY|BDRIP|BRRIP""").containsMatchIn(up) -> "BluRay"
                Regex("""WEB-?DL""").containsMatchIn(up) -> "WEB-DL"
                Regex("""WEB-?RIP""").containsMatchIn(up) -> "WEBRip"
                up.contains("HDTV") -> "HDTV"
                Regex("""\b(CAM|HDCAM|TS|TELESYNC)\b""").containsMatchIn(up) -> "CAM"
                else -> ""
            }
            val seeders = seedRx.find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            return StreamTags(height, size, hdr, codec, listOf(audioCodec, ch).filter { it.isNotBlank() }.joinToString(" "), source, seeders)
        }

        /** Highest quality first, then the biggest file (better bitrate), unplayable last. */
        val order: Comparator<Pair<StreamOption, StreamTags>> =
            compareBy<Pair<StreamOption, StreamTags>> { it.first.unsupported != null }
                .thenByDescending { it.second.height }
                .thenByDescending { it.second.size }
    }
}
