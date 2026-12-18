package vn.songtv.app

import vn.aio.core.designsystem.*
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import vn.songtv.app.data.Prefs
import vn.songtv.app.ui.Mode
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.Screen
import java.time.Duration

/** Start screen → area → tabs → Back, with every screen actually composed in the real activity. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(sdk = [33], qualifiers = "land-television-xhdpi")
class NavFlowTest {
    private fun idle() = repeat(25) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)) }

    @Test fun areasTabsAndBack() {
        MainActivity.connectMediaSession = false
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        assertEquals(Screen.Hub, Nav.top)                       // app opens on the start screen

        for (m in Mode.entries) {
            Nav.enter(m); idle()
            assertEquals(m.home, Nav.top); assertEquals(m.key, Prefs.lastMode)
            m.tabs.forEach { (s, _) -> Nav.tab(s); idle(); assertEquals(s, Nav.top) }
            Nav.tab(Screen.Search); idle()
            Nav.tab(Screen.Settings); idle()
            assertTrue(Nav.back()); assertEquals(m.home, Nav.top)  // Back from a tab → area home
            assertTrue(Nav.back()); assertEquals(Screen.Hub, Nav.top) // Back from area home → start screen
        }
        assertFalse(Nav.back())                                  // Back on the start screen closes the app

        // New P4–P9 screens compose without crashing (network calls fail quietly in the sandbox).
        Nav.enter(Mode.CINEMA); idle()
        val movie = vn.aio.core.model.Item("cinemeta:movie:tt0111161", "The Shawshank Redemption", kind = vn.aio.core.model.Kind.MOVIE)
        Nav.go(Screen.Detail(movie)); idle()
        Nav.go(Screen.Streams(movie)); idle()
        Nav.go(Screen.Accounts); idle()
        Nav.tab(Screen.Library); idle()
        Nav.enter(Mode.LIVE); Nav.tab(Screen.IptvSetup); idle()
        Nav.hub(); idle()
        check(!c.get().isFinishing)
        check(CrashLog.startupErrors.isEmpty()) { "Start-up errors: " + CrashLog.startupErrors }
        c.pause().stop().destroy()
    }
}
