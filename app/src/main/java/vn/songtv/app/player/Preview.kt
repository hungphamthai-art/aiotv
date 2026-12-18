package vn.songtv.app.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import vn.aio.core.model.Item
import vn.songtv.app.data.Prefs

/**
 * One shared preview player for YouTube cards: when the viewer rests on a video, it plays inside
 * the card (with sound unless turned off). Only one at a time; released when leaving the page.
 */
@UnstableApi
object Preview {
    private var player: ExoPlayer? = null
    /** Key of the card whose preview is showing its first frame (the card fades the video in). */
    val showing = MutableStateFlow<String?>(null)

    fun get(ctx: Context): ExoPlayer = player ?: ExoPlayer.Builder(ctx.applicationContext).build().also { p ->
        p.repeatMode = Player.REPEAT_MODE_ONE
        p.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { showing.value = p.currentMediaItem?.mediaId }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { showing.value = null }
        })
        player = p
    }

    /** Plays [item] in the preview; false when it cannot (no stream, music playing…). */
    suspend fun start(ctx: Context, item: Item): Boolean {
        if (PlayerManager.isReady && PlayerManager.isPlaying.value) return false
        val p = get(ctx)
        val si = runCatching { vn.aio.provider.youtube.YouTubeApi.stream(item.url) }.getOrNull() ?: return false
        val md = MediaItem.Builder().setMediaId(item.key).build()
        val src = runCatching { Resolver.build(si, false, 720, md).source }.getOrNull() ?: Resolver.muxedSource(si, md) ?: return false
        p.volume = if (Prefs.previewSound) 0.8f else 0f
        p.setMediaSource(src); p.prepare(); p.playWhenReady = true
        // Start a little in, past intros.
        if ((si.duration) > 90) p.seekTo(15_000)
        return true
    }

    fun stop() { showing.value = null; player?.let { it.stop(); it.clearMediaItems() } }

    fun release() { showing.value = null; player?.release(); player = null }
}
