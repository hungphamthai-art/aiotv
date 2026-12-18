package vn.songtv.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import vn.songtv.app.player.MusicTheme

@RunWith(RobolectricTestRunner::class)
class MusicThemeTest {
    private fun hue(c: androidx.compose.ui.graphics.Color): Float {
        val hsv = FloatArray(3); android.graphics.Color.colorToHSV(android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsv); return hsv[0]
    }

    @Test fun redArtworkGivesRedAccentOnDarkBase() {
        val px = IntArray(64 * 64) { if (it % 5 == 0) 0xFF102040.toInt() else 0xFFD02030.toInt() }
        val p = MusicTheme.fromPixels(px)
        val h = hue(p.accent)
        assertTrue("hue $h", h < 20 || h > 340)
        assertTrue(p.base.red < 0.2f && p.base.green < 0.2f)
    }

    @Test fun greyArtworkFallsBackToNexora() {
        val px = IntArray(64 * 64) { if (it % 2 == 0) 0xFF808080.toInt() else 0xFF202020.toInt() }
        assertEquals(MusicTheme.NEXORA, MusicTheme.fromPixels(px))
    }
}
