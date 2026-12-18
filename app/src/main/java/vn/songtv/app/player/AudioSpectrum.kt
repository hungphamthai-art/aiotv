package vn.songtv.app.player

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time spectrum of what is actually playing (decoded PCM tapped by TeeAudioProcessor; no
 * microphone, nothing simulated).
 *
 * Smoothness: audio reaches the processors in bursts, hundreds of ms ahead of the speaker. So each
 * analysis frame (1024-point FFT every 512 samples, ~86 per second) is stored with its own media
 * timestamp, the sink reports where playback really is, and every screen frame shows the analysis
 * frame that is being heard right now, eased with fast attack / slower release. Bars move with
 * the sound, in sync, at the display's frame rate.
 * When no PCM is analysed (paused, nothing playing, Dolby / DTS passthrough) the bars fall to rest.
 */
@UnstableApi
object AudioSpectrum : TeeAudioProcessor.AudioBufferSink {
    const val BANDS = 28
    private const val N = 1024
    private const val HOP = 512
    private const val RING = 512

    @Volatile var enabled = false
    private val users = java.util.concurrent.atomic.AtomicInteger()
    /** Screens that draw the spectrum call acquire / release; analysis runs only while one is visible. */
    fun acquire() { enabled = users.incrementAndGet() > 0 }
    fun release() { enabled = users.decrementAndGet().coerceAtLeast(0).also { if (it == 0) users.set(0) } > 0 }

    /** Smoothed values for drawing (updated once per display frame by [frame]). */
    val bands = FloatArray(BANDS)
    /** Slowly falling peak markers per band. */
    val peaks = FloatArray(BANDS)
    var bass = 0f; private set
    var mid = 0f; private set
    var treble = 0f; private set
    var level = 0f; private set
    /** True while real analysed audio is being shown (false: paused, nothing decoded, or passthrough). */
    var live = false; private set
    /** 1 at a detected beat (bass onset), decaying to 0. */
    var beat = 0f; private set
    /** Tempo measured from the beats of what is playing; 0 until there is enough to tell. */
    var bpm = 0f; private set
    private var lastLive = 0L
    private var slowBass = 0f; private var lastOnset = 0L
    private val onsets = LongArray(32); private var onsetN = 0

    // ---- timing, written by the audio sink (playback thread) ----
    @Volatile private var bufferPtsUs = C.TIME_UNSET
    @Volatile private var playUs = C.TIME_UNSET
    private var samplesSinceBuffer = 0L
    private var lastBufferPts = C.TIME_UNSET

    // ---- analysed frames (audio thread writes, UI reads) ----
    private val ringBands = Array(RING) { FloatArray(BANDS) }
    private val ringPts = LongArray(RING) { Long.MIN_VALUE }
    @Volatile private var head = -1

    private var rate = 44100; private var channels = 2; private var encoding = C.ENCODING_PCM_16BIT
    private val window = FloatArray(N); private var filled = 0; private var sinceHop = 0
    private val re = FloatArray(N); private val im = FloatArray(N)
    private val hann = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
    private var edges = bandEdges(44100)
    private val target = FloatArray(BANDS)

    /** Wraps the real audio sink to learn the media time of each buffer and of what is playing. */
    class Sink(delegate: AudioSink) : ForwardingAudioSink(delegate) {
        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            bufferPtsUs = presentationTimeUs
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
        override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
            super.getCurrentPositionUs(sourceEnded).also { if (it != AudioSink.CURRENT_POSITION_NOT_SET) playUs = it }
        override fun flush() { clearFrames(); super.flush() }
    }

