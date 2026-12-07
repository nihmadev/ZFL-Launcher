package com.zfl.launcher.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.R
import com.zfl.launcher.settings.AppThemeMode
import com.zfl.launcher.settings.LauncherSettings

/**
 * Purpose: expose persistent System/Light/Dark appearance for settings and Home panels.
 * Invocation: main settings page. Contract: one LauncherSettings update; icon appearance is
 * untouched. The same state drives both Activities immediately and survives process recreation.
 * Verification: policy/source checks; actual selector interaction still requires an Android build.
 * Visual: Appearance heading above a three-segment choice, with the saved choice selected.
 */
@Composable
internal fun ThemePreference(store: LauncherSettings) {
    val settings by store.state.collectAsStateWithLifecycle()
    Column {
        SectionHeader(stringResource(R.string.app_theme_title))
        SettingsCard {
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.app_theme_system),
                    stringResource(R.string.app_theme_light),
                    stringResource(R.string.app_theme_dark),
                ),
                selectedIndex = AppThemeMode.entries.indexOf(settings.appTheme),
                onSelect = { index -> store.update { it.copy(appTheme = AppThemeMode.entries[index]) } },
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}
