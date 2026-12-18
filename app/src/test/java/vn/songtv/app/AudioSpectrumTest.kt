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
}
