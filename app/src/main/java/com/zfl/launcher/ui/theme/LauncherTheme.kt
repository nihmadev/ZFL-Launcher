package com.zfl.launcher.ui.theme

import android.graphics.drawable.ColorDrawable
import android.view.Window
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.core.graphics.ColorUtils
import com.zfl.launcher.settings.AppThemeMode
import com.zfl.launcher.ui.glass.LocalGlassStyle

/**
 * Purpose: paired foreground/surface colors for all launcher-owned interface panels.
 * Invocation: LauncherTheme at both Activity roots; shared tokens and settings components.
 * Contract: immutable, composition-scoped; no process-global mutable palette or cached colors.
 * Wallpaper labels and branded artwork keep their own contrast; panel text uses this palette.
 * Verification: source/parser and color checks; real light/dark rendering remains device-gated.
 * Visual: light mode has pale panels and dark text; dark mode retains the existing dark glass.
 */
@Immutable
data class LauncherPalette(val dark: Boolean) {
    val text: Color = if (dark) Color.White else Color(0xFF17171A)
    val secondary: Color = if (dark) Color.White.copy(alpha = 0.6f) else Color(0xFF515158)
    val panel: Color = if (dark) Color(0xF21C1C1E) else Color(0xFAFFFFFF)
    val widget: Color = if (dark) Color(0xFF1C1C1D) else Color(0xFFF7F7FA)
    val sheet: Color = if (dark) Color.Black.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.9f)
    val page: Color = if (dark) Color(0xFF0B0E18) else Color(0xFFF2F2F7)
    val pageScrim: Color = if (dark) Color.Black.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.88f)
    val separator: Color = if (dark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.14f)
    val control: Color = if (dark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.07f)
    val selectedControl: Color = if (dark) Color.White.copy(alpha = 0.22f) else Color.White
    val searchBackdrop: Color = if (dark) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.92f)
    // 80% white over black gives the secondary text a calculated contrast ratio of 4.90:1.
    val glassFloor: Float = if (dark) 0f else 0.8f

    companion object {
        val Dark: LauncherPalette = LauncherPalette(true)
        val Light: LauncherPalette = LauncherPalette(false)
    }
}

val LocalLauncherPalette = staticCompositionLocalOf { LauncherPalette.Dark }

/**
 * Purpose: apply saved Light/Dark/System mode without changing Android's global setting.
 * Invocation: MainActivity and SettingsActivity compositions. Contract: system changes recompose;
 * glass and Material components share a palette; window chrome updates in SideEffect. Home's
 * system bars remain white over its independent wallpaper, like its wallpaper icon labels.
 * Verification: source-only integration; switching while both Activities exist needs device checks.
 * Visual: all interface panels change together; icon-artwork appearance stays independently set.
 */
@Composable
fun LauncherTheme(mode: AppThemeMode, window: Window, wallpaperWindow: Boolean, content: @Composable () -> Unit) {
    val dark = mode.isDark(isSystemInDarkTheme())
    val palette = if (dark) LauncherPalette.Dark else LauncherPalette.Light
    val originalAccent = LocalAccent.current
    val accent = remember(dark, originalAccent) {
        if (dark) originalAccent else AccentColors(
            readableLightAccent(originalAccent.primary), Color.White,
            readableLightAccent(originalAccent.switchOn),
        )
    }
    val glass = LocalGlassStyle.current.copy(
        fallback = if (dark) Tokens.GlassFallback else palette.panel,
        tintColor = if (dark) Color.Unspecified else Color.White,
        minimumTint = palette.glassFloor,
    )
    val scheme = if (dark) darkColorScheme(
        primary = accent.primary, onPrimary = accent.onPrimary, background = palette.page,
        surface = palette.panel, onSurface = palette.text, onBackground = palette.text,
    ) else lightColorScheme(
        primary = accent.primary, onPrimary = accent.onPrimary, background = palette.page,
        surface = palette.panel, onSurface = palette.text, onBackground = palette.text,
    )
    SideEffect {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = !wallpaperWindow && !dark
        bars.isAppearanceLightNavigationBars = !wallpaperWindow && !dark
        if (!wallpaperWindow) window.setBackgroundDrawable(ColorDrawable(palette.page.toArgb()))
    }
    CompositionLocalProvider(
        LocalLauncherPalette provides palette,
        LocalAccent provides accent,
        LocalGlassStyle provides glass,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/**
 * Purpose: retain the chosen accent hue while making it readable on the dimmest light panel.
 * Invocation: cached theme resolution, never per draw frame. Contract: reuse AndroidX contrast
 * and ARGB blending; the opaque background is the glass floor over black, and the finite search
 * reaches black if necessary. Verification: source/math checks; rendered shader colors pending.
 */
private fun readableLightAccent(color: Color): Color {
    val floor = LauncherPalette.Light.glassFloor
    val background = Color(floor, floor, floor).toArgb()
    val original = color.copy(alpha = 1f).toArgb()
    for (step in 0..100) {
        val candidate = ColorUtils.blendARGB(original, android.graphics.Color.BLACK, step / 100f)
        if (ColorUtils.calculateContrast(candidate, background) >= 4.5) return Color(candidate)
    }
    return Color.Black
}
