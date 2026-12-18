package vn.songtv.app.player

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time spectrum of what is actually playing: the decoded PCM is tapped (TeeAudioProcessor,
 * no microphone, no permission) and run through a 1024-point FFT into [BANDS] log-spaced bands.
 * Nothing is simulated: when there is no PCM (paused, nothing playing, or Dolby / DTS sent as
 * passthrough to the receiver) [live] is false and the bands fall to zero.
 * Only computes while [enabled] (a music screen or the mini player is visible).
 */
@UnstableApi
object AudioSpectrum : TeeAudioProcessor.AudioBufferSink {
    const val BANDS = 24
    private const val N = 1024

    @Volatile var enabled = false
    private val users = java.util.concurrent.atomic.AtomicInteger()
    /** Screens that draw the spectrum call acquire / release; analysis runs only while one is visible. */
    fun acquire() { enabled = users.incrementAndGet() > 0 }
    fun release() { enabled = users.decrementAndGet().coerceAtLeast(0).also { if (it == 0) users.set(0) } > 0 }
    /** Smoothed band levels 0..1 (low → high). Written on the audio thread, read while drawing. */
    val bands = FloatArray(BANDS)
    @Volatile var bass = 0f; private set
    @Volatile var treble = 0f; private set
    @Volatile var level = 0f; private set
    @Volatile private var lastPcmAt = 0L
    /** True while real audio data arrived recently (≤ 250 ms). */
    val live get() = System.currentTimeMillis() - lastPcmAt < 250

    private var rate = 44100; private var channels = 2; private var encoding = C.ENCODING_PCM_16BIT
    private val window = FloatArray(N); private var filled = 0
    private val re = FloatArray(N); private val im = FloatArray(N)
    private val hann = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
    private var edges = bandEdges(44100)

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        rate = sampleRateHz; channels = channelCount.coerceAtLeast(1); this.encoding = encoding
        edges = bandEdges(rate); filled = 0
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!enabled) return
        val b = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val float = encoding == C.ENCODING_PCM_FLOAT
        val frameBytes = channels * if (float) 4 else 2
        if (encoding != C.ENCODING_PCM_16BIT && !float) return
        while (b.remaining() >= frameBytes) {
            var s = 0f
            for (c in 0 until channels) s += if (float) b.float else b.short / 32768f
            window[filled++] = s / channels
            if (filled == N) { analyse(); filled = 0 }
        }
        lastPcmAt = System.currentTimeMillis()
    }

    /** Band edges (FFT bins) spaced logarithmically from 40 Hz to 16 kHz. */
    private fun bandEdges(sr: Int): IntArray {
        val lo = 40.0; val hi = minOf(16000.0, sr / 2.0 - 1)
        return IntArray(BANDS + 1) { i ->
            val f = lo * Math.pow(hi / lo, i.toDouble() / BANDS)
            (f * N / sr).toInt().coerceIn(1, N / 2 - 1)
        }
    }

    internal fun analyse() {
        for (i in 0 until N) { re[i] = window[i] * hann[i]; im[i] = 0f }
        fft(re, im)
        var bassE = 0f; var trebleE = 0f; var total = 0f
        for (k in 0 until BANDS) {
            val a = edges[k]; val z = maxOf(edges[k + 1], a + 1)
            var e = 0f
            for (j in a until z) e = maxOf(e, sqrt(re[j] * re[j] + im[j] * im[j]))
            // dB-ish scale into 0..1, a little lift for the highs.
            val v = ((20 * ln(e + 1e-6f) / ln(10f) + 10f + k * 0.6f) / 50f).coerceIn(0f, 1f)
            // Fast attack, slow release: lively but not jittery.
            bands[k] = if (v > bands[k]) bands[k] + (v - bands[k]) * 0.6f else bands[k] * 0.82f + v * 0.18f
            if (k < 4) bassE += bands[k] else if (k >= BANDS - 8) trebleE += bands[k]
            total += bands[k]
        }
        bass = bassE / 4; treble = trebleE / 8; level = total / BANDS
    }

    /** Falls to silence when nothing real is arriving (called by the UI each frame). */
    fun decay() { if (!live) { for (k in bands.indices) bands[k] *= 0.88f; bass *= 0.88f; treble *= 0.88f; level *= 0.88f } }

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

    /** For tests: feed mono samples directly. */
    internal fun feedForTest(samples: FloatArray, sampleRate: Int) {
        flush(sampleRate, 1, C.ENCODING_PCM_FLOAT); enabled = true
        val bb = ByteBuffer.allocate(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { bb.putFloat(it) }; bb.flip(); handleBuffer(bb)
    }
}
