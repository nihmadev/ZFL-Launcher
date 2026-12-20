package com.zfl.launcher.settings

import android.content.SharedPreferences
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import com.zfl.launcher.ui.theme.Tokens

/**
 * Purpose: every tunable number of the app open/close card animation (Settings → Animation tuning).
 * Invocation: stored in [SettingsState.launchTuning]; AppLaunchOverlay hands it to LaunchMotion.
 * Contract: defaults are the shipped look; every value is clamped to its range when read.
 * Easing curves are cubic Béziers (x1, y1, x2, y2), like CSS cubic-bezier().
 */
data class LaunchTuning(
    /** Open, stage 1: the icon presses down. */
    val pressMs: Float = Tokens.AppLaunchPressMs.toFloat(),
    /** Size the icon presses down to (1 = no press). */
    val pressScale: Float = Tokens.AppLaunchPressScale,
    /** Open, stage 2: the card grows to full screen. */
    val growMs: Float = Tokens.AppLaunchGrowMs.toFloat(),
    val openX1: Float = 0.37f,
    val openY1: Float = 0f,
    val openX2: Float = 0.63f,
    val openY2: Float = 1f,
    /** Close: the card shrinks back into its icon. */
    val closeMs: Float = Tokens.AppLaunchCloseMs.toFloat(),
    val closeX1: Float = 0.13f,
    val closeY1: Float = 0.15f,
    val closeX2: Float = 0.02f,
    val closeY2: Float = 1f,
    /** Card growth (0 = icon, 1 = full screen) where the icon starts turning into the splash colour. */
    val colorStart: Float = Tokens.AppCardFadeStart,
    /** Card growth where it is fully the splash colour. */
    val colorEnd: Float = Tokens.AppCardFadeEnd,
    /** Close: card growth down to which it keeps the app colour (then it starts turning into the icon). */
    val closeColorFull: Float = Tokens.AppCardCloseColorFull,
    /** Close: card growth by which it is fully the icon again. */
    val closeColorGone: Float = Tokens.AppCardCloseColorGone,
    /** Corner radius at full screen in dp; 0 = the phone screen's own corner. */
    val screenCornerDp: Float = 0f,
    /** Speed of the other icons flying out and back in (2 = twice as long). */
    val iconTime: Float = 1f,
    /** How far the other icons fly out (0 = they stay put). */
    val iconSpread: Float = 1f,
    /** When the dock starts to drop away, in ms (before the icon timing above). */
    val dockDelayMs: Float = Tokens.AppLaunchDockDelayMs.toFloat(),
    /**
     * Per-ring close: each card shrinks on its own icon's ring curve (centre fast, edge and dock
     * slower, landing with the icons around it), scaled by [closeMs]; the close easing is not used.
     */
    val perRingClose: Boolean = false,
    /**
     * Icon at splash size: the card blends from the icon's background into the splash colour,
     * with opaque artwork centred on top from the first frame and capped at [splashIconDp].
     * Artwork (text like "77") ends at the app's splash size instead of filling the screen.
     */
    val splashIconFit: Boolean = false,
    val splashIconDp: Float = Tokens.AppCardSplashIconDp,
) {
    val openEasing: Easing by lazy { CubicBezierEasing(openX1, openY1, openX2, openY2) }
    val closeEasing: Easing by lazy { CubicBezierEasing(closeX1, closeY1, closeX2, closeY2) }

    fun storedValues(): Map<String, Any> = mapOf(
        PRESS_MS to pressMs, PRESS_SCALE to pressScale, GROW_MS to growMs,
        OPEN_X1 to openX1, OPEN_Y1 to openY1, OPEN_X2 to openX2, OPEN_Y2 to openY2,
        CLOSE_MS to closeMs, CLOSE_X1 to closeX1, CLOSE_Y1 to closeY1, CLOSE_X2 to closeX2, CLOSE_Y2 to closeY2,
        COLOR_START to colorStart, COLOR_END to colorEnd, CLOSE_COLOR_FULL to closeColorFull, CLOSE_COLOR_GONE to closeColorGone, SCREEN_CORNER to screenCornerDp,
        ICON_TIME to iconTime, ICON_SPREAD to iconSpread, DOCK_DELAY to dockDelayMs,
        PER_RING_CLOSE to perRingClose, SPLASH_FIT to splashIconFit, SPLASH_ICON to splashIconDp,
    )

    companion object {
        val TIME_RANGE: ClosedFloatingPointRange<Float> = 50f..1500f
        val PRESS_SCALE_RANGE: ClosedFloatingPointRange<Float> = 0.5f..1f
        val CURVE_X_RANGE: ClosedFloatingPointRange<Float> = 0f..1f
        val CURVE_Y_RANGE: ClosedFloatingPointRange<Float> = -0.5f..1.5f
        val FRACTION_RANGE: ClosedFloatingPointRange<Float> = 0f..1f
        val CORNER_RANGE: ClosedFloatingPointRange<Float> = 0f..64f
        val SPLASH_ICON_RANGE: ClosedFloatingPointRange<Float> = 96f..320f
        val ICON_TIME_RANGE: ClosedFloatingPointRange<Float> = 0.25f..3f
        val ICON_SPREAD_RANGE: ClosedFloatingPointRange<Float> = 0f..2f
        val DOCK_DELAY_RANGE: ClosedFloatingPointRange<Float> = 0f..1000f

        private const val PRESS_MS = "tune_press_ms"
        private const val PRESS_SCALE = "tune_press_scale"
        private const val GROW_MS = "tune_grow_ms"
        private const val OPEN_X1 = "tune_open_x1"
        private const val OPEN_Y1 = "tune_open_y1"
        private const val OPEN_X2 = "tune_open_x2"
        private const val OPEN_Y2 = "tune_open_y2"
        private const val CLOSE_MS = "tune_close_ms"
        private const val CLOSE_X1 = "tune_close_x1"
        private const val CLOSE_Y1 = "tune_close_y1"
        private const val CLOSE_X2 = "tune_close_x2"
        private const val CLOSE_Y2 = "tune_close_y2"
        private const val COLOR_START = "tune_color_start"
        private const val COLOR_END = "tune_color_end"
        private const val CLOSE_COLOR_FULL = "tune_close_color_full"
        private const val CLOSE_COLOR_GONE = "tune_close_color_gone"
        private const val SCREEN_CORNER = "tune_screen_corner"
        private const val ICON_TIME = "tune_icon_time"
        private const val ICON_SPREAD = "tune_icon_spread"
        private const val DOCK_DELAY = "tune_dock_delay"
        private const val PER_RING_CLOSE = "tune_per_ring_close"
        private const val SPLASH_FIT = "tune_splash_fit"
        private const val SPLASH_ICON = "tune_splash_icon"

        /** Missing or wrongly typed values fall back to the defaults; others are clamped. */
        fun fromStored(values: Map<String, *>): LaunchTuning {
            val d = LaunchTuning()
            fun n(key: String, default: Float, range: ClosedFloatingPointRange<Float>): Float =
                (values[key] as? Float)?.takeIf { it.isFinite() }?.coerceIn(range) ?: default
            return LaunchTuning(
                pressMs = n(PRESS_MS, d.pressMs, TIME_RANGE),
                pressScale = n(PRESS_SCALE, d.pressScale, PRESS_SCALE_RANGE),
                growMs = n(GROW_MS, d.growMs, TIME_RANGE),
                openX1 = n(OPEN_X1, d.openX1, CURVE_X_RANGE),
                openY1 = n(OPEN_Y1, d.openY1, CURVE_Y_RANGE),
                openX2 = n(OPEN_X2, d.openX2, CURVE_X_RANGE),
                openY2 = n(OPEN_Y2, d.openY2, CURVE_Y_RANGE),
                closeMs = n(CLOSE_MS, d.closeMs, TIME_RANGE),
                closeX1 = n(CLOSE_X1, d.closeX1, CURVE_X_RANGE),
                closeY1 = n(CLOSE_Y1, d.closeY1, CURVE_Y_RANGE),
                closeX2 = n(CLOSE_X2, d.closeX2, CURVE_X_RANGE),
                closeY2 = n(CLOSE_Y2, d.closeY2, CURVE_Y_RANGE),
                colorStart = n(COLOR_START, d.colorStart, FRACTION_RANGE),
                colorEnd = n(COLOR_END, d.colorEnd, FRACTION_RANGE),
                closeColorFull = n(CLOSE_COLOR_FULL, d.closeColorFull, FRACTION_RANGE),
                closeColorGone = n(CLOSE_COLOR_GONE, d.closeColorGone, FRACTION_RANGE),
                screenCornerDp = n(SCREEN_CORNER, d.screenCornerDp, CORNER_RANGE),
                iconTime = n(ICON_TIME, d.iconTime, ICON_TIME_RANGE),
                iconSpread = n(ICON_SPREAD, d.iconSpread, ICON_SPREAD_RANGE),
                dockDelayMs = n(DOCK_DELAY, d.dockDelayMs, DOCK_DELAY_RANGE),
                perRingClose = values[PER_RING_CLOSE] as? Boolean ?: d.perRingClose,
                splashIconFit = values[SPLASH_FIT] as? Boolean ?: d.splashIconFit,
                splashIconDp = n(SPLASH_ICON, d.splashIconDp, SPLASH_ICON_RANGE),
            )
        }
    }
}

internal fun SharedPreferences.Editor.putLaunchTuning(value: LaunchTuning) {
    value.storedValues().forEach { (key, stored) ->
        when (stored) {
            is Boolean -> putBoolean(key, stored)
            is Float -> putFloat(key, stored)
        }
    }
}
