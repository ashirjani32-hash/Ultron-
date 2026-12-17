package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

@Immutable
data class UltronTacticalPalette(
    val accent: Color = UltronCrimson,
    val accentGlow: Color = UltronCrimson.copy(alpha = 0.35f),
    val nominal: Color = StatusNominal,
    val caution: Color = StatusCaution,
    val critical: Color = StatusCritical,
    val info: Color = StatusInfo
)

val LocalUltronPalette = staticCompositionLocalOf { UltronTacticalPalette() }

val UltronShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun UltronAITheme(
    accentHex: String = "#FF1F43",
    content: @Composable () -> Unit
) {
    val accentColor = parseHexColor(accentHex, UltronCrimson)
    val secondaryColor = TacticalAccentPresets
        .firstOrNull { it.hex.equals(accentHex, ignoreCase = true) }
        ?.secondaryColor ?: UltronArcCyan

    val onPrimaryColor = if (accentColor.luminance() > 0.45f) ObsidianVoid else TacticalTextPrimary

    val colorScheme = darkColorScheme(
        primary = accentColor,
        onPrimary = onPrimaryColor,
        primaryContainer = accentColor.copy(alpha = 0.18f),
        onPrimaryContainer = accentColor,
        secondary = secondaryColor,
        onSecondary = ObsidianVoid,
        secondaryContainer = secondaryColor.copy(alpha = 0.16f),
        onSecondaryContainer = secondaryColor,
        tertiary = UltronCerebroViolet,
        onTertiary = ObsidianVoid,
        tertiaryContainer = UltronCerebroViolet.copy(alpha = 0.16f),
        onTertiaryContainer = UltronCerebroViolet,
        background = ObsidianVoid,
        onBackground = TacticalTextPrimary,
        surface = ObsidianSurface,
        onSurface = TacticalTextPrimary,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = TacticalTextSecondary,
        surfaceContainerLowest = ObsidianVoid,
        surfaceContainerLow = ObsidianSurfaceLow,
        surfaceContainer = ObsidianSurfaceElevated,
        surfaceContainerHigh = ObsidianSurfaceHigh,
        surfaceContainerHighest = ObsidianSurfaceHighest,
        outline = TacticalOutline,
        outlineVariant = TacticalOutlineVariant,
        error = StatusCritical,
        onError = TacticalTextPrimary,
        errorContainer = StatusCritical.copy(alpha = 0.20f),
        onErrorContainer = StatusCritical
    )

    val tacticalPalette = UltronTacticalPalette(
        accent = accentColor,
        accentGlow = accentColor.copy(alpha = 0.32f),
        nominal = StatusNominal,
        caution = StatusCaution,
        critical = StatusCritical,
        info = StatusInfo
    )

    CompositionLocalProvider(LocalUltronPalette provides tacticalPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = UltronTypography,
            shapes = UltronShapes,
            content = content
        )
    }
}
