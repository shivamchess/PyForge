package dev.pyforge.ide.core.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Precision dark developer workspace palette.
 * Deliberately restrained: obsidian canvas, slate elevated cards,
 * hairline white borders (8-12%), single crisp cyan accent (#22D3EE).
 */
@Immutable
object PyForgePalette {
    val Canvas = Color(0xFF0B0D10)
    val Surface = Color(0xFF13171D)
    val SurfaceElevated = Color(0xFF191F27)
    val SurfacePressed = Color(0xFF1F2630)
    val FrostedBar = Color(0xD910141A)
    val Hairline = Color(0x1AFFFFFF)        // ~10% white
    val HairlineStrong = Color(0x21FFFFFF)  // ~13% white
    val HairlineSubtle = Color(0x12FFFFFF)  // ~7% white

    val TextPrimary = Color(0xFFE8ECF2)
    val TextSecondary = Color(0xFF8A94A6)
    val TextTertiary = Color(0xFF5D6677)

    val Accent = Color(0xFF22D3EE)
    val AccentDim = Color(0xFF0E4A56)
    val AccentSurface = Color(0x1F22D3EE)
    val OnAccent = Color(0xFF051317)

    val Success = Color(0xFF34D399)
    val SuccessSurface = Color(0x1F34D399)
    val Warning = Color(0xFFFBBF24)
    val WarningSurface = Color(0x1FFBBF24)
    val Error = Color(0xFFF87171)
    val ErrorSurface = Color(0x1FF87171)
    val Info = Color(0xFF60A5FA)
    val InfoSurface = Color(0x1F60A5FA)
}

@Immutable
object PyForgeMotion {
    fun <T> crispSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    fun <T> tactileSpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow,
    )
}

val JetBrainsMonoFamily: FontFamily = FontFamily(
    Font(R.font.jetbrainsmono_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.jetbrainsmono_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.jetbrainsmono_medium, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.jetbrainsmono_bold, FontWeight.Bold, FontStyle.Normal),
)

val LocalMonoFont = staticCompositionLocalOf { JetBrainsMonoFamily }

private val PyForgeColorScheme = darkColorScheme(
    primary = PyForgePalette.Accent,
    onPrimary = PyForgePalette.OnAccent,
    primaryContainer = PyForgePalette.AccentDim,
    onPrimaryContainer = PyForgePalette.Accent,
    secondary = PyForgePalette.TextSecondary,
    onSecondary = PyForgePalette.Canvas,
    secondaryContainer = PyForgePalette.SurfaceElevated,
    onSecondaryContainer = PyForgePalette.TextPrimary,
    tertiary = PyForgePalette.Success,
    onTertiary = PyForgePalette.OnAccent,
    background = PyForgePalette.Canvas,
    onBackground = PyForgePalette.TextPrimary,
    surface = PyForgePalette.Surface,
    onSurface = PyForgePalette.TextPrimary,
    surfaceVariant = PyForgePalette.SurfaceElevated,
    onSurfaceVariant = PyForgePalette.TextSecondary,
    surfaceContainerLowest = PyForgePalette.Canvas,
    surfaceContainerLow = PyForgePalette.Surface,
    surfaceContainer = PyForgePalette.Surface,
    surfaceContainerHigh = PyForgePalette.SurfaceElevated,
    surfaceContainerHighest = PyForgePalette.SurfacePressed,
    outline = PyForgePalette.HairlineStrong,
    outlineVariant = PyForgePalette.Hairline,
    error = PyForgePalette.Error,
    onError = PyForgePalette.Canvas,
    errorContainer = PyForgePalette.ErrorSurface,
    onErrorContainer = PyForgePalette.Error,
)

private val PyForgeTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp,
        color = PyForgePalette.TextPrimary,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp,
        color = PyForgePalette.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp,
        color = PyForgePalette.TextPrimary,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = PyForgePalette.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = PyForgePalette.TextPrimary,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = PyForgePalette.TextSecondary,
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
        color = PyForgePalette.TextSecondary,
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.3.sp,
        color = PyForgePalette.TextTertiary,
    ),
)

@Composable
fun PyForgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PyForgeColorScheme,
        typography = PyForgeTypography,
        content = content,
    )
}
