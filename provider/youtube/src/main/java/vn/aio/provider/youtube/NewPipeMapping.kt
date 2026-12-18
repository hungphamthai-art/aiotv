package vn.aio.provider.youtube

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import vn.aio.core.model.Item
import vn.aio.core.model.Kind

/** NewPipe → AIO TV model mapping (kept in the YouTube provider; the core model knows no SDK). */
fun Item.Companion.from(info: InfoItem, music: Boolean = false): Item? = when (info) {
    is StreamInfoItem -> {
        val songish = music || info.url.contains("music.youtube.com")
        Item(
            url = info.url,
            title = info.name,
            author = cleanArtist(info.uploaderName ?: ""),
            authorUrl = info.uploaderUrl,
            thumb = bestImage(info.thumbnails, if (songish) 360 else 480),
            duration = info.duration,
            kind = if (songish) Kind.SONG else Kind.VIDEO,
            views = info.viewCount,
            uploaded = info.textualUploadDate,
            isLive = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM,
        )
    }
    is PlaylistInfoItem -> Item(
        url = info.url,
        title = info.name,
        author = cleanArtist(info.uploaderName ?: ""),
        authorUrl = info.uploaderUrl,
        thumb = bestImage(info.thumbnails, 480),
        kind = if (music || info.url.contains("OLAK5uy")) Kind.ALBUM else Kind.PLAYLIST,
        count = info.streamCount,
    )
    is ChannelInfoItem -> Item(
        url = info.url,
        title = info.name,
        thumb = bestImage(info.thumbnails, 240),
        kind = if (music) Kind.ARTIST else Kind.CHANNEL,
        count = info.subscriberCount,
    )
    else -> null
}

fun Item.Companion.bestImage(images: List<Image>?, target: Int): String? {
    if (images.isNullOrEmpty()) return null
    val known = images.filter { it.height > 0 }
    if (known.isEmpty()) return images.last().url
    return (known.filter { it.height >= target }.minByOrNull { it.height } ?: known.maxBy { it.height }).url
}
