package com.zfl.launcher.ui.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.R
import com.zfl.launcher.settings.LaunchTuning
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Purpose: sliders for every part of the app open/close card animation (Settings → Animation tuning).
 * Invocation: SettingsRoute.LaunchTuning, from the orange "Animation tuning" row in main settings.
 * Contract: each slider shows a one-line description under its title, keeps its dragged value
 * locally and saves once released; the home screen uses the new values on the next open/close.
 * "Reset to defaults" restores the shipped values. Labels are in strings.xml, translated like
 * the rest of the app (every values-LANG folder).
 */
@Composable
fun LaunchTuningScreen(vm: SettingsViewModel, onBack: () -> Unit): Unit {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val t = settings.launchTuning
    fun save(change: (LaunchTuning) -> LaunchTuning) = vm.settings.update { it.copy(launchTuning = change(it.launchTuning)) }
    SettingsPage(stringResource(R.string.tune_title), onBack) {
        item { SectionHeader(stringResource(R.string.tune_section_open)) }
        item {
            SettingsCard {
                TuneSlider(R.string.tune_press_time, R.string.tune_press_time_desc, t.pressMs, LaunchTuning.TIME_RANGE, ::ms) { v -> save { it.copy(pressMs = v) } }
                TuneSlider(R.string.tune_press_size, R.string.tune_press_size_desc, t.pressScale, LaunchTuning.PRESS_SCALE_RANGE, ::percent) { v -> save { it.copy(pressScale = v) } }
                TuneSlider(R.string.tune_grow_time, R.string.tune_grow_time_desc, t.growMs, LaunchTuning.TIME_RANGE, ::ms) { v -> save { it.copy(growMs = v) } }
                TuneSlider(R.string.tune_easing_x1, R.string.tune_open_x1_desc, t.openX1, LaunchTuning.CURVE_X_RANGE, ::decimal) { v -> save { it.copy(openX1 = v) } }
                TuneSlider(R.string.tune_easing_y1, R.string.tune_open_y1_desc, t.openY1, LaunchTuning.CURVE_Y_RANGE, ::decimal) { v -> save { it.copy(openY1 = v) } }
                TuneSlider(R.string.tune_easing_x2, R.string.tune_open_x2_desc, t.openX2, LaunchTuning.CURVE_X_RANGE, ::decimal) { v -> save { it.copy(openX2 = v) } }
                TuneSlider(R.string.tune_easing_y2, R.string.tune_open_y2_desc, t.openY2, LaunchTuning.CURVE_Y_RANGE, ::decimal) { v -> save { it.copy(openY2 = v) } }
            }
        }
        item { SectionHeader(stringResource(R.string.tune_section_close)) }
        item {
            SettingsCard {
                SwitchRow(
                    title = stringResource(R.string.tune_per_ring),
                    checked = t.perRingClose,
                    onCheckedChange = { on -> save { it.copy(perRingClose = on) } },
                    description = stringResource(R.string.tune_per_ring_desc),
                )
                TuneSlider(R.string.tune_close_time, R.string.tune_close_time_desc, t.closeMs, LaunchTuning.TIME_RANGE, ::ms) { v -> save { it.copy(closeMs = v) } }
                TuneSlider(R.string.tune_easing_x1, R.string.tune_close_x1_desc, t.closeX1, LaunchTuning.CURVE_X_RANGE, ::decimal) { v -> save { it.copy(closeX1 = v) } }
                TuneSlider(R.string.tune_easing_y1, R.string.tune_close_y1_desc, t.closeY1, LaunchTuning.CURVE_Y_RANGE, ::decimal) { v -> save { it.copy(closeY1 = v) } }
                TuneSlider(R.string.tune_easing_x2, R.string.tune_close_x2_desc, t.closeX2, LaunchTuning.CURVE_X_RANGE, ::decimal) { v -> save { it.copy(closeX2 = v) } }
                TuneSlider(R.string.tune_easing_y2, R.string.tune_close_y2_desc, t.closeY2, LaunchTuning.CURVE_Y_RANGE, ::decimal) { v -> save { it.copy(closeY2 = v) } }
                TuneSlider(R.string.tune_close_color_full, R.string.tune_close_color_full_desc, t.closeColorFull, LaunchTuning.FRACTION_RANGE, ::percent) { v -> save { it.copy(closeColorFull = v) } }
                TuneSlider(R.string.tune_close_color_gone, R.string.tune_close_color_gone_desc, t.closeColorGone, LaunchTuning.FRACTION_RANGE, ::percent) { v -> save { it.copy(closeColorGone = v) } }
            }
        }
        item { SectionHeader(stringResource(R.string.tune_section_look)) }
        item {
            val screen = stringResource(R.string.tune_corner_screen)
            SettingsCard {
                TuneSlider(R.string.tune_color_start, R.string.tune_color_start_desc, t.colorStart, LaunchTuning.FRACTION_RANGE, ::percent) { v -> save { it.copy(colorStart = v) } }
                TuneSlider(R.string.tune_color_end, R.string.tune_color_end_desc, t.colorEnd, LaunchTuning.FRACTION_RANGE, ::percent) { v -> save { it.copy(colorEnd = v) } }
                SwitchRow(
                    title = stringResource(R.string.tune_splash_fit),
                    checked = t.splashIconFit,
                    onCheckedChange = { on -> save { it.copy(splashIconFit = on) } },
                    description = stringResource(R.string.tune_splash_fit_desc),
                )
                TuneSlider(R.string.tune_splash_icon, R.string.tune_splash_icon_desc, t.splashIconDp, LaunchTuning.SPLASH_ICON_RANGE, { v -> "${v.roundToInt()} dp" }) { v -> save { it.copy(splashIconDp = v) } }
                TuneSlider(R.string.tune_screen_corner, R.string.tune_screen_corner_desc, t.screenCornerDp, LaunchTuning.CORNER_RANGE, { v -> if (v < 0.5f) screen else "${v.roundToInt()} dp" }) { v -> save { it.copy(screenCornerDp = v) } }
            }
        }
        item { SectionHeader(stringResource(R.string.tune_section_others)) }
        item {
            SettingsCard {
                TuneSlider(R.string.tune_icon_time, R.string.tune_icon_time_desc, t.iconTime, LaunchTuning.ICON_TIME_RANGE, ::times) { v -> save { it.copy(iconTime = v) } }
                TuneSlider(R.string.tune_icon_spread, R.string.tune_icon_spread_desc, t.iconSpread, LaunchTuning.ICON_SPREAD_RANGE, ::times) { v -> save { it.copy(iconSpread = v) } }
                TuneSlider(R.string.tune_dock_delay, R.string.tune_dock_delay_desc, t.dockDelayMs, LaunchTuning.DOCK_DELAY_RANGE, ::ms) { v -> save { it.copy(dockDelayMs = v) } }
            }
        }
        item { SectionGap() }
        item {
            SettingsCard {
                // Refresh-arrow row at the bottom: puts every slider back to the shipped value.
                NavRow(Icons.Rounded.Refresh, stringResource(R.string.tune_reset), onClick = { save { LaunchTuning() } }, showChevron = false)
            }
        }
    }
}

/** A slider with a one-line description; keeps its dragged value locally and saves it once released. */
@Composable
private fun TuneSlider(
    @StringRes title: Int,
    @StringRes description: Int,
    stored: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onSave: (Float) -> Unit,
) {
    var value by remember(stored) { mutableFloatStateOf(stored) }
    SliderRow(
        title = stringResource(title),
        value = value,
        valueText = format(value),
        onValueChange = { value = it },
        onValueChangeFinished = { onSave(value) },
        valueRange = range,
        onValueChangeCancelled = { value = stored },
        description = stringResource(description),
    )
}

private fun ms(v: Float): String = "${v.roundToInt()} ms"
private fun decimal(v: Float): String = String.format(Locale.US, "%.2f", v)
private fun times(v: Float): String = String.format(Locale.US, "%.2f×", v)
