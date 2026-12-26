@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package lb.kiral.qayd.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import lb.kiral.qayd.R

/** Dark is the app's own look; pure black is for the OLED screens; light is for a bright counter. */
enum class ThemeMode { DARK, OLED, LIGHT }

/**
 * The colours of one theme. One mint accent carries every action, every payment and every remaining
 * figure; the lira keeps a warm sand tone of its own, and a debt is a muted clay, never the red of an
 * error, so the two currencies and the two directions stay apart without a second accent.
 */
data class QaydColors(
    val bg: Color,
    val glow: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val glass: Color,
    val hairline: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val mint: Color,
    val mintInk: Color,
    val mintSoft: Color,
    val sand: Color,
    val clay: Color,
    val danger: Color,
    val light: Boolean
)

private val DarkColors = QaydColors(
    bg = Color(0xFF08090B),
    glow = Color(0xFF0F2A22),
    surface = Color(0xFF101317),
    surfaceHigh = Color(0xFF181D23),
    glass = Color(0xFF101317),
    hairline = Color(0x1FFFFFFF),
    text = Color(0xFFEAF1EE),
    muted = Color(0xFF94A39D),
    faint = Color(0xFF5E6B67),
    mint = Color(0xFF3BE39B),
    mintInk = Color(0xFF04150E),
    mintSoft = Color(0x243BE39B),
    sand = Color(0xFFE8DCC4),
    clay = Color(0xFFD0866E),
    danger = Color(0xFFFF6B6B),
    light = false
)

private val OledColors = DarkColors.copy(
    bg = Color(0xFF000000),
    glow = Color(0xFF071410),
    surface = Color(0xFF07090A),
    surfaceHigh = Color(0xFF0F1214),
    glass = Color(0xFF07090A)
)

private val LightColors = QaydColors(
    bg = Color(0xFFF1F5F3),
    glow = Color(0xFFDDF3E8),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFF5F9F7),
    glass = Color(0xFFFFFFFF),
    hairline = Color(0x14000000),
    text = Color(0xFF0A1512),
    muted = Color(0xFF5A6B65),
    faint = Color(0xFF8B9A94),
    mint = Color(0xFF0FA96F),
    mintInk = Color(0xFFFFFFFF),
    mintSoft = Color(0x1A0FA96F),
    sand = Color(0xFF8A6A28),
    clay = Color(0xFFA85C43),
    danger = Color(0xFFC0392B),
    light = true
)

val LocalQaydColors = staticCompositionLocalOf { DarkColors }

object Qayd {
    val colors: QaydColors
        @Composable get() = LocalQaydColors.current
}

/** Cairo for the interface; every figure is set with tabular figures so amounts line up. */
val Cairo = FontFamily(
    Font(R.font.cairo, FontWeight.Normal),
    Font(R.font.cairo_bold, FontWeight.Bold)
)

object Type {
    val hero = TextStyle(fontFamily = Cairo, fontSize = 42.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", letterSpacing = (-1).sp)
    val display = TextStyle(fontFamily = Cairo, fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", letterSpacing = (-0.5).sp)
    val headline = TextStyle(fontFamily = Cairo, fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
    val title = TextStyle(fontFamily = Cairo, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
    val row = TextStyle(fontFamily = Cairo, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
    val body = TextStyle(fontFamily = Cairo, fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal)
    val label = TextStyle(fontFamily = Cairo, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
    val small = TextStyle(fontFamily = Cairo, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
    val amount = TextStyle(fontFamily = Cairo, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
    val amountSmall = TextStyle(fontFamily = Cairo, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
    val keypad = TextStyle(fontFamily = Cairo, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
}

private val QaydTypography = Typography(
    headlineLarge = Type.headline,
    headlineMedium = Type.title,
    headlineSmall = Type.row,
    titleLarge = Type.title,
    titleMedium = Type.row,
    titleSmall = Type.label,
    bodyLarge = Type.body,
    bodyMedium = Type.body,
    bodySmall = Type.label,
    labelLarge = Type.label,
    labelMedium = Type.small,
    labelSmall = Type.small
)

@Composable
fun QaydTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val colors = when (mode) {
        ThemeMode.DARK -> DarkColors
        ThemeMode.OLED -> OledColors
        ThemeMode.LIGHT -> LightColors
    }
    val scheme = if (colors.light) {
        lightColorScheme(
            primary = colors.mint,
            onPrimary = colors.mintInk,
            background = colors.bg,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.surfaceHigh,
            onSurfaceVariant = colors.muted,
            outline = colors.hairline,
            error = colors.danger
        )
    } else {
        darkColorScheme(
            primary = colors.mint,
            onPrimary = colors.mintInk,
            background = colors.bg,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.surfaceHigh,
            onSurfaceVariant = colors.muted,
            outline = colors.hairline,
            error = colors.danger
        )
    }
    CompositionLocalProvider(
        LocalQaydColors provides colors,
        LocalLayoutDirection provides LayoutDirection.Rtl
    ) {
        MaterialTheme(colorScheme = scheme, typography = QaydTypography, content = content)
    }
}
