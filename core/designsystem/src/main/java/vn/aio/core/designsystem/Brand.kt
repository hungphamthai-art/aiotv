package vn.aio.core.designsystem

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
import kotlin.math.cos
import kotlin.math.sin

private val LogoRed1 = Color(0xFFFF4554)
private val LogoRed2 = Color(0xFFC70D29)

/**
 * The AIO TV emblem: an open ring ("all in one"), a red accent dot in the gap and a rounded red
 * play triangle. Drawn as vectors, so it is sharp at 1080p and 4K.
 */
@Composable
fun AioEmblem(size: Dp) {
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val lw = r * 0.16f
        val rr = r - lw / 2
        drawArc(
            brush = Brush.linearGradient(listOf(Color.White, Color(0xFFC7CCD8)), c - Offset(r, r), c + Offset(r, r)),
            startAngle = -20f, sweepAngle = 305f, useCenter = false,
            topLeft = c - Offset(rr, rr), size = Size(rr * 2, rr * 2),
            style = Stroke(width = lw, cap = StrokeCap.Round),
        )
        val a = Math.toRadians((-20 + 305 + 27).toDouble())
        drawCircle(LogoRed1, lw * 0.62f, Offset(c.x + rr * cos(a).toFloat(), c.y + rr * sin(a).toFloat()))
        val t = r * 0.5f; val px = c.x + t * 0.12f
        val p = listOf(Offset(px - t * 0.55f, c.y - t * 0.78f), Offset(px + t * 0.85f, c.y), Offset(px - t * 0.55f, c.y + t * 0.78f))
        val rad = t * 0.26f
        fun towards(a: Offset, b: Offset, d: Float): Offset { val v = b - a; return a + v * (d / v.getDistance()) }
        val path = Path()
        for (i in p.indices) {
            val p0 = p[(i + 2) % 3]; val p1 = p[i]; val p2 = p[(i + 1) % 3]
            val s = towards(p1, p0, rad); val e = towards(p1, p2, rad)
            if (i == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y)
            path.quadraticTo(p1.x, p1.y, e.x, e.y)
        }
        path.close()
        drawPath(path, Brush.linearGradient(listOf(LogoRed1, LogoRed2), p[0], p[2] + Offset(t * 1.4f, 0f)))
    }
}

/** Emblem + "AIO TV" wordmark (white AIO, grey TV), as on the launcher banner. */
@Composable
fun AioWordmark(size: Int = 24) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AioEmblem((size * 1.35f).dp)
        Spacer(Modifier.width((size * 0.4f).dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Black)) { append("AIO") }
                withStyle(SpanStyle(color = Color(0xFF9EA3B3), fontWeight = FontWeight.Medium, letterSpacing = (size * 0.04f).sp)) { append(" TV") }
            },
            style = MaterialTheme.typography.headlineLarge.copy(fontFamily = InterDisplay, fontSize = size.sp, letterSpacing = (-0.4).sp),
        )
    }
}

