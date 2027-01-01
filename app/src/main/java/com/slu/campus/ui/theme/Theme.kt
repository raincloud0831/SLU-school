package com.slu.campus.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.ThemePalette

/** Current appearance configuration for the whole app; defaults keep the historical look untouched. */
val LocalAppearanceConfig = compositionLocalOf { AppearanceConfig() }

private val LightColors = lightColorScheme(
    primary = Color(0xFF1F54D8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF0B2A78),
    secondary = Color(0xFFD9661F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE4D2),
    onSecondaryContainer = Color(0xFF572100),
    tertiary = Color(0xFF0B836A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC8F3E7),
    onTertiaryContainer = Color(0xFF00382D),
    background = Color(0xFFF3F6FB),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFECF1F9),
    onSurfaceVariant = Color(0xFF58647A),
    outline = Color(0xFFC2CCDC),
    outlineVariant = Color(0xFFDFE6F2),
    error = Color(0xFFC93848),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD9),
    onErrorContainer = Color(0xFF410008),
    surfaceTint = Color(0xFF1F54D8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFE),
    surfaceContainer = Color(0xFFF0F4FA),
    surfaceContainerHigh = Color(0xFFE8EEF8),
    surfaceContainerHighest = Color(0xFFE1E8F4),
    inverseSurface = Color(0xFF1F2736),
    inverseOnSurface = Color(0xFFF1F5FC),
    inversePrimary = Color(0xFFAFC6FF),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAFC6FF),
    onPrimary = Color(0xFF0B2A64),
    primaryContainer = Color(0xFF1B3F93),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFFFFB783),
    onSecondary = Color(0xFF4A2000),
    secondaryContainer = Color(0xFF6A3410),
    onSecondaryContainer = Color(0xFFFFDCC7),
    tertiary = Color(0xFF6FD8BE),
    onTertiary = Color(0xFF00382D),
    tertiaryContainer = Color(0xFF0B5C4B),
    onTertiaryContainer = Color(0xFFC8F3E7),
    background = Color(0xFF0A0F1A),
    onBackground = Color(0xFFE8EDF6),
    surface = Color(0xFF121926),
    onSurface = Color(0xFFE8EDF6),
    surfaceVariant = Color(0xFF1A2333),
    onSurfaceVariant = Color(0xFFA2AEC4),
    outline = Color(0xFF47556B),
    outlineVariant = Color(0xFF253145),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceTint = Color(0xFFAFC6FF),
    surfaceContainerLowest = Color(0xFF080C15),
    surfaceContainerLow = Color(0xFF101622),
    surfaceContainer = Color(0xFF151D2B),
    surfaceContainerHigh = Color(0xFF1C2536),
    surfaceContainerHighest = Color(0xFF253044),
    inverseSurface = Color(0xFFE8EDF6),
    inverseOnSurface = Color(0xFF1F2736),
    inversePrimary = Color(0xFF1F54D8),
    scrim = Color(0xFF000000),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private data class PresetColors(
    val primary: Long,
    val onPrimary: Long,
    val primaryContainer: Long,
    val onPrimaryContainer: Long,
    val secondary: Long,
    val onSecondary: Long,
    val secondaryContainer: Long,
    val onSecondaryContainer: Long,
    val background: Long,
    val surface: Long,
    val onSurface: Long,
    val surfaceVariant: Long,
    val onSurfaceVariant: Long,
    val outline: Long,
    val outlineVariant: Long,
    val inversePrimary: Long,
)

