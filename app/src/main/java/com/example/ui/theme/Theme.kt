package com.example.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

// ==========================================
// TEMA Y PREFERENCIAS - ADIS DESIGN SYSTEM
// ==========================================

object AdisThemePrefs {
    const val PREFS_NAME = "adis_ui_prefs"
    const val KEY_THEME_MODE = "theme_mode"
    const val MODE_SYSTEM = "SYSTEM"
    const val MODE_LIGHT = "LIGHT"
    const val MODE_DARK = "DARK"
}

val LocalAdisColors = staticCompositionLocalOf { DarkAdisColorTokens }

object AdisTheme {
    val colors: AdisColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAdisColors.current
}

private val AdisDarkM3ColorScheme = darkColorScheme(
    primary = DarkAdisPrimary,
    onPrimary = DarkAdisOnPrimary,
    primaryContainer = DarkAdisSurfaceElevated,
    onPrimaryContainer = DarkAdisTextPrimary,
    secondary = DarkAdisAccentViolet,
    onSecondary = DarkAdisBackground,
    background = DarkAdisBackground,
    onBackground = DarkAdisTextPrimary,
    surface = DarkAdisSurface,
    onSurface = DarkAdisTextPrimary,
    surfaceVariant = DarkAdisSurfaceElevated,
    onSurfaceVariant = DarkAdisTextSecondary,
    outline = DarkAdisBorder,
    error = DarkAdisError
)

private val AdisLightM3ColorScheme = lightColorScheme(
    primary = LightAdisPrimary,
    onPrimary = LightAdisOnPrimary,
    primaryContainer = LightAdisSurfaceElevated,
    onPrimaryContainer = LightAdisTextPrimary,
    secondary = LightAdisAccentViolet,
    onSecondary = LightAdisOnPrimary,
    background = LightAdisBackground,
    onBackground = LightAdisTextPrimary,
    surface = LightAdisSurface,
    onSurface = LightAdisTextPrimary,
    surfaceVariant = LightAdisSurfaceElevated,
    onSurfaceVariant = LightAdisTextSecondary,
    outline = LightAdisBorder,
    error = LightAdisError
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean? = null,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemInDark = isSystemInDarkTheme()
    val isDark = if (darkTheme != null) {
        darkTheme
    } else {
        val prefs = context.getSharedPreferences(AdisThemePrefs.PREFS_NAME, Context.MODE_PRIVATE)
        when (prefs.getString(AdisThemePrefs.KEY_THEME_MODE, AdisThemePrefs.MODE_SYSTEM)) {
            AdisThemePrefs.MODE_LIGHT -> false
            AdisThemePrefs.MODE_DARK -> true
            else -> systemInDark
        }
    }

    val adisColors = if (isDark) DarkAdisColorTokens else LightAdisColorTokens
    val m3ColorScheme = if (isDark) AdisDarkM3ColorScheme else AdisLightM3ColorScheme

    CompositionLocalProvider(LocalAdisColors provides adisColors) {
        MaterialTheme(
            colorScheme = m3ColorScheme,
            typography = Typography,
            content = content
        )
    }
}
