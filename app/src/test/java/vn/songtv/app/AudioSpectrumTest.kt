package vn.songtv.app

import org.junit.Assert.assertTrue
import org.junit.Test
import vn.songtv.app.player.AudioSpectrum
import kotlin.math.PI
import kotlin.math.sin

class AudioSpectrumTest {
    private fun tone(hz: Double) = FloatArray(4096) { (0.6 * sin(2 * PI * hz * it / 44100)).toFloat() }

    @Test fun lowToneLightsLowBandsHighToneHighBands() {
        repeat(4) { AudioSpectrum.feedForTest(tone(80.0), 44100) }
        val lowPeak = AudioSpectrum.bands.indices.maxBy { AudioSpectrum.bands[it] }
        assertTrue("80 Hz peak band $lowPeak", lowPeak < 6)
        assertTrue(AudioSpectrum.bass > AudioSpectrum.treble)
        repeat(12) { AudioSpectrum.feedForTest(tone(9000.0), 44100) }
        val highPeak = AudioSpectrum.bands.indices.maxBy { AudioSpectrum.bands[it] }
        assertTrue("9 kHz peak band $highPeak", highPeak > 16)
    }

    @Test fun showsWhatIsHeardNowNotWhatWasDecodedLast() {
        // Decoder delivers 80 Hz for 0–0.5 s and 9 kHz for 0.5–1 s in one burst.
        val half = 22050
        AudioSpectrum.feedTimed(FloatArray(half) { (0.6 * sin(2 * PI * 80.0 * it / 44100)).toFloat() }, 44100, 0, reset = true)
        AudioSpectrum.feedTimed(FloatArray(half) { (0.6 * sin(2 * PI * 9000.0 * it / 44100)).toFloat() }, 44100, 500_000, reset = false)
        AudioSpectrum.settle(250_000) // speaker is at 0.25 s → the low tone
        val atLow = AudioSpectrum.bands.indices.maxBy { AudioSpectrum.bands[it] }
        assertTrue("at 0.25 s peak band $atLow", atLow < 7)
        AudioSpectrum.settle(800_000) // speaker at 0.8 s → the high tone
        val atHigh = AudioSpectrum.bands.indices.maxBy { AudioSpectrum.bands[it] }
        assertTrue("at 0.8 s peak band $atHigh", atHigh > 18)
    }
}
