package vn.songtv.app.ui

import vn.aio.core.designsystem.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import vn.songtv.app.ui.screens.prepareSearch
import kotlin.math.cos
import kotlin.math.sin

/** Shared chrome state: Browse screens hide the top bar while the viewer is deep in the rows. */
object Chrome {
    val navHidden = mutableStateOf(false)
    val navFocused = mutableStateOf(false)
    /** The selected tab of the top bar (Back from the rows comes here first). */
    var navTab: FocusRequester? = null
    /** Bumped to send the open page back to its top. */
    val toTop = kotlinx.coroutines.flow.MutableStateFlow(0)

    /** Back while browsing a tab's rows: page to the top and focus on the tabs. */
    fun backToTabs(): Boolean {
        if (navFocused.value) return false
        toTop.value++
        return runCatching { navTab?.requestFocus(); true }.getOrDefault(false)
    }
}

/**
 * Horizontal top navigation (Netflix style): logo (opens the start screen to switch area), the
 * current area's tabs, search and settings. Transparent over the hero, hidden while browsing rows.
 */
@Composable
fun TopNav(overHero: Boolean, modifier: Modifier = Modifier) {
    val mode = Nav.mode.value
    val current = Nav.stack.firstOrNull { it.isTab } ?: mode.home
    val hidden = Chrome.navHidden.value && overHero && !Chrome.navFocused.value
    val alpha by animateFloatAsState(if (hidden) 0f else 1f, tween(220), label = "nav")
    val selected = remember { FocusRequester() }
    androidx.compose.runtime.DisposableEffect(selected) { Chrome.navTab = selected; onDispose { if (Chrome.navTab === selected) Chrome.navTab = null } }
    Box(
        modifier.fillMaxWidth().height(76.dp)
            .graphicsLayer { this.alpha = alpha }
            .background(
                if (overHero) Brush.verticalGradient(listOf(Color(0xE608090D), Color(0x0008090D)))
                else Brush.verticalGradient(listOf(C.Bg, C.Bg))
            )
    ) {
        Row(
            Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = 12.dp)
                .onFocusChanged { Chrome.navFocused.value = it.hasFocus },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Logo = "switch area": back to the start screen.
            Surface(
                onClick = { Nav.hub() },
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent, focusedContainerColor = Color(0x26FFFFFF),
                    contentColor = Color.White, focusedContentColor = Color.White,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            ) { Box(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) { NexoraLogo(14) } }
            Spacer(Modifier.width(14.dp))
            Row(
                Modifier.focusRestorer(selected),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                mode.tabs.forEach { (screen, label) ->
                    val isSel = screen == current
                    NavText(label, isSel, { Nav.tab(screen) }, if (isSel) Modifier.focusRequester(selected) else Modifier)
                }
            }
            // The now-playing bar gets whatever room is left (its title glides when it doesn't fit).
            Box(Modifier.weight(1f).padding(start = 12.dp), contentAlignment = Alignment.CenterEnd) { MiniPlayer() }
            Spacer(Modifier.width(10.dp))
            NavIcon(Icons.Rounded.Search, "Tìm kiếm", current == Screen.Search) { prepareSearch(mode); Nav.tab(Screen.Search) }
            Spacer(Modifier.width(10.dp))
            NavIcon(Icons.Rounded.Person, "Tài khoản & cài đặt", current == Screen.Settings) { Nav.tab(Screen.Settings) }
        }
    }
}

@Composable
private fun NavText(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(19.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = if (selected) Color.White else C.Text2,
            // NEXORA focus: a quiet violet light, not a white slab.
            focusedContainerColor = Color(0x598055FF), focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        // Text and the selected underline are stacked (the bar sits below the letters, never across them).
        Column(Modifier.padding(horizontal = 12.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp,
                ),
            )
            Spacer(Modifier.height(3.dp))
            Box(Modifier.size(18.dp, 2.dp).background(if (selected) C.Accent else Color.Transparent, RoundedCornerShape(1.dp)))
        }
    }
}

@Composable
private fun NavIcon(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(38.dp),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0x33FFFFFF) else Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(22.dp)) }
    }
}
