package vn.songtv.app.player

import vn.songtv.app.App
import vn.aio.core.designsystem.*
import vn.aio.provider.youtube.YouTubeApi
import vn.aio.provider.youtube.from
import vn.aio.provider.youtube.bestImage
import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.stream.StreamInfo
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.data.Library
import vn.songtv.app.data.Prefs
import vn.aio.core.data.Media
import vn.aio.core.provider.Section
import vn.aio.core.provider.SearchScope

@UnstableApi
object PlayerManager {
    lateinit var exo: ExoPlayer
        private set

    /** Player given to the media session (notification, remote media keys). */
    lateinit var player: Player
        private set

    val scope = MainScope()
    private var loadJob: Job? = null
    private var radioJob: Job? = null

    val queue = MutableStateFlow<List<Item>>(emptyList())
    val index = MutableStateFlow(-1)
    /** Videos watched in this session, oldest first (the player's ▼▼▼ row lets you go back to them). */
    val trail = MutableStateFlow<List<Item>>(emptyList())
    /** Set when the next episode needs the viewer to choose its source (the video screen opens the list). */
    val pickSource = MutableStateFlow<Item?>(null)
    val current = MutableStateFlow<Item?>(null)
    val info = MutableStateFlow<StreamInfo?>(null)
    val audioOnly = MutableStateFlow(false)
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val isPlaying = MutableStateFlow(false)
    val qualityLabel = MutableStateFlow("")
    /** The audio stream's bitrate in kbps as the source declares it (0 = not declared). */
    @Volatile var sourceAudioKbps = 0
    val repeat = MutableStateFlow(0) // 0 off, 1 all, 2 one
    val segments = MutableStateFlow<List<YouTubeApi.Segment>>(emptyList())
    val activeSegment = MutableStateFlow<YouTubeApi.Segment?>(null)
    val skippedToast = MutableStateFlow<String?>(null)

    // ---------- P4 universal player ----------
    /** Chosen direct sources (Stremio add-on, Jellyfin, IPTV…) per item key. */
    private val direct = HashMap<String, vn.aio.core.model.StreamOption>()
    /** 0 = fit, 1 = zoom (fill, crop), 2 = stretch. */
    val resizeMode = MutableStateFlow(0)
    /** Wall-clock ms when playback pauses (sleep timer), null = off. */
    val sleepAt = MutableStateFlow<Long?>(null)
    private var sleepJob: kotlinx.coroutines.Job? = null

    private var audioApplied = false
    /** Remembered audio language (chosen in the subtitles & audio panel) is applied once per video. */
    private fun applyAudioPreference() {
        if (audioApplied) return
        val want = (TitleMemory.audioLang(current.value) ?: Resolver.preferredAudioLang()).ifBlank { return }
        val list = tracks(C.TRACK_TYPE_AUDIO)
        if (list.size < 2) return
        audioApplied = true
        val pick = list.firstOrNull { t ->
            Lang.code(exo.currentTracks.groups.getOrNull(t.group)?.getTrackFormat(t.track)?.language) == want
        } ?: return
        if (selectedTrack(C.TRACK_TYPE_AUDIO) != pick) selectTrack(C.TRACK_TYPE_AUDIO, pick)
    }

    /** Streams found for each item (from the source picker), so the source can be changed while watching. */
    val streamsFor = HashMap<String, List<vn.aio.core.model.StreamOption>>()
    fun currentStream(): vn.aio.core.model.StreamOption? = current.value?.let { direct[it.key] }

    /** Switches to another source of the same item and continues at the same position. */
    fun switchStream(s: vn.aio.core.model.StreamOption) {
        val item = current.value ?: return
        val pos = if (isReady) exo.currentPosition.coerceAtLeast(1) else 1
        direct[item.key] = s
        load(resumeAt = pos)
    }

    /** Plays [item] from a direct [stream] picked by the viewer. */
    fun playStream(item: Item, stream: vn.aio.core.model.StreamOption) {
        direct[item.key] = stream
        TitleMemory.saveStream(item, stream)
        play(listOf(item), 0, audio = false)
    }

