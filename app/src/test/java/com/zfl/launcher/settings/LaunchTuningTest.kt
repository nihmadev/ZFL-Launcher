package com.zfl.launcher.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Purpose: protect the saved animation controls and the approved default look.
 * Invocation: the existing JVM unit-test suite; no Android preference store is needed.
 * Contract: every persisted field round-trips; invalid values use defaults and finite values
 * stay within the controls' existing ranges. Tests never change production defaults or keys.
 * Verification: run LaunchTuningTest with the existing JUnit dependency.
 */
class LaunchTuningTest {
    private val defaults = LaunchTuning()
    private val ranges = mapOf(
        "tune_press_ms" to LaunchTuning.TIME_RANGE,
        "tune_press_scale" to LaunchTuning.PRESS_SCALE_RANGE,
        "tune_grow_ms" to LaunchTuning.TIME_RANGE,
        "tune_open_x1" to LaunchTuning.CURVE_X_RANGE,
        "tune_open_y1" to LaunchTuning.CURVE_Y_RANGE,
        "tune_open_x2" to LaunchTuning.CURVE_X_RANGE,
        "tune_open_y2" to LaunchTuning.CURVE_Y_RANGE,
        "tune_close_ms" to LaunchTuning.TIME_RANGE,
        "tune_close_x1" to LaunchTuning.CURVE_X_RANGE,
        "tune_close_y1" to LaunchTuning.CURVE_Y_RANGE,
        "tune_close_x2" to LaunchTuning.CURVE_X_RANGE,
        "tune_close_y2" to LaunchTuning.CURVE_Y_RANGE,
        "tune_color_start" to LaunchTuning.FRACTION_RANGE,
        "tune_color_end" to LaunchTuning.FRACTION_RANGE,
        "tune_close_color_full" to LaunchTuning.FRACTION_RANGE,
        "tune_close_color_gone" to LaunchTuning.FRACTION_RANGE,
        "tune_screen_corner" to LaunchTuning.CORNER_RANGE,
        "tune_icon_time" to LaunchTuning.ICON_TIME_RANGE,
        "tune_icon_spread" to LaunchTuning.ICON_SPREAD_RANGE,
        "tune_dock_delay" to LaunchTuning.DOCK_DELAY_RANGE,
        "tune_splash_icon" to LaunchTuning.SPLASH_ICON_RANGE,
    )

    @Test
    fun everyFieldRoundTripsWithoutChangingItsPreferenceKey() {
        val tuning = LaunchTuning(
            pressMs = 700f, pressScale = 0.7f, growMs = 900f,
            openX1 = 0.2f, openY1 = 0.3f, openX2 = 0.7f, openY2 = 0.8f,
            closeMs = 800f, closeX1 = 0.1f, closeY1 = 0.2f, closeX2 = 0.8f, closeY2 = 0.9f,
            colorStart = 0.35f, colorEnd = 0.75f, closeColorFull = 0.4f, closeColorGone = 0.15f,
            screenCornerDp = 32f, iconTime = 1.5f, iconSpread = 1.25f, dockDelayMs = 450f,
            perRingClose = true, splashIconFit = true, splashIconDp = 180f,
        )
        val stored = tuning.storedValues()
        assertEquals(ranges.keys + setOf("tune_per_ring_close", "tune_splash_fit"), stored.keys)
        assertEquals(tuning, LaunchTuning.fromStored(stored))
    }

    @Test
    fun missingPreferencesKeepTheApprovedDefaults() {
        assertEquals(defaults, LaunchTuning.fromStored(emptyMap<String, Any>()))
        assertEquals(
            mapOf(
                "tune_press_ms" to 225f, "tune_press_scale" to 0.84f, "tune_grow_ms" to 225f,
                "tune_open_x1" to 0.37f, "tune_open_y1" to 0f, "tune_open_x2" to 0.63f, "tune_open_y2" to 1f,
                "tune_close_ms" to 512f, "tune_close_x1" to 0.13f, "tune_close_y1" to 0.15f,
                "tune_close_x2" to 0.02f, "tune_close_y2" to 1f,
                "tune_color_start" to 0.5f, "tune_color_end" to 0.85f,
                "tune_close_color_full" to 0.51f, "tune_close_color_gone" to 0.22f,
                "tune_screen_corner" to 0f, "tune_icon_time" to 1f, "tune_icon_spread" to 1f,
                "tune_dock_delay" to 300f, "tune_per_ring_close" to false,
                "tune_splash_fit" to false, "tune_splash_icon" to 216f,
            ),
            defaults.storedValues(),
        )
    }

    @Test
    fun wrongTypesAndNonFiniteNumbersFallBackPerField() {
        defaults.storedValues().forEach { (key, value) ->
            val invalid: List<Any?> = if (value is Float) {
                listOf(null, "1", 1, 1.0, true, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
            } else {
                listOf(null, "true", 1, 1f)
            }
            invalid.forEach { bad ->
                assertEquals("$key with $bad", defaults, LaunchTuning.fromStored(mapOf(key to bad)))
            }
        }
    }

    @Test
    fun rangeEndpointsSurviveAndFiniteValuesOutsideThemAreClamped() {
        ranges.forEach { (key, range) ->
            listOf(
                range.start to range.start,
                range.endInclusive to range.endInclusive,
                (range.start - 10_000f) to range.start,
                (range.endInclusive + 10_000f) to range.endInclusive,
            ).forEach { (input, expected) ->
                assertEquals(
                    "$key with $input",
                    defaults.storedValues() + (key to expected),
                    LaunchTuning.fromStored(mapOf(key to input)).storedValues(),
                )
            }
        }
    }

    @Test
    fun switchesAcceptBothBooleanValuesIndependently() {
        for (perRing in listOf(false, true)) {
            for (splashFit in listOf(false, true)) {
                val tuning = defaults.copy(perRingClose = perRing, splashIconFit = splashFit)
                assertEquals(tuning, LaunchTuning.fromStored(tuning.storedValues()))
            }
        }
    }
}
