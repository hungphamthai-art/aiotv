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

/** NEXORA design tokens (Dark Fantasy × Cinematic). */
object C {
    val Bg = Color(0xFF08090D)
    val Surface = Color(0xFF101019)
    val Surface2 = Color(0xFF171725)
    /** Borders (#292638). */
    val Line = Color(0xFF292638)
    val Text = Color(0xFFF5F3FA)
    val Text2 = Color(0xFFA9A8B8)
    val Text3 = Color(0xFF8A889B)
    val Red = Color(0xFFE5243B)
    val Violet = Color(0xFF8055FF)
    val Violet2 = Color(0xFFA78BFA)
    val Silver = Color(0xFFC5CAD5)
    val Ice = Color(0xFF9BD3FF)
    val Blue = Color(0xFF2E8BFF)
    /** Quiet label colour (was a bright cyan; spec: no neon). */
    val Cyan = Color(0xFFC9CCD6)
    val Accent = Violet
    val Live = Color(0xFFE5243B)
    /** Accent gradient: deep violet → arcane purple → icy blue. */
    val brand = Brush.horizontalGradient(listOf(Color(0xFF5B34E0), Color(0xFF8055FF), Color(0xFF9BD3FF)))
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
