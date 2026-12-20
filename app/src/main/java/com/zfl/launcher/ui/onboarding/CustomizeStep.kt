package com.zfl.launcher.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zfl.launcher.R
import com.zfl.launcher.data.HomeState
import com.zfl.launcher.settings.SettingsState
import com.zfl.launcher.ui.home.HomePreview
import com.zfl.launcher.ui.settings.SettingsViewModel
import com.zfl.launcher.ui.shape.ContinuousRoundedShape
import com.zfl.launcher.ui.shape.shapeBorder

/** Width of the live Home Screen preview on the setup steps. */
private val PreviewWidth = 176.dp
private val PreviewShape = ContinuousRoundedShape(28.dp)

/**
 * A skippable step that edits settings in place, like the matching Settings screen, so previews
 * drawn from the saved state (icons, glass) show the choice right away.
 *
 * "Continue" keeps the choices; "Skip" puts the fields this step owns back to what they were
 * when the step opened ([restore] copies them from the entry state onto the current one).
 */
@Composable
internal fun CustomizeStep(
    vm: SettingsViewModel,
    progress: StepProgress?,
    title: String,
    subtitle: String,
    onNext: () -> Unit,
    restore: (current: SettingsState, entry: SettingsState) -> SettingsState,
    header: @Composable () -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    val entry = remember { vm.settings.state.value }
    StepScaffold(
        progress = progress,
        title = title,
        subtitle = subtitle,
        primaryText = stringResource(R.string.onboarding_continue),
        onPrimary = onNext,
        secondaryText = stringResource(R.string.onboarding_skip),
        onSecondary = {
            vm.settings.update { restore(it, entry) }
            onNext()
        },
        header = header,
        body = body,
    )
}

/** The user's own Home Screen in a phone-shaped frame, as the step will leave it. */
@Composable
internal fun HomePreviewFrame(state: HomeState, wallpaper: ImageBitmap?, prefs: SettingsState) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        HomePreview(
            state = state,
            wallpaper = wallpaper,
            prefs = prefs,
            modifier = Modifier
                .width(PreviewWidth)
                .clip(PreviewShape)
                .shapeBorder(2.dp, Color.White.copy(alpha = 0.3f), PreviewShape),
        )
    }
}
