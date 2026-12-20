package com.zfl.launcher.data

import android.content.Context
import android.net.Uri
import com.zfl.launcher.settings.LauncherSettings
import com.zfl.launcher.settings.SettingsState
import com.zfl.launcher.ui.widgets.AppWidgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Android SAF bridge for reading and writing `.zfl` backups via [BackupArchive]. */
class BackupStorage(
    context: Context,
    private val settings: LauncherSettings,
    private val layoutRepository: LayoutRepository,
) {
    private val appContext = context.applicationContext
    private val appWidgets = AppWidgets.get(appContext)
    private val previewRoot = File(appContext.cacheDir, "backup-preview")

    fun currentStats(layout: LayoutData, state: SettingsState): BackupStats {
        val iconCount = state.customIcons.keys.count { settings.customIconFile(it).isFile }
        val photoCount = layout.allWidgets().count {
            it.kind == WidgetKind.Photo && it.photo != null && WidgetPhotos.file(appContext, it.id).isFile
        }
        return BackupArchive.computeStats(layout, state, iconCount, photoCount)
    }

    suspend fun exportToUri(uri: Uri, layout: LayoutData, appVersionName: String): Result<BackupManifest> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stream = appContext.contentResolver.openOutputStream(uri, "wt")
                    ?: appContext.contentResolver.openOutputStream(uri)
                    ?: error("Couldn't open output stream for backup")
                stream.use { output ->
                    BackupArchive.writeBackup(
                        output = output,
                        appVersionName = appVersionName,
                        layout = layout,
                        settings = settings.state.value,
                        iconFileForKey = settings::customIconFile,
                        widgetFileForId = { widgetId -> WidgetPhotos.file(appContext, widgetId) },
                    )
                }
            }
        }

    /**
     * Writes a backup to an app-private [target] file: into a temporary file first, renamed only
     * when complete, so a crash never leaves a half-written `.zfl` under the final name.
     */
    suspend fun exportToFile(target: File, layout: LayoutData, appVersionName: String): Result<BackupManifest> =
        withContext(Dispatchers.IO) {
            val temp = File(target.parentFile, target.name + ".tmp")
            runCatching {
                target.parentFile?.mkdirs()
                val manifest = temp.outputStream().use { output ->
                    BackupArchive.writeBackup(
                        output = output,
                        appVersionName = appVersionName,
                        layout = layout,
                        settings = settings.state.value,
                        iconFileForKey = settings::customIconFile,
                        widgetFileForId = { widgetId -> WidgetPhotos.file(appContext, widgetId) },
                    )
                }
                if (!temp.renameTo(target)) error("Couldn't move the backup into place")
                manifest
            }.onFailure { temp.delete() }
        }

    /** Like [previewFromUri], for a backup file in app storage (the pre-update backups). */
    suspend fun previewFromFile(file: File): Result<StagedBackup> = withContext(Dispatchers.IO) {
        clearPreviews()
        val stagingDir = File(previewRoot, UUID.randomUUID().toString())
        runCatching { file.inputStream() }.fold(
            onSuccess = { input -> input.use { BackupArchive.readBackup(it, stagingDir, appWidgets::isAlive) } },
            onFailure = { Result.failure(it) },
        )
    }

    suspend fun previewFromUri(uri: Uri): Result<StagedBackup> = withContext(Dispatchers.IO) {
        clearPreviews()
        val stagingDir = File(previewRoot, UUID.randomUUID().toString())
        val streamResult = runCatching {
            appContext.contentResolver.openInputStream(uri) ?: throw InvalidBackupException("Couldn't open backup file")
        }
        streamResult.fold(
            onSuccess = { input ->
                input.use { BackupArchive.readBackup(it, stagingDir, appWidgets::isAlive) }
            },
            onFailure = { Result.failure(it) },
        )
    }

    suspend fun restore(staged: StagedBackup): Result<Unit> = withContext(Dispatchers.IO) {
        if (settings.state.value.layoutLocked) {
            return@withContext Result.failure(IllegalStateException("Layout is locked"))
        }
        runCatching {
            BackupArchive.applyBackup(
                staged = staged,
                iconsDir = settings.customIconsDir(),
                widgetsDir = WidgetPhotos.dir(appContext),
                isAppWidgetAlive = appWidgets::isAlive,
                onLayoutApplied = { usedIds -> appWidgets.orphanIds(usedIds).forEach(appWidgets::deleteId) },
                saveLayout = layoutRepository::replace,
                saveSettings = settings::restore,
            )
        }.also {
            clearPreviews()
        }
    }

    fun clearPreviews() {
        previewRoot.deleteRecursively()
    }
}
