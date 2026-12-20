package com.zfl.launcher.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.R
import com.zfl.launcher.update.ReleaseInfo
import com.zfl.launcher.update.UpdateState
import com.zfl.launcher.ui.theme.LocalAccent

/**
 * Settings › System › Software Update: the current or the new version, what changed, one
 * button that follows [UpdateState], and the update options. The UI only draws the state of
 * [com.zfl.launcher.update.UpdateManager].
 */
@Composable
fun UpdateScreen(vm: SettingsViewModel, actions: SettingsActions, onBack: () -> Unit) {
    val manager = vm.updates
    val state by manager.state.collectAsStateWithLifecycle()
    val updatedTo by manager.updatedTo.collectAsStateWithLifecycle()
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val prefs = settings.updates

    // While this screen is in front, a finished download installs right away and no progress
    // notification is shown; the "Updated to" line is shown during one visit only.
    LifecycleResumeEffect(manager) {
        manager.setScreenVisible(true)
        onPauseOrDispose { manager.setScreenVisible(false) }
    }
    DisposableEffect(manager) { onDispose { manager.dismissUpdatedBanner() } }

    val release = state.offered()
    val check = {
        if (manager.isFirstManualCheck() && prefs.notify) actions.requestUpdateNotifications()
        manager.checkNow()
    }

    SettingsPage(title = stringResource(R.string.update_title), onBack = onBack) {
        updatedTo?.let { version ->
            item { UpdatedLine(version) }
        }
        item {
            if (release != null) ReleaseCard(release) else CurrentVersionCard(actions.versionName, state)
        }
        if (release != null && release.notes.isNotBlank()) {
            item { SectionHeader(stringResource(R.string.update_whats_new)) }
            item { ReleaseNotesCard(release.notes) }
        }
        item {
            Spacer(Modifier.height(20.dp))
            UpdateAction(
                state = state,
                onCheck = check,
                onDownload = actions::downloadUpdate,
                onCancel = manager::cancelDownload,
                onInstall = actions::installUpdate,
                onOpenPage = { actions.openReleasePage(it) },
            )
        }
        val skippable = state is UpdateState.Available || state is UpdateState.Failed
        if (release != null && skippable && prefs.skippedVersion != release.version) {
            item { TextLink(stringResource(R.string.update_skip), onClick = { manager.skip(release.version) }) }
        }

        item { SectionHeader(stringResource(R.string.update_options_section)) }
        item {
            SettingsCard {
                SwitchRow(stringResource(R.string.update_auto_check), prefs.autoCheck, { on ->
                    vm.setUpdatePreferences { it.copy(autoCheck = on) }
                })
                SwitchRow(stringResource(R.string.update_notifications), prefs.notify, { on ->
                    vm.setUpdatePreferences { it.copy(notify = on) }
                    if (on) actions.requestUpdateNotifications()
                })
                SwitchRow(stringResource(R.string.update_wifi_only), prefs.wifiOnly, { on ->
                    vm.setUpdatePreferences { it.copy(wifiOnly = on) }
                })
            }
        }
    }
}

/** The release the state is about, if any. */
private fun UpdateState.offered(): ReleaseInfo? = when (this) {
    is UpdateState.Available -> release
    is UpdateState.Downloading -> release
    is UpdateState.ReadyToInstall -> release
    is UpdateState.Installing -> release
    is UpdateState.Failed -> release
    is UpdateState.ManualOnly -> release
    else -> null
}

/** The single main control: its text and action follow the state. */
@Composable
private fun UpdateAction(
    state: UpdateState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onOpenPage: (String) -> Unit,
) {
    when (state) {
        UpdateState.Idle, is UpdateState.UpToDate ->
            PrimaryButton(stringResource(R.string.update_check), onClick = onCheck)
        UpdateState.Checking ->
            PrimaryButton(stringResource(R.string.update_checking), onClick = {}, enabled = false)
        is UpdateState.Available ->
            PrimaryButton(stringResource(R.string.update_download_install), onClick = onDownload)
        is UpdateState.Downloading -> DownloadProgress(state, onCancel)
        is UpdateState.ReadyToInstall ->
            PrimaryButton(stringResource(R.string.update_install), onClick = onInstall)
        is UpdateState.Installing ->
            PrimaryButton(stringResource(R.string.update_installing), onClick = {}, enabled = false)
        is UpdateState.Failed -> {
            PrimaryButton(stringResource(R.string.update_try_again), onClick = if (state.release != null) onDownload else onCheck)
            SectionFooter(stringResource(state.reason.messageRes))
        }
        is UpdateState.ManualOnly -> {
            PrimaryButton(stringResource(R.string.update_open_release_page), onClick = { onOpenPage(state.release.pageUrl) })
            SectionFooter(stringResource(state.reason.messageRes))
        }
    }
}

/** A quiet accent text action under the button ("Skip This Version", "Cancel"). */
@Composable
internal fun TextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text,
        color = LocalAccent.current.primary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = SettingsStyle.RowPadding, vertical = 12.dp),
    )
}
