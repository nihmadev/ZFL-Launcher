package com.zfl.launcher.ui.onboarding

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.R
import com.zfl.launcher.settings.PageTransition
import com.zfl.launcher.settings.SettingsState
import com.zfl.launcher.ui.glass.GlassMode
import com.zfl.launcher.ui.glass.glassStyle
import com.zfl.launcher.ui.glass.isLiquidGlassSupported
import com.zfl.launcher.ui.settings.CheckRow
import com.zfl.launcher.ui.settings.GlassPreview
import com.zfl.launcher.ui.settings.IconAppearanceRows
import com.zfl.launcher.ui.settings.IconPreviewRow
import com.zfl.launcher.ui.settings.RowTitle
import com.zfl.launcher.ui.settings.SegmentedControl
import com.zfl.launcher.ui.settings.SettingsCard
import com.zfl.launcher.ui.settings.SettingsStyle
import com.zfl.launcher.ui.settings.SettingsViewModel
import com.zfl.launcher.ui.settings.SliderRow
import com.zfl.launcher.ui.settings.SwitchRow
import com.zfl.launcher.ui.settings.TransitionPreview
import com.zfl.launcher.ui.settings.labelRes
import com.zfl.launcher.ui.settings.percent
import com.zfl.launcher.ui.settings.sampleApps

/** Apps in the live previews of the look steps. */
private const val PREVIEW_APPS = 4

/**
 * Icon look, size, corners and names over a live row of the user's own icons. Each choice is
 * saved at once (the same settings as Settings › Icons), so the icons redraw in it.
 */
@Composable
internal fun IconsStep(vm: SettingsViewModel, progress: StepProgress?, onNext: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val apps = sampleApps(vm, PREVIEW_APPS)
    // Local values while dragging; persisted when the finger is lifted.
    var scale by remember(settings.iconScale) { mutableFloatStateOf(settings.iconScale) }
    var corner by remember(settings.iconCorner) { mutableFloatStateOf(settings.iconCorner) }

    CustomizeStep(
        vm = vm,
        progress = progress,
        title = stringResource(R.string.onboarding_appearance_title),
        subtitle = stringResource(R.string.onboarding_appearance_body),
        onNext = onNext,
        restore = { current, entry ->
            current.copy(
                iconAppearance = entry.iconAppearance,
                iconScale = entry.iconScale,
                iconCorner = entry.iconCorner,
                showLabels = entry.showLabels,
            )
        },
        header = { SettingsCard { IconPreviewRow(apps, settings, scale, corner) } },
    ) {
        SettingsCard {
            IconAppearanceRows(settings.iconAppearance) { appearance ->
                vm.settings.update { it.copy(iconAppearance = appearance) }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsCard {
            SliderRow(
                title = stringResource(R.string.icons_size),
                value = scale,
                valueText = percent(scale),
                onValueChange = { scale = it },
                onValueChangeFinished = { vm.settings.update { it.copy(iconScale = scale) } },
                valueRange = SettingsState.MIN_ICON_SCALE..SettingsState.MAX_ICON_SCALE,
            )
            SliderRow(
                title = stringResource(R.string.icons_corner),
                value = corner,
                valueText = percent(corner / SettingsState.MAX_ICON_CORNER),
                onValueChange = { corner = it },
                onValueChangeFinished = { vm.settings.update { it.copy(iconCorner = corner) } },
                valueRange = 0f..SettingsState.MAX_ICON_CORNER,
            )
            SwitchRow(stringResource(R.string.icons_labels), settings.showLabels, onCheckedChange = { value ->
                vm.settings.update { it.copy(showLabels = value) }
            })
        }
    }
}

/** Glass style, blur and the accent color, over a pill and dock drawn on the real wallpaper. */
@Composable
internal fun StyleStep(vm: SettingsViewModel, progress: StepProgress?, onNext: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val wallpaper by vm.wallpaper.collectAsStateWithLifecycle()
    val apps = sampleApps(vm, PREVIEW_APPS)
    // Android 12 has no runtime shaders: the choice isn't offered and glass stays Frosted.
    val liquidSupported = isLiquidGlassSupported(Build.VERSION.SDK_INT)

    CustomizeStep(
        vm = vm,
        progress = progress,
        title = stringResource(R.string.onboarding_style_title),
        subtitle = stringResource(R.string.onboarding_style_body),
        onNext = onNext,
        restore = { current, entry ->
            current.copy(glassMode = entry.glassMode, blurEffect = entry.blurEffect, dynamicColor = entry.dynamicColor)
        },
        header = { GlassPreview(apps, settings.glassStyle(), settings.blurEffect, wallpaper) },
    ) {
        SettingsCard {
            if (liquidSupported) {
                Column(Modifier.padding(horizontal = SettingsStyle.RowPadding, vertical = 12.dp)) {
                    RowTitle(stringResource(R.string.glass_style))
                    Spacer(Modifier.height(10.dp))
                    SegmentedControl(
                        options = GlassMode.entries.map { stringResource(it.labelRes) },
                        selectedIndex = GlassMode.entries.indexOf(settings.glassMode),
                        onSelect = { index -> vm.settings.update { it.copy(glassMode = GlassMode.entries[index]) } },
                    )
                }
            }
            SwitchRow(stringResource(R.string.general_blur), settings.blurEffect, vm.settings::setBlurEffect)
            SwitchRow(stringResource(R.string.row_dynamic_color), settings.dynamicColor, vm.settings::setDynamicColor)
        }
    }
}

/** Page swipe effect with its replaying preview, and the app open/close animations. */
@Composable
internal fun MotionStep(vm: SettingsViewModel, progress: StepProgress?, onNext: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val apps by vm.repository.apps.collectAsStateWithLifecycle()

    CustomizeStep(
        vm = vm,
        progress = progress,
        title = stringResource(R.string.onboarding_motion_title),
        subtitle = stringResource(R.string.onboarding_motion_body),
        onNext = onNext,
        restore = { current, entry ->
            current.copy(
                pageTransition = entry.pageTransition,
                openCloseAnimation = entry.openCloseAnimation,
                resumeAnimation = entry.resumeAnimation,
            )
        },
        header = { TransitionPreview(settings.pageTransition, apps) },
    ) {
        SettingsCard {
            PageTransition.entries.forEach { effect ->
                CheckRow(stringResource(effect.labelRes), effect == settings.pageTransition) {
                    vm.settings.setPageTransition(effect)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsCard {
            SwitchRow(stringResource(R.string.animations_open_close), settings.openCloseAnimation, vm.settings::setOpenCloseAnimation)
            SwitchRow(stringResource(R.string.animations_resume), settings.resumeAnimation, vm.settings::setResumeAnimation)
        }
    }
}