private fun makePresetScheme(dark: Boolean, c: PresetColors): ColorScheme {
    val base = if (dark) DarkColors else LightColors
    val bg = Color(c.background)
    val surface = Color(c.surface)
    val primary = Color(c.primary)
    return base.copy(
        primary = primary,
        onPrimary = Color(c.onPrimary),
        primaryContainer = Color(c.primaryContainer),
        onPrimaryContainer = Color(c.onPrimaryContainer),
        secondary = Color(c.secondary),
        onSecondary = Color(c.onSecondary),
        secondaryContainer = Color(c.secondaryContainer),
        onSecondaryContainer = Color(c.onSecondaryContainer),
        background = bg,
        onBackground = Color(c.onSurface),
        surface = surface,
        onSurface = Color(c.onSurface),
        surfaceVariant = Color(c.surfaceVariant),
        onSurfaceVariant = Color(c.onSurfaceVariant),
        outline = Color(c.outline),
        outlineVariant = Color(c.outlineVariant),
        surfaceTint = primary,
        inversePrimary = Color(c.inversePrimary),
        surfaceContainerLowest = if (dark) bg else surface,
        surfaceContainerLow = if (dark) lerp(bg, surface, 0.35f) else lerp(bg, surface, 0.48f),
        surfaceContainer = if (dark) lerp(bg, surface, 0.60f) else lerp(bg, primary, 0.022f),
        surfaceContainerHigh = if (dark) lerp(bg, surface, 0.80f) else lerp(bg, primary, 0.05f),
        surfaceContainerHighest = if (dark) lerp(bg, primary, 0.13f) else lerp(bg, primary, 0.08f),
    )
}

private val emeraldLight = PresetColors(
    0xFF0B6F5B, 0xFFFFFFFF, 0xFFC8F3E7, 0xFF00382D,
    0xFF9A5B16, 0xFFFFFFFF, 0xFFFFE0BB, 0xFF3C2200,
    0xFFF2F8F5, 0xFFFFFFFF, 0xFF14211D, 0xFFE4F0EC, 0xFF4D625B,
    0xFF82968F, 0xFFD2E1DC, 0xFF7ADDC4,
)

private val emeraldDark = PresetColors(
    0xFF6FD8BE, 0xFF00382D, 0xFF0B5C4B, 0xFFC8F3E7,
    0xFFFFB77A, 0xFF4A2500, 0xFF5F3712, 0xFFFFDCC0,
    0xFF081411, 0xFF101D19, 0xFFE4F2ED, 0xFF1B2C26, 0xFFA2BFB5,
    0xFF516B62, 0xFF223C34, 0xFF0B6F5B,
)

private val coralLight = PresetColors(
    0xFFB54A10, 0xFFFFFFFF, 0xFFFFDCC7, 0xFF4A1D00,
    0xFF0B7467, 0xFFFFFFFF, 0xFFBEEEE4, 0xFF00382F,
    0xFFFCF6F1, 0xFFFFFFFF, 0xFF221811, 0xFFF3E8DE, 0xFF665447,
    0xFF948172, 0xFFECDDD0, 0xFFFFB68A,
)

private val coralDark = PresetColors(
    0xFFFFB783, 0xFF4A2000, 0xFF7A3A0E, 0xFFFFDCC7,
    0xFF6FD8BE, 0xFF00382D, 0xFF0B5C4B, 0xFFC8F3E7,
    0xFF140E0A, 0xFF1F1610, 0xFFF3E7DE, 0xFF2C221B, 0xFFC2B0A4,
    0xFF7C685B, 0xFF47362B, 0xFFB54A10,
)

private val irisLight = PresetColors(
    0xFF5439C7, 0xFFFFFFFF, 0xFFE6DEFF, 0xFF240C6B,
    0xFF0B6F82, 0xFFFFFFFF, 0xFFBDEAF3, 0xFF00363F,
    0xFFF6F4FD, 0xFFFFFFFF, 0xFF1B1530, 0xFFECE8F8, 0xFF5D5673,
    0xFF8D86A6, 0xFFE3DDF3, 0xFFCBBDFF,
)

