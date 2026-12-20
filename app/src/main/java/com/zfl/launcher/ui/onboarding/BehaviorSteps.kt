package com.zfl.launcher.ui.onboarding

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.TouchApp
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
import com.zfl.launcher.island.IslandAccess
import com.zfl.launcher.settings.HomeAction
import com.zfl.launcher.settings.HomeBinding
import com.zfl.launcher.settings.MenuAction
import com.zfl.launcher.settings.SettingsState
import com.zfl.launcher.ui.settings.AccessibilityAccessCard
import com.zfl.launcher.ui.settings.CheckRow
import com.zfl.launcher.ui.settings.SectionHeader
import com.zfl.launcher.ui.settings.SettingsActions
import com.zfl.launcher.ui.settings.SettingsCard
import com.zfl.launcher.ui.settings.SettingsViewModel
import com.zfl.launcher.ui.settings.SliderRow
import com.zfl.launcher.ui.settings.SwitchRow
import com.zfl.launcher.ui.settings.actionTitle
import com.zfl.launcher.ui.settings.labelRes
import com.zfl.launcher.ui.settings.needsAccessibility
import com.zfl.launcher.ui.settings.percent
import com.zfl.launcher.ui.settings.title

/**
 * The gestures the setup offers and, for each, the common actions to pick from. Everything else
 * (opening an app, Home pressed again) stays in Settings › Gestures.
 */
private val SETUP_GESTURES: List<Pair<HomeBinding, List<HomeAction>>> = listOf(
    HomeBinding.SwipeDown to listOf(HomeAction.Search, HomeAction.Notifications, HomeAction.QuickSettings, HomeAction.None),
    HomeBinding.SwipeUp to listOf(HomeAction.None, HomeAction.Search, HomeAction.AppLibrary, HomeAction.Notifications),
    HomeBinding.EmptyDoubleTap to listOf(HomeAction.None, HomeAction.LockScreen, HomeAction.Search),
)

/**
 * What swipes and a double tap on the Home Screen do. Actions that need the accessibility
 * service show the same access card as Settings while it isn't on.
 */
@Composable
internal fun GesturesStep(vm: SettingsViewModel, actions: SettingsActions, progress: StepProgress?, onNext: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val snapshot by vm.repository.snapshot.collectAsStateWithLifecycle()
    val grants by IslandAccess.state.collectAsStateWithLifecycle()
    val behavior = settings.homeBehavior

    CustomizeStep(
        vm = vm,
        progress = progress,
        title = stringResource(R.string.onboarding_gestures_title),
        subtitle = stringResource(R.string.onboarding_gestures_body),
        onNext = onNext,
        restore = { current, entry ->
            current.copy(
                homeBehavior = current.homeBehavior.copy(
                    swipeDown = entry.homeBehavior.swipeDown,
                    swipeUp = entry.homeBehavior.swipeUp,
                    emptyDoubleTap = entry.homeBehavior.emptyDoubleTap,
                ),
            )
        },
        header = { StepGlyph(Icons.Rounded.TouchApp) },
    ) {
        SETUP_GESTURES.forEach { (binding, options) ->
            SectionHeader(stringResource(binding.title))
            SettingsCard {
                // The current action stays listed even when it isn't one of the common ones.
                (options + behavior[binding]).distinct()
                    .filter { it != HomeAction.AppLibrary || settings.appLibrary }
                    .forEach { action ->
                        val title = actionTitle(action, snapshot.apps, snapshot.unavailableUsers, settings.appLibrary)
                        CheckRow(title, behavior[binding] == action) {
                            vm.settings.update { it.copy(homeBehavior = it.homeBehavior.assign(binding, action)) }
                        }
                    }
            }
        }
        if (SETUP_GESTURES.any { (binding) -> behavior[binding].needsAccessibility() } && !grants.window) {
            AccessibilityAccessCard(actions)
        }
    }
}

/** Background dimming and the items of the long-press menu. */
@Composable
internal fun MenuStep(vm: SettingsViewModel, progress: StepProgress?, onNext: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    var dim by remember(settings.menuDim) { mutableFloatStateOf(settings.menuDim) }

    CustomizeStep(
        vm = vm,
        progress = progress,
        title = stringResource(R.string.onboarding_menu_title),
        subtitle = stringResource(R.string.onboarding_menu_body),
        onNext = onNext,
        restore = { current, entry -> current.copy(menuDim = entry.menuDim, hiddenMenuActions = entry.hiddenMenuActions) },
        header = { StepGlyph(Icons.AutoMirrored.Rounded.ViewList) },
    ) {
        SettingsCard {
            SliderRow(
                title = stringResource(R.string.menu_dim),
                value = dim,
                valueText = percent(dim),
                onValueChange = { dim = it },
                onValueChangeFinished = { vm.settings.update { it.copy(menuDim = dim) } },
                valueRange = 0f..SettingsState.MAX_MENU_DIM,
            )
        }
        Spacer(Modifier.height(16.dp))
        SettingsCard {
            MenuAction.entries.forEach { action ->
                SwitchRow(stringResource(action.labelRes), settings.isMenuActionEnabled(action), onCheckedChange = { enabled ->
                    vm.settings.setMenuActionEnabled(action, enabled)
                })
            }
        }
    }
}

/**
 * Closing screen. With ZFL as the home app it opens the Home Screen; otherwise it asks for the
 * home role first (the button turns into "Go to Home Screen" once granted). "Open Settings"
 * finishes the setup and stays in the settings app.
 */
@Composable
internal fun DoneStep(actions: SettingsActions, onOpenSettings: () -> Unit) {
    val isHome = actions.isDefaultHome
    StepScaffold(
        progress = null,
        title = stringResource(R.string.onboarding_done_title),
        subtitle = stringResource(R.string.onboarding_done_body),
        primaryText = stringResource(if (isHome) R.string.onboarding_go_home else R.string.onboarding_home_action),
        onPrimary = if (isHome) actions::completeOnboarding else actions::requestDefaultHome,
        secondaryText = stringResource(R.string.onboarding_open_settings),
        onSecondary = onOpenSettings,
        header = { AppLogo() },
    )
}
