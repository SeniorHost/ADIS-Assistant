package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// ==========================================
// TOKENS SEMÁNTICOS - ADIS DESIGN SYSTEM
// ==========================================

// Modo Oscuro (Por defecto)
val DarkAdisBackground = Color(0xFF0B1220)
val DarkAdisSurface = Color(0xFF111A2B)
val DarkAdisSurfaceElevated = Color(0xFF172238)
val DarkAdisBorder = Color(0xFF22304A)
val DarkAdisTextPrimary = Color(0xFFE8EEF7)
val DarkAdisTextSecondary = Color(0xFF9FB0C7)
val DarkAdisTextMuted = Color(0xFF6B7C93)
val DarkAdisPrimary = Color(0xFF3BC9DB)
val DarkAdisOnPrimary = Color(0xFF04202A)
val DarkAdisAccentViolet = Color(0xFF8B7CF6)
val DarkAdisSuccess = Color(0xFF34D399)
val DarkAdisWarning = Color(0xFFFBBF24)
val DarkAdisError = Color(0xFFF87171)

// Modo Claro
val LightAdisBackground = Color(0xFFF5F8FC)
val LightAdisSurface = Color(0xFFFFFFFF)
val LightAdisSurfaceElevated = Color(0xFFEEF3FA)
val LightAdisBorder = Color(0xFFDCE5F0)
val LightAdisTextPrimary = Color(0xFF0F1B2D)
val LightAdisTextSecondary = Color(0xFF4B5C73)
val LightAdisTextMuted = Color(0xFF7A8CA3)
val LightAdisPrimary = Color(0xFF0E9FB3)
val LightAdisOnPrimary = Color(0xFFFFFFFF)
val LightAdisAccentViolet = Color(0xFF8B7CF6)
val LightAdisSuccess = Color(0xFF059669)
val LightAdisWarning = Color(0xFFB7791F)
val LightAdisError = Color(0xFFDC2626)

// Neón reservado exclusivamente para la Orbe de Adis
val NeonCyan = Color(0xFF00F0FF)
val NeonCyanLight = Color(0xFF80F7FF)
val ElectricPurple = Color(0xFFA855F7)
val DeepViolet = Color(0xFF6B21A8)
val NeonPink = Color(0xFFFF2A85)

// Aliases para compatibilidad con código existente (migración transparente)
val DarkBackground = DarkAdisBackground
val DarkSurface = DarkAdisSurface
val DarkSurfaceVariant = DarkAdisSurfaceElevated
val DarkSurfaceBorder = DarkAdisBorder
val StatusGreen = DarkAdisSuccess
val StatusRed = DarkAdisError
val StatusYellow = DarkAdisWarning
val TextPrimary = DarkAdisTextPrimary
val TextSecondary = DarkAdisTextSecondary
val TextMuted = DarkAdisTextMuted

@Immutable
data class AdisColors(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val primary: Color,
    val onPrimary: Color,
    val accentViolet: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val isDark: Boolean
)

val DarkAdisColorTokens = AdisColors(
    background = DarkAdisBackground,
    surface = DarkAdisSurface,
    surfaceElevated = DarkAdisSurfaceElevated,
    border = DarkAdisBorder,
    textPrimary = DarkAdisTextPrimary,
    textSecondary = DarkAdisTextSecondary,
    textMuted = DarkAdisTextMuted,
    primary = DarkAdisPrimary,
    onPrimary = DarkAdisOnPrimary,
    accentViolet = DarkAdisAccentViolet,
    success = DarkAdisSuccess,
    warning = DarkAdisWarning,
    error = DarkAdisError,
    isDark = true
)

val LightAdisColorTokens = AdisColors(
    background = LightAdisBackground,
    surface = LightAdisSurface,
    surfaceElevated = LightAdisSurfaceElevated,
    border = LightAdisBorder,
    textPrimary = LightAdisTextPrimary,
    textSecondary = LightAdisTextSecondary,
    textMuted = LightAdisTextMuted,
    primary = LightAdisPrimary,
    onPrimary = LightAdisOnPrimary,
    accentViolet = LightAdisAccentViolet,
    success = LightAdisSuccess,
    warning = LightAdisWarning,
    error = LightAdisError,
    isDark = false
)
