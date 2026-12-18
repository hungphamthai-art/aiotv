package vn.songtv.app

import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import vn.aio.core.designsystem.*
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.songtv.app.data.Prefs
import vn.songtv.app.player.PlaybackService
import vn.songtv.app.player.PlayerManager
import vn.songtv.app.ui.ItemMenu
import vn.songtv.app.ui.KeyHub
import vn.songtv.app.ui.MiniPlayer
import vn.songtv.app.ui.Nav
import vn.songtv.app.ui.TopNav
import vn.songtv.app.ui.Screen
import vn.songtv.app.ui.Toast
import vn.songtv.app.ui.screens.ChannelScreen
import vn.songtv.app.ui.screens.HomeScreen
import vn.songtv.app.ui.screens.LibraryScreen
import vn.songtv.app.ui.screens.MusicScreen
import vn.songtv.app.ui.screens.NowPlayingScreen
import vn.songtv.app.ui.screens.PlaylistScreen
import vn.songtv.app.ui.screens.SearchScreen
import vn.songtv.app.ui.screens.SettingsScreen
import vn.songtv.app.ui.screens.SplashScreen
import vn.songtv.app.ui.screens.SubsScreen
import vn.songtv.app.ui.screens.VideoScreen

@UnstableApi
class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        // A crash in the previous run? Show it with plain Android views (no Compose) so it can be read.
        CrashLog.takeLast()?.let { showCrash(it); return }
        CrashLog.step("notifPermission") { askNotificationPermissionOnce() }
        CrashLog.step("intent") { handleIntent(intent) }
        setContent {
            AppTheme {
                val cold = savedInstanceState == null
                var splash by remember { mutableStateOf(cold && vn.songtv.app.data.Prefs.intro) }
                // "Remember my choice": straight into the last area, the gateway stays one Back away.
                remember { if (cold && vn.songtv.app.data.Prefs.skipGateway) vn.songtv.app.ui.Nav.enterOnStart(); 0 }
                Box(Modifier.fillMaxSize().background(C.Bg)) {
                    androidx.compose.animation.AnimatedContent(
                        targetState = splash,
                        transitionSpec = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(380)) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) },
                        label = "intro",
                    ) { s -> if (s) SplashScreen(onDone = { splash = false }, previewAt = introPreviewAt) else AppContent(onExit = { finish() }) }
                }
            }
        }
        // JankStats needs the window's DecorView, which exists only after setContent (P0 hotfix:
        // calling it earlier crashed the app at launch).
        CrashLog.step("jankstats") { vn.songtv.app.perf.Perf.track(window) }
    }

    private fun showCrash(text: String) {
        val pad = (24 * resources.displayMetrics.density).toInt()
        val tv = android.widget.TextView(this).apply {
            setText("Lần mở trước NEXORA bị lỗi. Chụp màn hình này gửi cho người hỗ trợ.\n\n$text")
            setTextColor(android.graphics.Color.WHITE)
            textSize = 12f
            setPadding(pad, pad, pad, pad)
        }
        val btn = android.widget.Button(this).apply {
            setText("Tiếp tục mở app")
            setOnClickListener { recreate() }
        }
        // If a version keeps failing, the fix can still be installed from here.
        val upd = android.widget.Button(this).apply {
            setText("Cập nhật bản mới")
            setOnClickListener {
                val b = this
                b.isEnabled = false; b.text = "Đang kiểm tra bản mới…"
                lifecycleScope.launch {
                    val r = vn.songtv.app.data.Updater.check(force = true)
                    if (r == null) { b.text = "Chưa có bản mới hơn"; b.isEnabled = true; return@launch }
                    val watch = launch { vn.songtv.app.data.Updater.status.collect { s -> if (s != null) b.text = s } }
                    vn.songtv.app.data.Updater.install(this@MainActivity, r)
                    watch.cancel(); b.isEnabled = true
                }
            }
        }
        val col = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(btn); addView(upd); addView(tv)
        }
        setContentView(android.widget.ScrollView(this).apply { addView(col) })
        btn.requestFocus()
    }

    /** Android 13+: the playback notification needs this permission (asked once). */
    private fun askNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val sp = getSharedPreferences("settings", MODE_PRIVATE)
        if (sp.getBoolean("askedNotif", false)) return
        sp.edit().putBoolean("askedNotif", true).apply()
        requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Opens YouTube / YouTube Music links shared to the app. */
    private fun handleIntent(intent: Intent?) {
        val url = intent?.data?.toString() ?: return
        val music = url.contains("music.youtube.com")
        Nav.enter(vn.songtv.app.ui.Mode.YOUTUBE)
        when {
            url.contains("list=") && !url.contains("v=") ->
                Nav.go(Screen.Playlist(Item(url, "Playlist", kind = if (music) Kind.ALBUM else Kind.PLAYLIST)))
            url.contains("/channel/") || url.contains("/@") ->
                Nav.go(Screen.Channel(Item(url, "", kind = if (music) Kind.ARTIST else Kind.CHANNEL)))
            else -> Nav.open(Item(url, "", kind = if (music) Kind.SONG else Kind.VIDEO))
        }
    }

    override fun onStart() {
        super.onStart()
        // Binding a controller starts the media session service (background playback + notification).
        if (connectMediaSession) CrashLog.step("mediaController") {
            controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        }
    }

    override fun onStop() {
        super.onStop()
        val pm = PlayerManager
        if (pm.isReady && pm.current.value != null && !pm.audioOnly.value && !Prefs.backgroundVideo) pm.exo.pause()
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    /** ▼ is being held for "open the music player" (its repeats and release are swallowed). */
    private var downHeld = false

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && downHeld) {
            if (event.action == KeyEvent.ACTION_UP) downHeld = false
            return true
        }
        if (KeyHub.handler?.invoke(event) == true) return true
        // Hold ▼ (about half a second) to open the music player while music plays. While music
        // plays, holding ▼ therefore opens the player instead of scrolling fast.
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0 &&
            vn.songtv.app.data.Prefs.doubleDownOpen && !Nav.top.isFullscreen && PlayerManager.isReady &&
            PlayerManager.current.value != null && PlayerManager.audioOnly.value) {
            if (event.eventTime - event.downTime >= 450) { downHeld = true; Nav.openPlayer() }
            return true
        }
        // Remote media keys work on every screen (the video screen's own player handles them there).
        if (event.action == KeyEvent.ACTION_DOWN && Nav.top != vn.songtv.app.ui.Screen.Video && PlayerManager.isReady && PlayerManager.current.value != null) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> { PlayerManager.togglePlay(); return true }
                // "Music" key on remotes that have one: straight to the player.
                KeyEvent.KEYCODE_MUSIC -> { Nav.openPlayer(); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { PlayerManager.exo.play(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { PlayerManager.exo.pause(); return true }
                KeyEvent.KEYCODE_MEDIA_NEXT -> { PlayerManager.next(); return true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { PlayerManager.previous(); return true }
                KeyEvent.KEYCODE_MEDIA_STOP -> { PlayerManager.stop(); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ---------- auto frame rate (AFR) ----------
    fun matchFrameRate(fps: Float) {
        if (!Prefs.afr || fps <= 1f || Build.VERSION.SDK_INT < 23) return
        val display = window.decorView.display ?: return
        val cur = display.mode
        val same = display.supportedModes.filter {
            it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight
        }
        fun ratio(rate: Float) = rate / fps
        val best = same.filter {
            val r = ratio(it.refreshRate); r >= 0.99f && kotlin.math.abs(r - Math.round(r)) < 0.012f
        }.minByOrNull { ratio(it.refreshRate) } ?: return
        if (best.modeId == cur.modeId) return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    fun resetFrameRate() {
        if (Build.VERSION.SDK_INT < 23) return
        if (window.attributes.preferredDisplayModeId != 0) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = 0 }
        }
    }

    fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        var current: MainActivity? = null
        /** Design screenshots: freeze the intro at this many ms (tests only). */
        @JvmStatic var introPreviewAt: Float? = null
        /** Tests turn this off: the test sandbox can't bind the media service. */
        @JvmStatic var connectMediaSession = true
    }
}

@UnstableApi
@androidx.compose.runtime.Composable
private fun AppContent(onExit: () -> Unit) {
    val top = Nav.top
    BackHandler(enabled = Nav.menuFor.value == null) {
        // On a tab page, Back from the rows goes up to the tabs first; Back again leaves.
        if (Nav.stack.size == 1 && top.isTab && vn.songtv.app.ui.Chrome.backToTabs()) return@BackHandler
        if (!Nav.back()) onExit()
    }

    // Gateway ⇄ area: the chosen world zooms in (and back out) instead of a hard cut.
    val atHub = top == Screen.Hub
    AnimatedContent(
        targetState = atHub,
        transitionSpec = {
            val ease = androidx.compose.animation.core.FastOutSlowInEasing
            if (targetState) (fadeIn(androidx.compose.animation.core.tween(380)) + androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(420, easing = ease), initialScale = 0.94f)) togetherWith
                (fadeOut(androidx.compose.animation.core.tween(260)) + androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(320, easing = ease), targetScale = 1.06f))
            else (fadeIn(androidx.compose.animation.core.tween(420, 80)) + androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(480, easing = ease), initialScale = 1.08f)) togetherWith
                (fadeOut(androidx.compose.animation.core.tween(280)) + androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(380, easing = ease), targetScale = 0.92f))
        },
        label = "gateway",
    ) { hub -> if (hub) vn.songtv.app.ui.screens.HubScreen() else AreaContent() }
    // Floating now-playing card (when its position is a corner), above every non-fullscreen screen.
    if (!top.isFullscreen) Box(Modifier.fillMaxSize().padding(24.dp)) {
        val pos = vn.songtv.app.data.Prefs.miniPos
        val align = when (pos) { "bl" -> Alignment.BottomStart; "bc" -> Alignment.BottomCenter; else -> Alignment.BottomEnd }
        vn.songtv.app.ui.MiniPlayer(Modifier.align(align), floating = true)
    }
}

