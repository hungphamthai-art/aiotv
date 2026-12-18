package vn.songtv.app

import vn.aio.core.designsystem.*
import android.os.Looper
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Starts the real Application + MainActivity and runs past the splash: catches launch crashes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(sdk = [28, 33], qualifiers = "land-television-xhdpi")
class LaunchSmokeTest {
    @Test
    fun appStartsAndShowsHome() {
        MainActivity.connectMediaSession = false
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        repeat(50) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)) }
        check(!c.get().isFinishing) { "Activity finished during launch" }
        check(CrashLog.startupErrors.isEmpty()) { "Start-up errors: " + CrashLog.startupErrors }
        c.pause().stop().destroy()
    }
}
