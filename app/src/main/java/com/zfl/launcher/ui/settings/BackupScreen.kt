package com.zfl.launcher.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.R
import com.zfl.launcher.data.BackupStats
import com.zfl.launcher.data.StagedBackup
import com.zfl.launcher.data.UnsupportedBackupVersionException
import com.zfl.launcher.update.PreUpdateBackup
import com.zfl.launcher.ui.shape.ContinuousRoundedShape
import com.zfl.launcher.ui.shape.shapeBorder
import com.zfl.launcher.ui.theme.LocalAccent
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

/** Full launcher backup and restore using `.zfl` archives via Storage Access Framework. */
@Composable
fun BackupScreen(vm: SettingsViewModel, actions: SettingsActions, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val appsSnapshot by vm.repository.snapshot.collectAsStateWithLifecycle()

    val currentStats = remember(settings, layout, appsSnapshot) { vm.backupSummary() }
    var busy by remember { mutableStateOf(false) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var staged by remember { mutableStateOf<StagedBackup?>(null) }
    var confirming by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { vm.clearBackupPreview() }
    }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        errorRes = null
        scope.launch {
            vm.exportBackup(uri, actions.versionName)
                .onSuccess {
                    Toast.makeText(context, R.string.backup_export_done, Toast.LENGTH_SHORT).show()
                }
                .onFailure {
                    errorRes = R.string.backup_export_failed
                }
            busy = false
        }
    }

    // The automatic backups written before installing updates (Software Update).
    var preUpdateBackups by remember { mutableStateOf(emptyList<PreUpdateBackup>()) }
    LaunchedEffect(Unit) { preUpdateBackups = vm.preUpdateBackups() }

    val preview: (suspend () -> Result<StagedBackup>) -> Unit = { read ->
        busy = true
        errorRes = null
        staged = null
        scope.launch {
            read()
                .onSuccess { staged = it }
                .onFailure { error ->
                    errorRes = if (error is UnsupportedBackupVersionException) {
                        R.string.backup_unsupported_version
                    } else {
                        R.string.backup_invalid_file
                    }
                }
            busy = false
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) preview { vm.previewBackup(uri) }
    }

    SettingsPage(title = stringResource(R.string.backup_title), onBack = onBack) {
        if (busy) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    color = LocalAccent.current.primary,
                    trackColor = Color.White.copy(alpha = 0.15f),
                )
            }
        }

        item { SectionHeader(stringResource(R.string.backup_export_section)) }
        item { BackupStatsCard(currentStats) }
        item { SectionFooter(stringResource(R.string.backup_export_note)) }
        item {
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = stringResource(R.string.backup_export_button),
                onClick = { createLauncher.launch("zfl-backup-${LocalDate.now()}.zfl") },
                enabled = !busy,
            )
        }

        item { SectionHeader(stringResource(R.string.backup_restore_section)) }
        item {
            SettingsCard {
                NavRow(
                    icon = Icons.Rounded.FolderOpen,
                    title = stringResource(R.string.backup_choose_file),
                    onClick = if (busy) null else ({ openLauncher.launch(arrayOf("*/*")) }),
                    tileColor = SettingsStyle.Tile.Blue,
                )
            }
        }

        if (preUpdateBackups.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.backup_pre_update_section)) }
            item {
                SettingsCard {
                    preUpdateBackups.forEach { backup ->
                        val date = remember(backup.createdAt) {
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(backup.createdAt))
                        }
                        NavRow(
                            icon = Icons.Rounded.History,
                            title = stringResource(R.string.backup_pre_update_row, backup.fromVersion, backup.toVersion),
                            onClick = if (busy) null else ({ preview { vm.previewBackupFile(backup.file) } }),
                            value = date,
                            showChevron = !busy,
                        )
                    }
                }
            }
        }

        errorRes?.let { resId ->
            item { SectionFooter(stringResource(resId)) }
        }

        staged?.let { previewBackup ->
            val preview = previewBackup.preview
            val manifest = preview.manifest
            val stats = manifest.stats

            item { SectionHeader(stringResource(R.string.backup_preview_section)) }
            item {
                val formattedDate = remember(manifest.createdAtMillis) {
                    if (manifest.createdAtMillis > 0L) {
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(Date(manifest.createdAtMillis))
                    } else "—"
                }
                SettingsCard {
                    BackupInfoRow(stringResource(R.string.backup_date), formattedDate)
                    BackupInfoRow(stringResource(R.string.backup_version), manifest.appVersionName.ifBlank { "—" })
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                BackupStatsCard(stats)
            }
            if (preview.missingAppWidgets > 0) {
                item { SectionFooter(stringResource(R.string.backup_app_widgets_warning, preview.missingAppWidgets)) }
            }
            if (settings.layoutLocked) {
                item { SectionFooter(stringResource(R.string.backup_locked)) }
                item {
                    Spacer(Modifier.height(12.dp))
                    SettingsCard { SwitchRow(stringResource(R.string.layout_lock), true, vm.settings::setLayoutLocked) }
                }
            }
            item {
                Spacer(Modifier.height(20.dp))
                PrimaryButton(
                    text = stringResource(R.string.backup_restore_button),
                    onClick = { confirming = true },
                    enabled = !settings.layoutLocked && !busy,
                )
            }
        }
    }

    val currentStaged = staged
    if (confirming && currentStaged != null) {
        ConfirmRestoreDialog(
            onConfirm = {
                confirming = false
                busy = true
                errorRes = null
                scope.launch {
                    vm.restoreBackup(currentStaged)
                        .onSuccess {
                            staged = null
                            Toast.makeText(context, R.string.backup_restore_done, Toast.LENGTH_SHORT).show()
                            onBack()
                        }
                        .onFailure {
                            errorRes = R.string.backup_invalid_file
                        }
                    busy = false
                }
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun BackupStatsCard(stats: BackupStats) {
    SettingsCard {
        BackupInfoRow(stringResource(R.string.import_pages), stats.pages.toString())
        BackupInfoRow(stringResource(R.string.import_folders), stats.folders.toString())
        BackupInfoRow(stringResource(R.string.import_apps_on_home), stats.apps.toString())
        BackupInfoRow(stringResource(R.string.backup_dock), stats.dockItems.toString())
        BackupInfoRow(stringResource(R.string.backup_widgets), stats.builtInWidgets.toString())
        BackupInfoRow(stringResource(R.string.backup_custom_icons), stats.customIcons.toString())
        BackupInfoRow(stringResource(R.string.backup_widget_photos), stats.widgetPhotos.toString())
    }
}

@Composable
private fun BackupInfoRow(title: String, value: String) {
    SettingsRow(onClick = null) {
        RowTitle(title, modifier = Modifier.weight(1f))
        Text(value, color = SettingsStyle.SecondaryText, fontSize = 16.sp)
    }
}

@Composable
private fun ConfirmRestoreDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val shape = ContinuousRoundedShape(20.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(290.dp)
                .background(Color(0xF02C2C2E), shape)
                .shapeBorder(1.dp, SettingsStyle.CardStroke, shape),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 16.dp)) {
                Text(
                    stringResource(R.string.backup_confirm_title),
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.backup_confirm_message),
                    color = SettingsStyle.SecondaryText,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.15f)))
            Row(Modifier.height(48.dp)) {
                BackupAlertButton(stringResource(R.string.action_cancel), bold = false, modifier = Modifier.weight(1f), onClick = onDismiss)
                Box(Modifier.width(0.5.dp).height(48.dp).background(Color.White.copy(alpha = 0.15f)))
                BackupAlertButton(stringResource(R.string.backup_restore_button), bold = true, modifier = Modifier.weight(1f), onClick = onConfirm)
            }
        }
    }
}

@Composable
private fun BackupAlertButton(text: String, bold: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(48.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = LocalAccent.current.primary, fontSize = 17.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)
    }
}