    private fun clearFrames() { head = -1; ringPts.fill(Long.MIN_VALUE); filled = 0; sinceHop = 0; lastBufferPts = C.TIME_UNSET; playUs = C.TIME_UNSET }

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        rate = sampleRateHz; channels = channelCount.coerceAtLeast(1); this.encoding = encoding
        edges = bandEdges(rate); filled = 0; sinceHop = 0
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!enabled) return
        val float = encoding == C.ENCODING_PCM_FLOAT
        if (encoding != C.ENCODING_PCM_16BIT && !float) return
        val b = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes = channels * if (float) 4 else 2
        val pts = bufferPtsUs
        if (pts != lastBufferPts) { lastBufferPts = pts; samplesSinceBuffer = 0 }
        while (b.remaining() >= frameBytes) {
            var s = 0f
            for (c in 0 until channels) s += if (float) b.float else b.short / 32768f
            // Sliding window of N samples, analysed every HOP samples.
            if (filled < N) window[filled++] = s / channels
            else { System.arraycopy(window, 1, window, 0, N - 1); window[N - 1] = s / channels }
            samplesSinceBuffer++
            if (filled == N && ++sinceHop >= HOP) {
                sinceHop = 0
                val t = if (pts == C.TIME_UNSET) Long.MIN_VALUE + 1 else pts + samplesSinceBuffer * 1_000_000L / rate - (N / 2) * 1_000_000L / rate
                analyse(t)
            }
        }
    }

    /** Band edges (FFT bins) spaced logarithmically from 40 Hz to 16 kHz. */
    private fun bandEdges(sr: Int): IntArray {
        val lo = 40.0; val hi = minOf(16000.0, sr / 2.0 - 1)
        return IntArray(BANDS + 1) { i -> (lo * Math.pow(hi / lo, i.toDouble() / BANDS) * N / sr).toInt().coerceIn(1, N / 2 - 1) }
    }

    private fun analyse(ptsUs: Long) {
        for (i in 0 until N) { re[i] = window[i] * hann[i]; im[i] = 0f }
        fft(re, im)
        val slot = (head + 1) % RING
        val out = ringBands[slot]
        for (k in 0 until BANDS) {
            val a = edges[k]; val z = maxOf(edges[k + 1], a + 1)
            var e = 0f
            for (j in a until z) e = maxOf(e, sqrt(re[j] * re[j] + im[j] * im[j]))
            out[k] = ((20 * ln(e + 1e-6f) / ln(10f) + 10f + k * 0.55f) / 50f).coerceIn(0f, 1f)
        }
        ringPts[slot] = ptsUs; head = slot
    }

    private var lastFrameNanos = 0L

    /**
     * Called by the UI once per display frame (several views may call; the first one per frame
     * computes). Picks the analysed frame that is being heard now and eases toward it.
     */
    fun frame(frameNanos: Long, playing: Boolean) {
        if (frameNanos == lastFrameNanos) return
        val dt = if (lastFrameNanos == 0L) 0.016f else ((frameNanos - lastFrameNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastFrameNanos = frameNanos
        val h = head; val now = playUs
        var src: FloatArray? = null
        if (playing && h >= 0) {
            if (now == C.TIME_UNSET || ringPts[h] == Long.MIN_VALUE + 1) src = ringBands[h]
            else {
                // Newest frame whose time has come (frames are in time order, newest at head).
                var i = h; var n = 0
                while (n < RING && ringPts[i] != Long.MIN_VALUE) {
                    if (ringPts[i] <= now) { src = ringBands[i]; break }
                    i = (i - 1 + RING) % RING; n++
                }
                // Playback far behind / after a jump: no frame yet → rest.
                if (src != null && now - ringPts[i] > 250_000) src = null
            }
        }
        for (k in 0 until BANDS) target[k] = src?.get(k) ?: 0f
        val up = 1f - exp(-dt * 28f); val down = 1f - exp(-dt * 9f)
        var bassE = 0f; var trebleE = 0f; var total = 0f
        for (k in 0 until BANDS) {
            val t = target[k]; val v = bands[k]
            bands[k] = v + (t - v) * (if (t > v) up else down)
            peaks[k] = if (bands[k] >= peaks[k]) bands[k] else (peaks[k] - dt * 0.55f).coerceAtLeast(bands[k])
            if (k < 4) bassE += bands[k] else if (k >= BANDS - 8) trebleE += bands[k]
            total += bands[k]
        }
        bass = bassE / 4; treble = trebleE / 8; level = total / BANDS
        mid = ((total - bassE - trebleE) / (BANDS - 12)).coerceAtLeast(0f)
        if (src != null) lastLive = frameNanos
        live = frameNanos - lastLive < 1_500_000_000L
        // Beats: the raw (unsmoothed) bass rising clearly above its own recent average.
        beat *= exp(-dt * 7f)
        if (src != null) {
            val raw = (target[0] + target[1] + target[2] + target[3]) / 4
            slowBass += (raw - slowBass) * (1f - exp(-dt * 1.5f))
            val ms = frameNanos / 1_000_000
            if (raw > slowBass * 1.3f + 0.04f && ms - lastOnset > 280) {
                if (lastOnset > 0 && ms - lastOnset < 2000) { onsets[onsetN % onsets.size] = ms - lastOnset; onsetN++ }
                lastOnset = ms; beat = 1f
                bpm = tempo()
            }
        }
    }

    /** Median beat interval → BPM folded into 70–180; 0 when the intervals disagree too much. */
    private fun tempo(): Float {
        val n = minOf(onsetN, onsets.size); if (n < 8) return bpm
        val iv = onsets.copyOf(n).sorted()
        val med = iv[n / 2].toFloat()
        val spread = (iv[(n * 3) / 4] - iv[n / 4]).toFloat() / med
        if (spread > 0.45f) return bpm
        var b = 60_000f / med
        while (b < 70f) b *= 2f
        while (b > 180f) b /= 2f
        return if (bpm == 0f) b else bpm + (b - bpm) * 0.3f
    }

    /** New song: forget the old tempo. */
    fun resetTempo() { onsetN = 0; bpm = 0f; lastOnset = 0L }

    /** Kept for callers from 2.3/2.4: easing now happens in [frame]. */
    fun decay() {}

    /** In-place radix-2 FFT. */
    internal fun fft(x: FloatArray, y: FloatArray) {
        val n = x.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = x[i]; x[i] = x[j]; x[j] = t; t = y[i]; y[i] = y[j]; y[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val ur = x[i + k]; val ui = y[i + k]
                    val vr = x[i + k + len / 2] * cr - y[i + k + len / 2] * ci
                    val vi = x[i + k + len / 2] * ci + y[i + k + len / 2] * cr
                    x[i + k] = ur + vr; y[i + k] = ui + vi
                    x[i + k + len / 2] = ur - vr; y[i + k + len / 2] = ui - vi
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** For tests: a buffer that starts at media time [ptsUs]; then [settle] at playback time [playAtUs]. */
    internal fun feedTimed(samples: FloatArray, sampleRate: Int, ptsUs: Long, reset: Boolean) {
        if (reset) { clearFrames(); flush(sampleRate, 1, C.ENCODING_PCM_FLOAT) }
        enabled = true; bufferPtsUs = ptsUs
        val bb = ByteBuffer.allocate(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { bb.putFloat(it) }; bb.flip(); handleBuffer(bb)
    }
    internal fun settle(playAtUs: Long) { playUs = playAtUs; var t = lastFrameNanos + 1; repeat(90) { t += 16_000_000; frame(t, playing = true) } }

    /** For tests: feed mono samples and settle the display (no timestamps: newest frame is used). */
    internal fun feedForTest(samples: FloatArray, sampleRate: Int) {
        clearFrames(); flush(sampleRate, 1, C.ENCODING_PCM_FLOAT); enabled = true
        val bb = ByteBuffer.allocate(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { bb.putFloat(it) }; bb.flip(); handleBuffer(bb)
        var t = lastFrameNanos + 1
        repeat(90) { t += 16_000_000; frame(t, playing = true) }
    }
}
