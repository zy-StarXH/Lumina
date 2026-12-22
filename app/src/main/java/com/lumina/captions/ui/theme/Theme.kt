package com.lumina.captions.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.lumina.captions.domain.model.PerformanceMode
import com.lumina.captions.domain.model.ThemeMode

@Immutable
data class LuminaExtraColors(
    val dark: Boolean,
    val success: Color,
    val warning: Color,
    val info: Color,
    /** Monochrome primary fill: white in dark mode, black in light mode. */
    val gradientStart: Color,
    val gradientMid: Color,
    val gradientEnd: Color,
    /** Content color on top of the monochrome primary fill. */
    val onGradient: Color,
    val glassHighlight: Color,
    val glassShade: Color,
)

private val DarkExtra = LuminaExtraColors(
    dark = true,
    success = Color(0xFF30D158),
    warning = Color(0xFFFF9F0A),
    info = Color(0xFF0A84FF),
    gradientStart = Color(0xFFFFFFFF),
    gradientMid = Color(0xFFFFFFFF),
    gradientEnd = Color(0xFFE5E5EA),
    onGradient = Color(0xFF000000),
    glassHighlight = Color(0xFFFFFFFF),
    glassShade = Color(0xFF1C1C1E),
)

private val LightExtra = LuminaExtraColors(
    dark = false,
    success = Color(0xFF34C759),
    warning = Color(0xFFFF9500),
    info = Color(0xFF007AFF),
    gradientStart = Color(0xFF000000),
    gradientMid = Color(0xFF000000),
    gradientEnd = Color(0xFF1C1C1E),
    onGradient = Color(0xFFFFFFFF),
    glassHighlight = Color(0xFF000000),
    glassShade = Color(0xFFF2F2F7),
)

val LocalLuminaExtra = staticCompositionLocalOf { DarkExtra }
val LocalReduceMotion = staticCompositionLocalOf { false }
val LocalPowerSaver = staticCompositionLocalOf { false }
val LocalHapticsEnabled = staticCompositionLocalOf { true }

object LuminaTheme {
    val extra: LuminaExtraColors
        @Composable get() = LocalLuminaExtra.current
    val reduceMotion: Boolean
        @Composable get() = LocalReduceMotion.current
    val powerSaver: Boolean
        @Composable get() = LocalPowerSaver.current
}

/** Apple-like system palette: pure black / pure white, neutral grays and a single system-blue accent. */
private val DarkColors = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF0A84FF),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF8E8E93),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF1C1C1E),
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiary = Color(0xFFAEAEB2),
    onTertiary = Color(0xFF000000),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF141416),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFF48484A),
    outlineVariant = Color(0xFF2C2C2E),
    error = Color(0xFFFF453A),
    onError = Color(0xFFFFFFFF),
    scrim = Color(0xFF000000),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF007AFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF007AFF),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF6C6C70),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5E5EA),
    onSecondaryContainer = Color(0xFF000000),
    tertiary = Color(0xFF8E8E93),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFF5F5F7),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0xFF6C6C70),
    outline = Color(0xFFC6C6C8),
    outlineVariant = Color(0xFFE5E5EA),
    error = Color(0xFFFF3B30),
    onError = Color(0xFFFFFFFF),
    scrim = Color(0xFF000000),
)

private val baseFont = FontFamily.SansSerif

private val LuminaTypography = Typography(
    displayLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.4).sp),
    displayMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.3).sp),
    displaySmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.1).sp),
    titleLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp, letterSpacing = (-0.1).sp),
    bodyMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

@Composable
fun LuminaTheme(
    themeMode: ThemeMode,
    reduceMotion: Boolean,
    performanceMode: PerformanceMode,
    hapticsEnabled: Boolean,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }
    val colors = if (dark) DarkColors else LightColors
    val extra = if (dark) DarkExtra else LightExtra
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(
        LocalLuminaExtra provides extra,
        LocalReduceMotion provides reduceMotion,
        LocalPowerSaver provides (performanceMode == PerformanceMode.POWER_SAVER),
        LocalHapticsEnabled provides hapticsEnabled,
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = LuminaTypography,
            content = content,
        )
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Flat pure black / pure white backdrop — no gradient blooms, no glass noise. */
@Composable
fun LiquidBackground(modifier: Modifier = Modifier) {
    val dark = LocalLuminaExtra.current.dark
    androidx.compose.foundation.Canvas(modifier.fillMaxSize()) {
        drawRect(if (dark) Color.Black else Color.White)
    }
}

/** Neutral grouped-surface colors shared by cards, dialogs and navigation chrome. */
object GlassBrushes {
    fun cardTop(dark: Boolean): Color = if (dark) Color(0xFF141416) else Color(0xFFF5F5F7)
    fun cardBottom(dark: Boolean): Color = if (dark) Color(0xFF141416) else Color(0xFFF5F5F7)
    fun borderStart(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    fun borderEnd(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    fun dialogSurface(dark: Boolean): Color = if (dark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
}
