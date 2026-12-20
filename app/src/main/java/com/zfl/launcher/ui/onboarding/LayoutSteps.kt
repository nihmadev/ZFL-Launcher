package com.zfl.launcher.ui.onboarding

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.R
import com.zfl.launcher.data.DOCK_CAPACITY_OPTIONS
import com.zfl.launcher.data.GridSpec
import com.zfl.launcher.data.StarterWidget
import com.zfl.launcher.ui.settings.CheckRow
import com.zfl.launcher.ui.settings.Choice
import com.zfl.launcher.ui.settings.SectionFooter
import com.zfl.launcher.ui.settings.SettingsCard
import com.zfl.launcher.ui.settings.SettingsViewModel
import com.zfl.launcher.ui.settings.SwitchRow
import kotlinx.coroutines.launch

/**
 * Columns and rows of the Home Screen with the user's own apps moved to the draft grid. Like
 * Settings › Screen Grid, nothing is written until Continue; Skip keeps the current grid.
 */
@Composable
internal fun GridStep(vm: SettingsViewModel, progress: StepProgress?, onNext: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val apps by vm.repository.apps.collectAsStateWithLifecycle()
    val wallpaper by vm.wallpaper.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val saved = layout?.grid ?: vm.savedGrid()
    // Null until changed: the step follows the saved grid until then.
    var columns by rememberSaveable { mutableStateOf<Int?>(null) }
    var rows by rememberSaveable { mutableStateOf<Int?>(null) }
    var applying by remember { mutableStateOf(false) }
    val grid = GridSpec.home(columns ?: saved.columns, rows ?: saved.rows)
    val preview = remember(apps, settings, layout, grid) { vm.gridPreview(apps, settings, grid) }

    StepScaffold(
        progress = progress,
        title = stringResource(R.string.onboarding_grid_title),
        subtitle = stringResource(R.string.onboarding_grid_body),
        primaryText = stringResource(R.string.onboarding_continue),
        primaryEnabled = preview != null && !applying,
        onPrimary = {
            if (grid == saved) {
                onNext()
            } else {
                applying = true
                scope.launch {
                    val applied = vm.applyGrid(grid, settings.gridMargins, settings.gridAlignment)
                    applying = false
                    if (applied) onNext()
                }
            }
        },
        secondaryText = stringResource(R.string.onboarding_skip),
        onSecondary = {
            columns = null
            rows = null
            onNext()
        },
        header = { HomePreviewFrame(preview ?: vm.homePreview(apps, settings), wallpaper, settings) },
    ) {
        SettingsCard {
            Choice(stringResource(R.string.grid_columns), GridSpec.HOME_COLUMNS.toList(), grid.columns) { columns = it }
            Choice(stringResource(R.string.grid_rows), GridSpec.HOME_ROWS.toList(), grid.rows) { rows = it }
        }
        if (preview == null) SectionFooter(stringResource(R.string.grid_too_small))
    }
}

/** Dock, the search pill and the App Library page, with the Home Screen preview following each switch. */
@Composable
internal fun HomeScreenStep(vm: SettingsViewModel, progress: StepProgress?, onNext: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val apps by vm.repository.apps.collectAsStateWithLifecycle()
    val wallpaper by vm.wallpaper.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val preview = remember(apps, settings, layout) { vm.homePreview(apps, settings) }
    val slots = DOCK_CAPACITY_OPTIONS

    CustomizeStep(
        vm = vm,
        progress = progress,
        title = stringResource(R.string.onboarding_home_screen_title),
        subtitle = stringResource(R.string.onboarding_home_screen_body),
        onNext = onNext,
        restore = { current, entry ->
            current.copy(
                showDock = entry.showDock,
                dockBackground = entry.dockBackground,
                dockSlots = entry.dockSlots,
                showPagePill = entry.showPagePill,
                appLibrary = entry.appLibrary,
            )
        },
        header = { HomePreviewFrame(preview, wallpaper, settings) },
    ) {
        SettingsCard {
            SwitchRow(stringResource(R.string.home_show_dock), settings.showDock, onCheckedChange = { value ->
                vm.settings.update { it.copy(showDock = value) }
            })
            if (settings.showDock) {
                SwitchRow(stringResource(R.string.home_dock_background), settings.dockBackground, onCheckedChange = { value ->
                    vm.settings.update { it.copy(dockBackground = value) }
                })
                Choice(stringResource(R.string.home_dock_apps), slots, settings.dockSlots) { count ->
                    vm.settings.update { it.copy(dockSlots = count) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsCard {
            SwitchRow(stringResource(R.string.home_page_pill), settings.showPagePill, onCheckedChange = { value ->
                vm.settings.update { it.copy(showPagePill = value) }
            })
            SwitchRow(stringResource(R.string.home_app_library), settings.appLibrary, onCheckedChange = { value ->
                vm.settings.update { it.copy(appLibrary = value) }
            })
        }
    }
}

/**
 * A widget for the top of the first page and the Today page. The widget is placed on Continue
 * (one layout change); choosing again on a later visit replaces it. Skip changes nothing.
 */
@Composable
internal fun WidgetsStep(vm: SettingsViewModel, progress: StepProgress?, onNext: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val apps by vm.repository.apps.collectAsStateWithLifecycle()
    val wallpaper by vm.wallpaper.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var choice by rememberSaveable { mutableStateOf(vm.currentStarterWidget()) }
    val entryToday = remember { settings.homeBehavior.showToday }
    val preview = remember(apps, settings, layout, choice) { vm.starterWidgetPreview(apps, settings, choice) }

    StepScaffold(
        progress = progress,
        title = stringResource(R.string.onboarding_widgets_title),
        subtitle = stringResource(R.string.onboarding_widgets_body),
        primaryText = stringResource(R.string.onboarding_continue),
        onPrimary = {
            scope.launch {
                vm.placeStarterWidget(choice)
                onNext()
            }
        },
        secondaryText = stringResource(R.string.onboarding_skip),
        onSecondary = {
            vm.settings.update { it.copy(homeBehavior = it.homeBehavior.copy(showToday = entryToday)) }
            choice = vm.currentStarterWidget()
            onNext()
        },
        header = { HomePreviewFrame(preview, wallpaper, settings) },
    ) {
        SettingsCard {
            StarterWidget.entries.forEach { option ->
                CheckRow(stringResource(option.labelRes), option == choice, onClick = { choice = option })
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsCard {
            SwitchRow(stringResource(R.string.home_show_today), settings.homeBehavior.showToday, onCheckedChange = { value ->
                vm.settings.update { it.copy(homeBehavior = it.homeBehavior.copy(showToday = value)) }
            })
        }
    }
}

private val StarterWidget.labelRes: Int
    get() = when (this) {
        StarterWidget.None -> R.string.onboarding_widget_none
        StarterWidget.Clock -> R.string.widget_clock
        StarterWidget.Calendar -> R.string.widget_calendar
        StarterWidget.Weather -> R.string.widget_weather
        StarterWidget.SmartStack -> R.string.stack_smart
    }