    fun setSleep(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) { sleepAt.value = null; return }
        val at = System.currentTimeMillis() + minutes * 60_000L
        sleepAt.value = at
        sleepJob = scope.launch {
            // The last minute fades the volume out gently instead of cutting the sound.
            val fadeMs = minOf(60_000L, minutes * 60_000L)
            kotlinx.coroutines.delay(minutes * 60_000L - fadeMs)
            val steps = 40
            try {
                for (i in 1..steps) { exo.volume = 1f - i / steps.toFloat(); kotlinx.coroutines.delay(fadeMs / steps) }
                if (isReady) exo.pause()
                skippedToast.value = "Đã tạm dừng theo hẹn giờ"
            } finally {
                exo.volume = 1f
                sleepAt.value = null
            }
        }
    }

    /** Tracks of the current media: label + (group index, track index); [supported] = this TV can decode/pass it through. */
    data class TrackChoice(val label: String, val group: Int, val track: Int, val supported: Boolean = true)

    fun tracks(type: Int): List<TrackChoice> {
        if (!isReady) return emptyList()
        val out = ArrayList<TrackChoice>()
        exo.currentTracks.groups.forEachIndexed { gi, g ->
            if (g.type != type) return@forEachIndexed
            for (ti in 0 until g.length) {
                val f = g.getTrackFormat(ti)
                val ok = g.isTrackSupported(ti)
                // Text tracks this TV can't render are useless; audio/video ones are listed (marked) so the viewer sees them.
                if (!ok && type == C.TRACK_TYPE_TEXT) continue
                out += TrackChoice(Formats.label(f, type).ifBlank { "Rãnh ${out.size + 1}" }, gi, ti, ok)
            }
        }
        return out
    }

    fun selectedTrack(type: Int): TrackChoice? {
        if (!isReady) return null
        exo.currentTracks.groups.forEachIndexed { gi, g ->
            if (g.type == type) for (ti in 0 until g.length) if (g.isTrackSelected(ti)) return tracks(type).firstOrNull { it.group == gi && it.track == ti }
        }
        return null
    }

    /** Back to automatic choice for a type (video: best the TV supports). */
    fun autoTrack(type: Int) {
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type, false).build()
    }

    /** "Thông tin nguồn phát" overlay on/off (stays on until turned off). */
    val showStats = MutableStateFlow(false)

    // Decoder names for the "Thông tin kỹ thuật" overlay.
    @Volatile var videoDecoder: String? = null
    @Volatile var audioDecoder: String? = null

    /** Selects a track; null = turn the type off (subtitles). */
    fun selectTrack(type: Int, choice: TrackChoice?) {
        val p = exo.trackSelectionParameters.buildUpon()
        if (choice == null) p.setTrackTypeDisabled(type, true)
        else {
            val g = exo.currentTracks.groups.getOrNull(choice.group) ?: return
            p.setTrackTypeDisabled(type, false).setOverrideForType(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup, choice.track))
        }
        exo.trackSelectionParameters = p.build()
    }

    private var retried = false

    /** False if the player failed to initialise (the rest of the app still opens). */
    val isReady get() = ::exo.isInitialized
    private val skippedOnce = HashSet<YouTubeApi.Segment>()

    /** Related videos of the current stream, mapped to the app model (keeps NewPipe types out of the UI). */
    fun related(si: org.schabi.newpipe.extractor.stream.StreamInfo?): List<Item> =
        si?.relatedItems?.mapNotNull { Item.from(it) }?.filter { it.isStream } ?: emptyList()

    /**
     * What to watch next, closer to YouTube's own mix: the videos related to this one, at most two
     * per channel (so the list is not one channel only), interleaved with suggestions from the
     * viewer's own likes and history; nothing just watched, no live streams.
     */
    /** The player's rows per video, so coming back to a video shows the same rows as before. */
    val panelCache = object : LinkedHashMap<String, List<Pair<String, List<Item>>>>(32, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, List<Pair<String, List<Item>>>>) = size > 30
    }

    /** What YouTube lists next to the current video, as is (the player's "Video liên quan" row). */
    fun relatedRaw(): List<Item> = related(info.value)

    fun upNextFor(si: org.schabi.newpipe.extractor.stream.StreamInfo?): List<Item> {
        val cur = current.value
        val recent = (Library.history.value.take(80) + Library.googleHistory.value.take(150)).map { it.key }.toHashSet()
        cur?.let { recent += it.key }
        val perChannel = HashMap<String, Int>()
        fun ok(i: Item): Boolean {
            if (i.key in recent || i.isLive || !i.isStream) return false
            val ch = i.author.lowercase()
            val n = perChannel[ch] ?: 0
            if (n >= 2) return false
            perChannel[ch] = n + 1; recent += i.key; return true
        }
        val rel = related(si).filter { ok(it) }
        // Personal picks, closest to what is watched lately first; related ones lightly re-ranked too.
        val mine = vn.aio.provider.youtube.YouTubeApi.lastForYou.sortedByDescending { vn.aio.core.data.Interests.score(it) }.filter { ok(it) }
        val out = ArrayList<Item>(); var a = 0; var b = 0
        // two related, one personal, repeating
        while (out.size < 40 && (a < rel.size || b < mine.size)) {
            repeat(2) { if (a < rel.size) out += rel[a++] }
            if (b < mine.size) out += mine[b++]
        }
        return out
    }

    fun init(ctx: Context) {
        startWatchTracker()
        Resolver.initDisplay(ctx)
        // Legacy text decoding on: a raw subtitle track (e.g. VTT side-loaded by some source) must
        // never stop playback with ERROR_CODE_FAILED_RUNTIME_CHECK.
        val renderers = object : DefaultRenderersFactory(ctx) {
            override fun buildTextRenderers(
                context: android.content.Context, output: androidx.media3.exoplayer.text.TextOutput,
                outputLooper: android.os.Looper, extensionRendererMode: Int, out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
            ) {
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
                out.forEach { (it as? androidx.media3.exoplayer.text.TextRenderer)?.experimentalSetLegacyDecodingEnabled(true) }
            }
            // Taps decoded PCM for the music visualizer (real audio, not simulated); passthrough
            // (Dolby / DTS to a receiver) never reaches processors, so it is left untouched.
            override fun buildAudioSink(context: android.content.Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): androidx.media3.exoplayer.audio.AudioSink =
                AudioSpectrum.Sink(androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(androidx.media3.exoplayer.audio.TeeAudioProcessor(AudioSpectrum)))
                    .build())
        }.setEnableDecoderFallback(true)
        exo = ExoPlayer.Builder(ctx, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(20_000, 60_000, 1_000, 2_500)
                    .build()
            )
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
            .build()
        exo.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onVideoDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) { videoDecoder = decoderName }
            override fun onAudioDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) { audioDecoder = decoderName }
        })
        exo.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                // Subtitles: tell the engine which tracks are inside the stream (once per media item).
                if (tracks.isEmpty) return // stop()/clear: no media yet, don't let the engine decide on nothing
                val text = tracks(C.TRACK_TYPE_TEXT)
                Subs.onTracks(text) { t -> exo.currentTracks.groups.getOrNull(t.group)?.getTrackFormat(t.track)?.language ?: "und" }
                applyAudioPreference()
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onEnded()
                if (state == Player.STATE_READY) loading.value = false
                if (state == Player.STATE_BUFFERING) loading.value = true
            }

            override fun onIsPlayingChanged(playing: Boolean) { isPlaying.value = playing; if (playing) AudioLab.attach(exo.audioSessionId) }
            override fun onAudioSessionIdChanged(audioSessionId: Int) { AudioLab.attach(audioSessionId) }

            override fun onPlayerError(e: PlaybackException) { handleError(e) }
        })

        player = object : ForwardingPlayer(exo) {
            override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands()
                .buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .build()

            override fun isCommandAvailable(command: Int) =
                availableCommands.contains(command)

            override fun hasNextMediaItem() = index.value < queue.value.size - 1 || upNextEpisodes().isNotEmpty()
            override fun hasPreviousMediaItem() = index.value > 0 || seasonEpisodes().second > 0
            override fun seekToNext() = next()
            override fun seekToNextMediaItem() = next()
            override fun seekToPrevious() = previous()
            override fun seekToPreviousMediaItem() = previous()
        }

        // SponsorBlock check runs only while something is playing (P0: no idle 400 ms loop).
        scope.launch {
            isPlaying.collectLatest { playing ->
                if (!playing) saveProgress()
                var n = 0
                while (playing) {
                    checkSegments()
                    delay(400)
                    if (++n % 25 == 0) saveProgress() // every ~10 s
                }
            }
        }
    }

    // ---------------- queue control ----------------

    /** Play [items] starting at [start]. Songs play audio-only; a single song starts a radio. */
    fun play(items: List<Item>, start: Int = 0, audio: Boolean? = null, radio: Boolean = false) {
        heightCap = Int.MAX_VALUE; tried.clear()
        if (items.isEmpty()) return
        val first = items[start.coerceIn(items.indices)]
        audioOnly.value = audio ?: (first.kind == Kind.SONG)
        queue.value = items
        index.value = start.coerceIn(items.indices)
        load()
        radioJob?.cancel()
        // YouTube Music radio only makes sense for YouTube songs (not radio stations, Jellyfin, files…).
        if (isYouTube(first.url) && (radio || (items.size == 1 && first.kind == Kind.SONG))) startRadio(first)
    }

    fun isYouTube(url: String) = url.contains("youtube.com/") || url.contains("youtu.be/")

    fun playOne(item: Item, audio: Boolean? = null) = play(listOf(item), 0, audio)

    fun playShuffled(items: List<Item>) = play(items.shuffled(), 0)

    private fun startRadio(seed: Item) {
        radioJob = scope.launch {
            val more = runCatching { YouTubeApi.mix(seed) }.getOrDefault(emptyList())
            val have = queue.value.map { it.key }.toHashSet()
            val add = more.filter { it.key !in have }
            if (add.isNotEmpty()) queue.value = queue.value + add
        }
    }

    fun playNext(item: Item) {
        val q = queue.value.toMutableList()
        if (q.isEmpty()) { playOne(item); return }
        q.add(index.value + 1, item); queue.value = q
    }

    fun addToQueue(item: Item) {
        if (queue.value.isEmpty()) { playOne(item); return }
        queue.value = queue.value + item
    }

    /** Queue editing (Now Playing → Hàng chờ). The playing song keeps playing. */
    fun removeFromQueue(i: Int) {
        val q = queue.value.toMutableList(); if (i !in q.indices || i == index.value) return
        q.removeAt(i); queue.value = q; if (i < index.value) index.value--
    }

    fun moveInQueue(i: Int, by: Int) {
        val q = queue.value.toMutableList(); val j = i + by
        if (i !in q.indices || j !in q.indices) return
        val it = q.removeAt(i); q.add(j, it); queue.value = q
        index.value = when (index.value) { i -> j; j -> i; else -> index.value }
    }

    /** Moves queue item [i] right after the playing one. */
    fun playNextFromQueue(i: Int) {
        val cur = index.value; if (i == cur || i == cur + 1) return
        val q = queue.value.toMutableList(); if (i !in q.indices) return
        val it = q.removeAt(i); val at = if (i < cur) cur else cur + 1
        q.add(at, it); queue.value = q; if (i < cur) index.value--
    }

    fun skipTo(i: Int) {
        if (i !in queue.value.indices) return
        index.value = i; load()
    }

    fun next() {
        if (episodeStep(1)) return
        if (index.value < queue.value.size - 1) { index.value++; load() }
        else if (repeat.value == 1 && queue.value.isNotEmpty()) { index.value = 0; load() }
        else autoplayNext()
    }

    fun previous() {
        // Series: past the first seconds ⏮ restarts the episode, otherwise it goes to the previous one.
        if (exo.currentPosition <= 5_000 && episodeStep(-1)) return
        if (exo.currentPosition > 5_000 || index.value <= 0) exo.seekTo(0)
        else { index.value--; load() }
    }

    fun togglePlay() {
        if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0)
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    fun shuffleQueue() {
        val q = queue.value; val i = index.value
        if (q.size < 3 || i < 0) return
        queue.value = q.take(i + 1) + q.drop(i + 1).shuffled()
    }

    fun cycleRepeat() { repeat.value = (repeat.value + 1) % 3 }

    fun setAudioOnly(on: Boolean) {
        if (audioOnly.value == on) return
        audioOnly.value = on
        val c = current.value ?: return
        if (!isYouTube(c.url)) {
            // One stream carries picture and sound: just turn the picture track off/on — no reload,
            // no gap in the music.
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, on).build()
            return
        }
        // YouTube serves sound-only and video as different streams: keep playing while the other
        // one is fetched, then switch at the position reached by then (not where it was before).
        load(resumeAt = exo.currentPosition.coerceAtLeast(1), followLive = true)
    }

    fun reloadQuality() {
        if (current.value != null && !audioOnly.value) load(resumeAt = exo.currentPosition)
    }

    fun setSpeed(s: Float) {
        Prefs.speed = s
        exo.playbackParameters = PlaybackParameters(s)
    }

    // ---------------- behaviour tracking (taste profile) ----------------
    /** Videos opened from a recommendation row (to measure what the suggestions lead to). */
    val fromRecommendation = HashSet<String>()
    private var watchItem: Item? = null
    private var watchMs = 0L
    private var watchDur = 0L
    private var watchAudio = false

    /** Real playing time of the current YouTube video, counted each second while it plays. */
    private fun startWatchTracker() {
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(1000)
                if (!isReady || !exo.isPlaying) continue
                val c = current.value ?: continue
                if (c.kind != Kind.VIDEO || !isYouTube(c.url)) continue
                if (watchItem?.key != c.key) { flushWatch(); watchItem = c; watchMs = 0 }
                watchMs += 1000; watchDur = exo.duration.coerceAtLeast(0); watchAudio = audioOnly.value
            }
        }
    }

    /** The viewer moved on: what was watched, how much of it, goes into the taste profile. */
    private fun flushWatch() {
        val it = watchItem ?: return
        watchItem = null
        vn.aio.core.data.Interests.learnWatch(it, watchMs, watchDur, watchAudio, fromRecommendation.remove(it.key))
        watchMs = 0
    }

    fun stop() {
        flushWatch()
        saveProgress()
        loadJob?.cancel(); radioJob?.cancel()
        exo.stop(); exo.clearMediaItems()
        queue.value = emptyList(); index.value = -1; current.value = null; info.value = null
        segments.value = emptyList(); activeSegment.value = null
    }

    fun skipActiveSegment() {
        val s = activeSegment.value ?: return
        exo.seekTo((s.end * 1000).toLong())
        activeSegment.value = null
        skippedOnce += s
    }

    // ---------------- account sync ----------------

    private var recordJob: kotlinx.coroutines.Job? = null

    /**
     * Like the YouTube app counts a view after a while: 30 s into a YouTube video or song, it is
     * recorded on the signed-in Google account ("Đã xem trên NEXORA" playlist, see YouTubeAccount).
     */
    private fun recordWatch(item: Item) {
        recordJob?.cancel()
        val id = item.videoId ?: return
        if (!isYouTube(item.url)) return
        recordJob = scope.launch {
            kotlinx.coroutines.delay(30_000)
            if (current.value?.key != item.key) return@launch
            if (!Prefs.ytRecord) return@launch
            val acc = runCatching { vn.songtv.app.App.youtubeAccount }.getOrNull() ?: return@launch
            if (acc.signedIn) runCatching { acc.recordWatched(id) }
        }
    }

    // ---------------- loading ----------------

    private fun load(resumeAt: Long = 0, fresh: Boolean = false, followLive: Boolean = false) {
        val item = queue.value.getOrNull(index.value) ?: return
        if (current.value != null && current.value?.key != item.key) { saveProgress(); flushWatch() }
        val resumeFrom = if (resumeAt == 0L) Library.progress.value[item.key]?.takeIf { it.resumable }?.pos ?: 0L else resumeAt
        loadJob?.cancel()
        current.value = item
        recordWatch(item)
        if (!audioOnly.value) trail.value = (trail.value.filter { it.key != item.key } + item).takeLast(30)
        error.value = null
        loading.value = true
        segments.value = emptyList(); activeSegment.value = null; skippedOnce.clear()
        if (resumeAt == 0L) exo.stop()
        Subs.reset(); audioApplied = false
        // The picture track follows the mode (it may have been turned off for sound-only listening).
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, audioOnly.value && !isYouTube(item.url)).build()
        loadJob = scope.launch {
            try {
                val chosen = direct[item.key]
                    ?: if (item.url.startsWith("iptv:")) vn.aio.core.model.StreamOption(item.url.removePrefix("iptv:"), item.title) else null
                if (chosen != null) { playDirect(item, chosen, resumeFrom); return@launch }
                // Not YouTube: ask the providers (radio, Jellyfin, Subsonic, files on this TV…).
                if (!isYouTube(item.url)) {
                    val s = vn.aio.core.data.Media.streams(item).firstOrNull { it.unsupported == null }
                        ?: throw vn.aio.core.provider.AppError.Unavailable("Không có nguồn phát cho nội dung này.")
                    direct[item.key] = s
                    playDirect(item, s, resumeFrom); return@launch
                }
                val si = YouTubeApi.stream(item.url, fresh)
                info.value = si
                val full = item.copy(
                    title = si.name ?: item.title,
                    author = Item.cleanArtist(si.uploaderName ?: item.author),
                    authorUrl = si.uploaderUrl ?: item.authorUrl,
                    thumb = item.thumb ?: Item.bestImage(si.thumbnails, 480),
                    duration = if (si.duration > 0) si.duration else item.duration,
                )
                current.value = full
                val md = MediaItem.Builder()
                    .setMediaId(full.url)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(full.title)
                            .setArtist(full.author)
                            .setArtworkUri(full.thumb?.let(Uri::parse))
                            .build()
                    ).build()
                val choice = Resolver.build(si, audioOnly.value, minOf(Prefs.maxHeight, heightCap), md)
                Subs.setExternal(Resolver.youtubeSubtitles(si))
                sourceAudioKbps = choice.audio?.averageBitrate?.takeIf { it > 0 } ?: 0
                qualityLabel.value = choice.video?.let { v ->
                    "${v.height}p${if (v.fps > 30) v.fps.toString() else ""} • ${(v.codec ?: "").substringBefore('.').uppercase()}"
                } ?: if (audioOnly.value) "Chỉ âm thanh" else ""
                // Start on the chosen dub (Vietnamese when available, see Resolver.preferredAudioLang).
                choice.audio?.audioLocale?.language?.let { lang ->
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                        .setPreferredAudioLanguage(lang).build()
                }
                // Switching sound-only ⇄ video: continue from where the music has got to meanwhile.
                val at = if (followLive && exo.currentMediaItem?.mediaId == full.url) exo.currentPosition else resumeFrom
                exo.setMediaSource(choice.source, at)
                exo.playbackParameters = PlaybackParameters(Prefs.speed)
                exo.prepare()
                exo.playWhenReady = true
                retried = false
                Library.addHistory(full)
                full.videoId?.let { id ->
                    if (Prefs.sponsorMode > 0 && full.kind == Kind.VIDEO) {
                        segments.value = runCatching { YouTubeApi.sponsorSegments(id) }.getOrDefault(emptyList())
                    }
                }
                prefetchNext()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loading.value = false
                error.value = Errors.describe(e)
            }
        }
    }

    /**
     * Universal path (P4): any direct URL — IPTV channel, Stremio add-on stream, Jellyfin/Subsonic
     * file — with the provider's request headers and external subtitles. No extractor involved.
     */
    private fun playDirect(item: Item, s: vn.aio.core.model.StreamOption, resumeFrom: Long = 0) {
        val url = s.url
        info.value = null

        // External subtitles (the stream's own + subtitle add-ons such as OpenSubtitles) are handled
        // by the Subs engine: fetched in the background, downloaded only when chosen, time-shiftable.
        scope.launch {
            val extra = if (item.isTitle) runCatching { vn.aio.core.data.Media.subtitles(item) }.getOrDefault(emptyList()) else emptyList()
            if (current.value?.key == item.key) Subs.setExternal((s.subtitles + extra).distinctBy { it.url })
        }
        val md = MediaItem.Builder()
            .setUri(url)
            .setMediaId(item.url)
            .apply {
                when {
                    url.contains(".m3u8", true) -> setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                    url.contains(".mpd", true) -> setMimeType(androidx.media3.common.MimeTypes.APPLICATION_MPD)
                }
                if (item.isLive) setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(8_000).build())
            }
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).setArtist(item.author)
                .setArtworkUri(item.thumb?.let(Uri::parse)).build())
            .build()
        qualityLabel.value = if (item.isLive) "Trực tiếp" else s.title.lineSequence().firstOrNull()?.take(40) ?: ""
        val http = androidx.media3.datasource.DefaultHttpDataSource.Factory()
            .setUserAgent(s.headers["User-Agent"] ?: "AIO-TV")
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(s.headers - "User-Agent")
        val factory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(androidx.media3.datasource.DefaultDataSource.Factory(App.instance, http))
        exo.setMediaSource(factory.createMediaSource(md), resumeFrom)
        exo.playbackParameters = PlaybackParameters(if (item.isLive) 1f else Prefs.speed)
        exo.prepare()
        exo.playWhenReady = true
        retried = false
        Library.addHistory(item)
    }

    /** Saves where the viewer is, for resume and "Tiếp tục xem" (not for live streams). */
    fun saveProgress() {
        val item = current.value ?: return
        if (!isReady || item.isLive) return
        val dur = exo.duration.takeIf { it > 0 } ?: return
        Library.saveProgress(item.key, exo.currentPosition, dur)
    }

    private fun prefetchNext() {
        val n = queue.value.getOrNull(index.value + 1) ?: return
        if (!isYouTube(n.url)) return
        scope.launch { runCatching { YouTubeApi.stream(n.url) } }
    }

    private fun handleError(e: PlaybackException) {
        val cause = e.cause
        if (!retried && (cause is HttpDataSource.InvalidResponseCodeException ||
                e.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW)
        ) {
            retried = true
            load(resumeAt = exo.currentPosition.coerceAtLeast(0), fresh = true)
            return
        }
        val cur = current.value
        val pos = exo.currentPosition.coerceAtLeast(0)
        // Add-on / server link failed: try the next playable link of the same title, same position.
        val now = cur?.let { direct[it.key] }
        if (cur != null && now != null && !cur.isLive) {
            tried.getOrPut(cur.key) { mutableSetOf() }.add(now.url)
            val next = streamsFor[cur.key].orEmpty().firstOrNull { it.unsupported == null && !isYouTube(it.url) && it.url !in tried[cur.key]!! }
            if (next != null && tried[cur.key]!!.size <= 4) {
                skippedToast.value = "Nguồn ${now.source} lỗi (${Errors.describe(e)}) — đang thử nguồn khác…"
                direct[cur.key] = next
                load(resumeAt = pos.coerceAtLeast(1))
                return
            }
        }
        // YouTube: the TV failed to decode this quality → retry one step lower.
        val decoderError = e.errorCode in listOf(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES)
        if (cur != null && isYouTube(cur.url) && decoderError && heightCap > 480) {
            heightCap = when { heightCap > 1080 -> 1080; heightCap > 720 -> 720; else -> 480 }
            skippedToast.value = "TV không giải mã được chất lượng này — chuyển sang ${heightCap}p"
            load(resumeAt = pos.coerceAtLeast(1), fresh = false)
            return
        }
        error.value = Errors.describe(e)
        loading.value = false
    }

    /** Links that already failed for an item (fallback never loops). */
    private val tried = HashMap<String, MutableSet<String>>()
    /** Max video height for the current YouTube video; lowered after a decoder failure. */
    private var heightCap = Int.MAX_VALUE

    /** Episodes of the series being watched (P7): when one ends, the next starts from the same add-ons. */
    private var episodes: List<Item> = emptyList()
    /** Per-episode data (still image, synopsis, air date) by episode key, for the player's episode list. */
    val episodeMeta = HashMap<String, vn.aio.core.model.Episode>()
    /** Bumped when the episode list changes (the player's list recomposes). */
    val episodesVersion = MutableStateFlow(0)
    fun setEpisodes(list: List<Item>, meta: List<vn.aio.core.model.Episode> = emptyList()) {
        episodes = list
        if (meta.size == list.size) list.zip(meta).forEach { (i, e) -> episodeMeta[i.key] = e }
        episodesVersion.value++
    }

    private val seRx = Regex(""":(\d+):(\d+)$""")

    /** All seasons of the current series (number → episodes in order). */
    fun allSeasons(): Map<Int, List<Item>> =
        episodes.groupBy { seRx.find(it.url)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }.toSortedMap()

    fun seasonOf(item: Item?): Int? = item?.let { seRx.find(it.url)?.groupValues?.get(1)?.toIntOrNull() }
    fun episodeNumber(item: Item): Int? = seRx.find(item.url)?.groupValues?.get(2)?.toIntOrNull()

    /**
     * Started from "Xem tiếp" instead of the series page: the episode list is not known yet —
     * fetch the series once so the player can list every episode.
     */
    suspend fun ensureEpisodes() {
        val cur = current.value ?: return
        val m = seRx.find(cur.url) ?: return
        if (episodes.any { it.key == cur.key }) return
        val showUrl = cur.url.removeSuffix(m.value)
        val show = Item(showUrl, cur.title.substringBefore(" · "), kind = Kind.SERIES, thumb = cur.thumb, backdrop = cur.backdrop, logo = cur.logo, year = cur.year, genres = cur.genres)
        val d = runCatching { vn.aio.core.data.Media.details(show) }.getOrNull() ?: return
        val items = d.episodes.map { e ->
            Item("$showUrl:${e.season}:${e.episode}", "${show.title} · S${e.season}:E${e.episode} ${e.title}", thumb = show.thumb, kind = Kind.SERIES,
                backdrop = show.backdrop ?: e.thumb, logo = show.logo, description = e.overview, year = show.year, genres = show.genres)
        }
        if (items.any { it.key == cur.key }) setEpisodes(items, d.episodes)
    }

    private fun onEnded() {
        if (repeat.value == 2) { exo.seekTo(0); exo.play(); return }
        val cur = current.value
        val i = if (cur == null) -1 else episodes.indexOfFirst { it.key == cur.key }
        if (i >= 0 && i + 1 < episodes.size && Prefs.autoplay) {
            startUpNext(episodes[i + 1])
            return
        }
        next()
    }

    /** Next episode about to start (10 s countdown on screen); null when none. */
    val upNext = MutableStateFlow<Item?>(null)
    val upNextLeft = MutableStateFlow(0)
    private var upNextJob: kotlinx.coroutines.Job? = null

    private fun startUpNext(ep: Item) {
        upNextJob?.cancel()
        upNext.value = ep
        upNextJob = scope.launch {
            for (s in 10 downTo 1) { upNextLeft.value = s; kotlinx.coroutines.delay(1000) }
            upNext.value = null; playEpisode(ep)
        }
    }
    /** OK on the countdown: play now. */
    fun playUpNextNow() { val ep = upNext.value ?: return; upNextJob?.cancel(); upNext.value = null; playEpisode(ep) }
    /** Back on the countdown: stay here. */
    fun cancelUpNext() { upNextJob?.cancel(); upNext.value = null }

    /** Episodes after the one playing. */
    fun upNextEpisodes(): List<Item> {
        val cur = current.value ?: return emptyList()
        val i = episodes.indexOfFirst { it.key == cur.key }
        return if (i < 0) emptyList() else episodes.drop(i + 1).take(20)
    }

    /** Every episode of the season being watched (earlier ones too) and the index of the current one. */
    fun seasonEpisodes(): Pair<List<Item>, Int> {
        val cur = current.value ?: return emptyList<Item>() to -1
        val i = episodes.indexOfFirst { it.key == cur.key }
        if (i < 0) return emptyList<Item>() to -1
        val season = Regex(""":(\d+):\d+$""").find(cur.url)?.groupValues?.get(1)
        val list = episodes.filter { e -> Regex(""":(\d+):\d+$""").find(e.url)?.groupValues?.get(1) == season }
        return list to list.indexOfFirst { it.key == cur.key }
    }

    /** ⏭ / ⏮ while watching a series: the next / previous episode (same add-on). */
    private fun episodeStep(by: Int): Boolean {
        val cur = current.value ?: return false
        val i = episodes.indexOfFirst { it.key == cur.key }
        if (i < 0) return false
        val ep = episodes.getOrNull(i + by) ?: return false
        cancelUpNext(); playEpisode(ep); return true
    }

    /** Play [ep] of the current series, staying on the add-on used for this one (Stremio's binge group). */
    fun playEpisode(ep: Item) {
        skippedToast.value = "Tập tiếp theo: ${ep.title}"
        scope.launch {
            val src = currentStream()?.source
            val all = runCatching { vn.aio.core.data.Media.streams(ep) }.getOrDefault(emptyList())
                .filter { it.unsupported == null && !isYouTube(it.url) }
            // Same kind of file as chosen for this series (add-on, quality, HDR, Vietsub…); when the
            // new episode has nothing close, the viewer picks again.
            val remembered = TitleMemory.best(ep, all)
            if (remembered == null && TitleMemory.hasStream(ep) && all.isNotEmpty()) {
                skippedToast.value = "Tập này không có nguồn giống tập trước — chọn lại nguồn"
                pickSource.value = ep
                return@launch
            }
            val s = remembered ?: all.firstOrNull { it.source == src } ?: all.firstOrNull()
            if (s != null) playStream(ep, s) else skippedToast.value = "Không tìm thấy nguồn cho tập này"
        }
    }

    private fun autoplayNext() {
        if (!Prefs.autoplay) return
        val cur = current.value ?: return
        if (!isYouTube(cur.url)) return
        scope.launch {
            val recent = (Library.history.value.take(60) + trail.value).map { it.key }.toHashSet() + cur.key
            // Videos: the most related one next (YouTube's own order), so an unattended session stays
            // on the same subject video after video; nothing just watched, no Shorts or lives.
            val candidates = if (cur.kind == Kind.SONG) {
                runCatching { YouTubeApi.mix(cur) }.getOrDefault(emptyList())
            } else {
                related(info.value).filter { !it.isLive && it.duration !in 1..61 && !vn.aio.core.data.Interests.isBlocked(it) }
                    .ifEmpty { upNextFor(info.value) }
            }
            val pick = candidates.filter { it.key !in recent }.ifEmpty { candidates.drop(1) }
            if (pick.isEmpty()) return@launch
            val add = if (cur.kind == Kind.SONG) pick.take(20) else pick.take(1)
            queue.value = queue.value + add
            index.value++
            load()
        }
    }

    private fun checkSegments() {
        val segs = segments.value
        if (segs.isEmpty() || !exo.isPlaying) { if (segs.isEmpty()) activeSegment.value = null; return }
        val pos = exo.currentPosition / 1000.0
        val seg = segs.firstOrNull { pos >= it.start && pos < it.end - 0.5 }
        if (seg == null) { activeSegment.value = null; return }
        if (Prefs.sponsorMode == 2 && seg !in skippedOnce) {
            skippedOnce += seg
            exo.seekTo((seg.end * 1000).toLong())
            skippedToast.value = "Đã bỏ qua: ${categoryName(seg.category)}"
        } else if (Prefs.sponsorMode == 1 && seg !in skippedOnce) {
            activeSegment.value = seg
        }
    }

    fun categoryName(c: String) = when (c) {
        "sponsor" -> "đoạn tài trợ"
        "selfpromo" -> "đoạn tự quảng cáo"
        "interaction" -> "nhắc đăng ký/like"
        "music_offtopic" -> "đoạn không có nhạc"
        else -> c
    }
}