private val irisDark = PresetColors(
    0xFFC8B9FF, 0xFF2D1575, 0xFF46329A, 0xFFE6DEFF,
    0xFF7DD8EA, 0xFF003640, 0xFF00566A, 0xFFBDEAF3,
    0xFF0E0B1A, 0xFF171327, 0xFFEBE5F8, 0xFF24203A, 0xFFB0A9C9,
    0xFF6B6385, 0xFF39334D, 0xFF5439C7,
)

private val roseLight = PresetColors(
    0xFFAF2D50, 0xFFFFFFFF, 0xFFFFD9DF, 0xFF4A0018,
    0xFF0B6F73, 0xFFFFFFFF, 0xFFBDECEF, 0xFF00363A,
    0xFFFFF5F6, 0xFFFFFFFF, 0xFF26161B, 0xFFF8E7EA, 0xFF6A5158,
    0xFF9B8088, 0xFFF2DDE1, 0xFFFFB1C0,
)

private val roseDark = PresetColors(
    0xFFFFB1C0, 0xFF5F0F2B, 0xFF7B1F3C, 0xFFFFD9DF,
    0xFF7DD8DC, 0xFF003639, 0xFF00575B, 0xFFBDECEF,
    0xFF160B0F, 0xFF211319, 0xFFF7E5E9, 0xFF302127, 0xFFC8ABB4,
    0xFF816873, 0xFF4B323B, 0xFFAF2D50,
)

private val slateLight = PresetColors(
    0xFF334155, 0xFFFFFFFF, 0xFFDCE4EE, 0xFF16202F,
    0xFF8A5A16, 0xFFFFFFFF, 0xFFFFE0B5, 0xFF402700,
    0xFFF5F6F8, 0xFFFFFFFF, 0xFF1A202B, 0xFFE9ECF1, 0xFF566070,
    0xFF8994A3, 0xFFDCE1E8, 0xFFCBD5E1,
)

private val slateDark = PresetColors(
    0xFFCBD5E1, 0xFF1F2937, 0xFF3B4B60, 0xFFE2E8F0,
    0xFFF0B77E, 0xFF4A2500, 0xFF5F3712, 0xFFFFDCC0,
    0xFF0C1118, 0xFF141B24, 0xFFE6EBF2, 0xFF1E2733, 0xFFA6B1C2,
    0xFF5B687A, 0xFF2B3746, 0xFF334155,
)

private fun presetScheme(palette: ThemePalette, dark: Boolean): ColorScheme {
    if (palette == ThemePalette.COBALT || palette == ThemePalette.DYNAMIC) {
        return if (dark) DarkColors else LightColors
    }
    val colors = if (dark) {
        when (palette) {
            ThemePalette.EMERALD -> emeraldDark
            ThemePalette.CORAL -> coralDark
            ThemePalette.IRIS -> irisDark
            ThemePalette.ROSE -> roseDark
            ThemePalette.SLATE -> slateDark
            else -> emeraldDark
        }
    } else {
        when (palette) {
            ThemePalette.EMERALD -> emeraldLight
            ThemePalette.CORAL -> coralLight
            ThemePalette.IRIS -> irisLight
            ThemePalette.ROSE -> roseLight
            ThemePalette.SLATE -> slateLight
            else -> emeraldLight
        }
    }
    return makePresetScheme(dark, colors)
}

@Composable
fun SLUCampusTheme(
    darkTheme: Boolean,
    appearance: AppearanceConfig = AppearanceConfig(),
    content: @Composable () -> Unit,
) {
    val normalizedAppearance = remember(appearance) { appearance.normalized() }
    val context = LocalContext.current
    val view = LocalView.current
    val palette = normalizedAppearance.palette
    val colorScheme = remember(palette, darkTheme, context, LocalConfiguration.current) {
        if (palette == ThemePalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else presetScheme(palette, darkTheme)
    }
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    // Transparent scaffolds cannot derive a content colour from their container.
    CompositionLocalProvider(
        LocalAppearanceConfig provides normalizedAppearance,
        LocalContentColor provides colorScheme.onSurface,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
