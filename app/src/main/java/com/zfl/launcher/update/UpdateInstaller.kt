package com.zfl.launcher.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import com.zfl.launcher.data.BackupStorage
import com.zfl.launcher.data.LayoutRepository
import com.zfl.launcher.settings.LauncherSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Installs a verified APK with a [PackageInstaller] session. The launcher's own process is
 * killed while it is replaced (and MIUI may wipe a home app's data after a crash loop), so the
 * settings and layout are written to disk and a `.zfl` backup is saved before the commit.
 */
class UpdateInstaller(context: Context) {
    private val appContext = context.applicationContext
    private val settings = LauncherSettings.get(appContext)
    private val layoutRepository = LayoutRepository.get(appContext)
    private val backups = BackupStorage(appContext, settings, layoutRepository)
    private val backupDirectory: File = File(appContext.filesDir, PreUpdateBackups.DIRECTORY)

    /**
     * Writes `pre-update-<old>-to-<new>.zfl` and keeps the newest two. Without a saved layout
     * (nothing arranged yet) there is nothing at risk and no backup is written.
     */
    suspend fun backUp(fromVersion: String, toVersion: String): Boolean = withContext(Dispatchers.IO) {
        settings.flush()
        val layout = layoutRepository.load() ?: return@withContext true
        // The repository saves asynchronously; write the current layout synchronously before the backup.
        runCatching { layoutRepository.replace(layout) }.onFailure { Log.w(TAG, "Couldn't save the layout", it) }
        val target = File(backupDirectory, PreUpdateBackups.fileName(fromVersion, toVersion))
        val result = backups.exportToFile(target, layout, fromVersion)
        result.onFailure { Log.w(TAG, "Pre-update backup failed", it) }
        if (result.isSuccess) {
            target.setLastModified(System.currentTimeMillis())
            PreUpdateBackups.toPrune(PreUpdateBackups.list(backupDirectory)).forEach { it.file.delete() }
        }
        result.isSuccess
    }

    /** Opens a session, copies [apk] into it and commits; the result arrives at [UpdateInstallReceiver]. */
    suspend fun install(apk: File, packageName: String): Unit = withContext(Dispatchers.IO) {
        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setSize(apk.length())
            setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
            // Skips the confirmation once ZFL is the installer of record of itself (Android 12+).
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) setRequestUpdateOwnership(true)
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite(apk.name, 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output, 64 * 1024) }
                    session.fsync(output)
                }
                val intent = Intent(appContext, UpdateInstallReceiver::class.java).setAction(ACTION_INSTALL_STATUS)
                // Mutable: the installer adds the status extras to this explicit intent.
                val pending = PendingIntent.getBroadcast(
                    appContext, sessionId, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
    }

    companion object {
        private const val TAG = "ZflUpdate"
        const val ACTION_INSTALL_STATUS: String = "com.zfl.launcher.action.UPDATE_INSTALL_STATUS"
    }
}

/** Receives the session status: asks the user to confirm, or reports success and failures. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UpdateInstaller.ACTION_INSTALL_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val manager = UpdateManager.get(context)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm == null || runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) {
                    manager.onInstallFinished(PackageInstaller.STATUS_FAILURE, "No confirmation activity")
                }
            }
            else -> manager.onInstallFinished(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        }
    }
}
