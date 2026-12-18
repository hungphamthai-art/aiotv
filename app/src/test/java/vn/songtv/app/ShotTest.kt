package vn.songtv.app

import android.graphics.Bitmap
import android.os.Looper
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import androidx.activity.compose.setContent

/** Renders intro frames and the gateway to PNGs (only with -Dshots=dir; for design review). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ShotTest {
    @Test
    fun shots() {
        val dir = System.getProperty("shots")
        Assume.assumeTrue(!dir.isNullOrBlank())
        MainActivity.connectMediaSession = false
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val v = c.get().window.decorView
        var at = 0L
        for (ms in listOf(4000L)) {
            while (at < ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); at += 16 }
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b))
            File(dir, "shot_$ms.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        for (m in listOf(vn.songtv.app.ui.Mode.CINEMA, vn.songtv.app.ui.Mode.YOUTUBE)) {
            vn.songtv.app.ui.Nav.enter(m)
            repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b))
            File(dir, "mode_${m.key}.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        }
        c.pause().stop().destroy()
    }

    @Test
    fun introFrames() {
        val dir = System.getProperty("shots")
        Assume.assumeTrue(!dir.isNullOrBlank())
        MainActivity.connectMediaSession = false
        for (ms in listOf(400f, 900f, 1300f, 1700f, 2100f, 2400f, 2700f, 3000f, 3250f, 3450f)) {
            MainActivity.introPreviewAt = ms
            val c = Robolectric.buildActivity(MainActivity::class.java).setup()
            repeat(10) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
            val v = c.get().window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b))
            File(dir, "intro_${ms.toInt()}.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            c.pause().stop().destroy()
        }
        MainActivity.introPreviewAt = null
    }
}
