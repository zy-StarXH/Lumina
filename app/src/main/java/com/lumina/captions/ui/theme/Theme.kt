package com.lumina.captions.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    val gradientStart: Color,
    val gradientMid: Color,
    val gradientEnd: Color,
    val onGradient: Color,
    val glassHighlight: Color,
    val glassShade: Color,
)

val LocalLuminaExtra = staticCompositionLocalOf {
    LuminaExtraColors(
        dark = true,
        success = Color(0xFF34D399),
        warning = Color(0xFFFBBF24),
        info = Color(0xFF67E8F9),
        gradientStart = Color(0xFF67E8F9),
        gradientMid = Color(0xFF818CF8),
        gradientEnd = Color(0xFFC084FC),
        onGradient = Color(0xFF06131C),
        glassHighlight = Color.White,
        glassShade = Color.White,
    )
}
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

private val DarkColors = darkColorScheme(
    primary = Color(0xFF67E8F9),
    onPrimary = Color(0xFF05202A),
    primaryContainer = Color(0xFF164E63),
    onPrimaryContainer = Color(0xFFCFFAFE),
    secondary = Color(0xFFA78BFA),
    onSecondary = Color(0xFF1B0B3A),
    secondaryContainer = Color(0xFF3B2A72),
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = Color(0xFFF472B6),
    onTertiary = Color(0xFF3B0A24),
    background = Color(0xFF070B18),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF10162C),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1B2440),
    onSurfaceVariant = Color(0xFFB6C2DE),
    outline = Color(0xFF6B7A9C),
    outlineVariant = Color(0xFF2E3A5C),
    error = Color(0xFFFB7185),
    onError = Color(0xFF3B0714),
    scrim = Color(0xFF02040A),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0891B2),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFFAFE),
    onPrimaryContainer = Color(0xFF083344),
    secondary = Color(0xFF7C3AED),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF2E1065),
    tertiary = Color(0xFFDB2777),
    onTertiary = Color.White,
    background = Color(0xFFF1F5FF),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE3E9F6),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFF7C8BA5),
    outlineVariant = Color(0xFFC7D2E5),
    error = Color(0xFFDC2626),
    onError = Color.White,
    scrim = Color(0xFF0F172A),
)

private val baseFont = FontFamily.SansSerif

private val LuminaTypography = Typography(
    displayLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = (-0.8).sp),
    displayMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.6).sp),
    displaySmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp),
    headlineLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 27.sp),
    titleLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = baseFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp),
)

private val DarkExtra = LuminaExtraColors(
    dark = true,
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    info = Color(0xFF67E8F9),
    gradientStart = Color(0xFF67E8F9),
    gradientMid = Color(0xFF818CF8),
    gradientEnd = Color(0xFFC084FC),
    onGradient = Color(0xFF06131C),
    glassHighlight = Color.White,
    glassShade = Color.White,
)

private val LightExtra = LuminaExtraColors(
    dark = false,
    success = Color(0xFF059669),
    warning = Color(0xFFB45309),
    info = Color(0xFF0284C7),
    gradientStart = Color(0xFF0891B2),
    gradientMid = Color(0xFF6366F1),
    gradientEnd = Color(0xFFA855F7),
    onGradient = Color.White,
    glassHighlight = Color.White,
    glassShade = Color(0xFFE2E8F5),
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

/**
 * Full-screen static liquid-glass backdrop: deep navy gradient with soft colour blooms.
 * Static on purpose (battery + no 60 fps full-screen redraws); motion lives in interactive
 * highlights, waveform, shimmer and card transitions.
 */
@Composable
fun LiquidBackground(modifier: Modifier = Modifier) {
    val extra = LocalLuminaExtra.current
    val dark = extra.dark
    Canvas(modifier.fillMaxSize()) {
        if (dark) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF050814), Color(0xFF0A1024), Color(0xFF0B0A1E))))
        } else {
            drawRect(Brush.verticalGradient(listOf(Color(0xFFF4F8FF), Color(0xFFEEF0FF), Color(0xFFF7F1FF))))
        }
        val w = size.width
        val h = size.height
        if (dark) {
            drawBloom(Offset(w * 0.10f, h * 0.08f), w * 0.85f, Color(0xFF1D4ED8).copy(alpha = 0.34f))
            drawBloom(Offset(w * 0.95f, h * 0.24f), w * 0.80f, Color(0xFF7C3AED).copy(alpha = 0.30f))
            drawBloom(Offset(w * 0.12f, h * 0.62f), w * 0.70f, Color(0xFF0E7490).copy(alpha = 0.22f))
            drawBloom(Offset(w * 0.90f, h * 0.92f), w * 0.75f, Color(0xFFBE185D).copy(alpha = 0.16f))
            drawBloom(Offset(w * 0.50f, h * 0.42f), w * 0.65f, Color(0xFF312E81).copy(alpha = 0.20f))
        } else {
            drawBloom(Offset(w * 0.05f, h * 0.06f), w * 0.85f, Color(0xFFBAE6FD).copy(alpha = 0.55f))
            drawBloom(Offset(w * 0.98f, h * 0.22f), w * 0.80f, Color(0xFFDDD6FE).copy(alpha = 0.60f))
            drawBloom(Offset(w * 0.10f, h * 0.66f), w * 0.70f, Color(0xFFCFFAFE).copy(alpha = 0.50f))
            drawBloom(Offset(w * 0.92f, h * 0.94f), w * 0.75f, Color(0xFFFBCFE8).copy(alpha = 0.42f))
        }
    }
}

private fun DrawScope.drawBloom(center: Offset, radius: Float, color: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color, color.copy(alpha = color.alpha * 0.45f), Color.Transparent),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

/** Reusable translucent panel brushes shared by custom glass surfaces. */
object GlassBrushes {
    fun cardTop(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.78f)
    fun cardBottom(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.045f) else Color.White.copy(alpha = 0.48f)
    fun borderStart(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.95f)
    fun borderEnd(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.35f)
    fun dialogSurface(dark: Boolean): Color = if (dark) Color(0xFF0F1630).copy(alpha = 0.96f) else Color(0xFFF8FAFF).copy(alpha = 0.97f)
}
