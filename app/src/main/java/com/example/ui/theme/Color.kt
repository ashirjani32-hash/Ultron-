package com.example.ui.theme

import androidx.compose.ui.graphics.Color

val ObsidianVoid = Color(0xFF06080D)
val ObsidianSurface = Color(0xFF0C1018)
val ObsidianSurfaceLow = Color(0xFF101520)
val ObsidianSurfaceElevated = Color(0xFF141B29)
val ObsidianSurfaceHigh = Color(0xFF1C2536)
val ObsidianSurfaceHighest = Color(0xFF232E42)

val TacticalTextPrimary = Color(0xFFF1F5FB)
val TacticalTextSecondary = Color(0xFF9AA7BD)
val TacticalOutline = Color(0xFF2A364E)
val TacticalOutlineVariant = Color(0xFF1B2334)

val UltronCrimson = Color(0xFFFF1F43)
val UltronArcCyan = Color(0xFF00E5FF)
val UltronSentryAmber = Color(0xFFFFB300)
val UltronMatrixEmerald = Color(0xFF00E676)
val UltronCerebroViolet = Color(0xFFB388FF)
val UltronCobaltLink = Color(0xFF2979FF)

val StatusNominal = Color(0xFF00E676)
val StatusCaution = Color(0xFFFFB300)
val StatusCritical = Color(0xFFFF3B5C)
val StatusInfo = Color(0xFF00E5FF)

data class AccentPreset(
    val id: String,
    val label: String,
    val hex: String,
    val color: Color,
    val secondaryColor: Color
)

val TacticalAccentPresets = listOf(
    AccentPreset("CRIMSON", "Crimson Core", "#FF1F43", UltronCrimson, Color(0xFFFF6B81)),
    AccentPreset("CYAN", "Arc Cyan", "#00E5FF", UltronArcCyan, Color(0xFF69F0AE)),
    AccentPreset("AMBER", "Sentry Amber", "#FFB300", UltronSentryAmber, Color(0xFFFFD54F)),
    AccentPreset("EMERALD", "Matrix Emerald", "#00E676", UltronMatrixEmerald, Color(0xFF00E5FF)),
    AccentPreset("VIOLET", "Cerebro Violet", "#B388FF", UltronCerebroViolet, Color(0xFF82B1FF)),
    AccentPreset("COBALT", "Cobalt Link", "#2979FF", UltronCobaltLink, Color(0xFF40C4FF))
)

fun parseHexColor(hex: String, fallback: Color = UltronCrimson): Color {
    return try {
        val cleaned = hex.trim().removePrefix("#")
        val parsed = cleaned.toLong(16)
        when (cleaned.length) {
            6 -> Color(0xFF000000L or parsed)
            8 -> Color(parsed)
            else -> fallback
        }
    } catch (_: Exception) {
        fallback
    }
}
