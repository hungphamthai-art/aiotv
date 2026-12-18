package vn.aio.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme

/** AIO TV design tokens (Premium Dark Cinematic). */
object C {
    val Bg = Color(0xFF08090C)
    val Surface = Color(0xFF111318)
    val Surface2 = Color(0xFF181B22)
    val Line = Color(0x22FFFFFF)
    val Text = Color(0xFFFFFFFF)
    val Text2 = Color(0xFFB3B3BC)
    val Text3 = Color(0xFF7A7A86)
    val Red = Color(0xFFE5243B)
    val Violet = Color(0xFF7C5CFF)
    val Blue = Color(0xFF2E8BFF)
    /** Quiet label colour (was a bright cyan; spec: no neon). */
    val Cyan = Color(0xFFC9CCD6)
    val Accent = Red
    val Live = Color(0xFFE5243B)
    val brand = Brush.horizontalGradient(listOf(Color(0xFFE5243B), Color(0xFFB0182B)))
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_semibold, FontWeight.Bold),
)
val InterDisplay = FontFamily(
    Font(R.font.inter_display_extrabold, FontWeight.ExtraBold),
    Font(R.font.inter_display_black, FontWeight.Black),
)

private fun s(size: Int, w: FontWeight = FontWeight.Normal, f: FontFamily = Inter, lh: Int = (size * 1.3).toInt()) =
    TextStyle(fontFamily = f, fontWeight = w, fontSize = size.sp, lineHeight = lh.sp)

private val Type = Typography(
    displayLarge = s(48, FontWeight.ExtraBold, InterDisplay),
    displayMedium = s(40, FontWeight.ExtraBold, InterDisplay),
    displaySmall = s(32, FontWeight.ExtraBold, InterDisplay),
    headlineLarge = s(30, FontWeight.ExtraBold, InterDisplay),
    headlineMedium = s(26, FontWeight.Bold),
    headlineSmall = s(22, FontWeight.Bold),
    titleLarge = s(20, FontWeight.SemiBold),
    titleMedium = s(16, FontWeight.SemiBold),
    titleSmall = s(14, FontWeight.SemiBold),
    bodyLarge = s(16),
    bodyMedium = s(14),
    bodySmall = s(12),
    labelLarge = s(14, FontWeight.Medium),
    labelMedium = s(12, FontWeight.Medium),
    labelSmall = s(11, FontWeight.Medium),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Accent,
            onPrimary = Color.White,
            background = C.Bg,
            onBackground = C.Text,
            surface = C.Surface,
            onSurface = C.Text,
            surfaceVariant = C.Surface2,
            onSurfaceVariant = C.Text2,
            border = C.Line,
        ),
        typography = Type,
        content = content,
    )
}