@UnstableApi
@androidx.compose.runtime.Composable
private fun AreaContent() {
    val top = Nav.top
    if (top == Screen.Hub) return
    Box(Modifier.fillMaxSize()) {
        if (top.isFullscreen) {
            when (top) {
                Screen.Video -> VideoScreen()
                Screen.Shorts -> vn.songtv.app.ui.screens.ShortsScreen()
                else -> NowPlayingScreen()
            }
        } else {
            // Netflix-style: hero screens draw under a transparent top bar; others start below it.
            Box(Modifier.fillMaxSize().padding(top = if (top.isHero) 0.dp else 76.dp)) {
                AnimatedContent(
                    targetState = top,
                    // Screens cross-fade with a short rise (12 dp) — smooth, cheap on TV boxes.
                    transitionSpec = {
                        val ease = androidx.compose.animation.core.FastOutSlowInEasing
                        (fadeIn(androidx.compose.animation.core.tween(280, 40, ease)) + androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(320, easing = ease)) { it / 45 }) togetherWith
                            fadeOut(androidx.compose.animation.core.tween(160))
                    },
                    label = "screen",
                ) { s ->
                    when (s) {
                        Screen.Search -> SearchScreen()
                        Screen.Home -> HomeScreen()
                        Screen.YouTube -> vn.songtv.app.ui.screens.YouTubeScreen()
                        Screen.Explore -> vn.songtv.app.ui.screens.ExploreScreen()
                        Screen.IptvSetup -> vn.songtv.app.ui.screens.IptvSetupScreen()
                        Screen.Movies -> vn.songtv.app.ui.screens.MoviesScreen()
                        Screen.Series -> vn.songtv.app.ui.screens.SeriesScreen()
                        Screen.TV -> vn.songtv.app.ui.screens.TvScreen()
                        Screen.Anime -> vn.songtv.app.ui.screens.AnimeScreen()
                        Screen.Music -> MusicScreen()
                        Screen.Subs -> SubsScreen()
                        Screen.Library -> LibraryScreen()
                        Screen.Settings -> SettingsScreen()
                        Screen.Diagnostics -> vn.songtv.app.ui.screens.DiagnosticsScreen()
                        Screen.MusicStats -> vn.songtv.app.ui.screens.MusicStatsScreen()
                        is Screen.Channel -> ChannelScreen(s.item)
                        is Screen.Playlist -> PlaylistScreen(s.item)
                        is Screen.Detail -> vn.songtv.app.ui.screens.DetailScreen(s.item)
                        is Screen.Streams -> vn.songtv.app.ui.screens.StreamsScreen(s.item)
                        Screen.Accounts -> vn.songtv.app.ui.screens.AccountsScreen()
                        else -> {}
                    }
                }
            }
            TopNav(overHero = top.isHero, modifier = Modifier.align(Alignment.TopCenter))

        }
        ItemMenu()
        Toast(Modifier.align(Alignment.TopCenter).padding(top = 28.dp))
    }
}
