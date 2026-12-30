package app.flint.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
data class Palette(
    val bg: Color,
    val card: Color,
    val ink: Color,
    val sub: Color,
    val line: Color,
    /** 火花橙：选中、正在播放、图表。文字上用 sparkText，保证看得清 */
    val spark: Color,
    val sparkText: Color,
    val dark: Boolean,
)

private val Light = Palette(
    bg = Color(0xFFF1F1F3), card = Color.White, ink = Color(0xFF15161A), sub = Color(0xFF6E7078),
    line = Color(0xFFE4E4E8), spark = Color(0xFFFF5A2C), sparkText = Color(0xFFC93A10), dark = false,
)
private val Dark = Palette(
    bg = Color(0xFF101013), card = Color(0xFF1C1C21), ink = Color(0xFFF3F3F5), sub = Color(0xFF9C9EA8),
    line = Color(0xFF2B2B32), spark = Color(0xFFFF6A3F), sparkText = Color(0xFFFF8A66), dark = true,
)

private val LocalPalette = staticCompositionLocalOf { Light }

object T {
    val c @Composable get() = LocalPalette.current
    val huge = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp)
    val title = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
    val item = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontSize = 15.sp, lineHeight = 21.sp)
    val small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable
fun FlintTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.spark, onPrimary = Color.White, background = p.bg, onBackground = p.ink,
        surface = p.card, onSurface = p.ink, onSurfaceVariant = p.sub, outline = p.line,
        surfaceContainerLow = p.bg, surfaceContainerHigh = p.card, error = p.sparkText,
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalPalette provides p, content = content)
    }
}
