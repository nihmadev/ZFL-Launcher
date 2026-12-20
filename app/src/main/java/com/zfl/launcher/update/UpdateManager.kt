package com.zfl.launcher.update

import android.content.Context
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.util.Log
import com.zfl.launcher.settings.LauncherSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * The one owner of [state]: checks, downloads and installs run here, process-wide, so leaving
 * the Software Update screen doesn't stop a download. Nothing here runs on the main thread.
 */
class UpdateManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings = LauncherSettings.get(appContext)
    private val store = UpdateStore(appContext)
    private val checkLock = Mutex()
    private val installed: InstalledApp by lazy { UpdatePackages.installedApp(appContext) }
    private val checker: UpdateChecker by lazy { UpdateChecker(store, installed.versionName) }
    private val downloader: UpdateDownloader by lazy { UpdateDownloader(appContext, installed.versionName) }
    private val installer: UpdateInstaller by lazy { UpdateInstaller(appContext) }
    private var downloadJob: Job? = null
    @Volatile private var screenVisible = false

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    /** "Updated to …" shown once on the update screen after an update, null otherwise. */
    private val _updatedTo = MutableStateFlow<String?>(null)
    val updatedTo: StateFlow<String?> = _updatedTo

    init {
        scope.launch {
            if (store.recordRun(installed.versionCode, installed.versionName)) downloader.clear()
            _updatedTo.value = store.updatedTo
            // The last answer, so the screen and the badge show something before the next check.
            val cached = (ReleaseJson.parse(store.cachedBody) as? ReleaseParseResult.Ok)?.release
            if (_state.value == UpdateState.Idle) {
                _state.value = if (cached == null && store.lastCheckedAt <= 0L) UpdateState.Idle
                else UpdatePolicy.evaluate(cached, installed, store.lastCheckedAt)
            }
        }
    }

    /** Where the automatic pre-update backups are kept. */
    val backupDirectory: File = File(appContext.filesDir, PreUpdateBackups.DIRECTORY)

    /** The update screen is on screen: no progress notification, and the install starts by itself. */
    fun setScreenVisible(visible: Boolean) {
        screenVisible = visible
        if (visible) UpdateNotifications.cancelProgress(appContext)
        else (_state.value as? UpdateState.Downloading)?.let { UpdateNotifications.showProgress(appContext, it) }
    }

    fun dismissUpdatedBanner() {
        store.updatedTo = null
        _updatedTo.value = null
    }

    /** True only the first time the user checks by hand: the moment to ask for notifications. */
    fun isFirstManualCheck(): Boolean {
        if (store.notificationsAsked) return false
        store.notificationsAsked = true
        return true
    }

    /** "Check for Updates": always asks GitHub (the ETag keeps it cheap) and reports errors. */
    fun checkNow() {
        scope.launch { check(userInitiated = true) }
    }

    /** The settings opened: a quiet check when the last one is older than [UpdatePolicy.SETTINGS_INTERVAL_MS]. */
    fun checkIfDue() {
        if (!settings.state.value.updates.autoCheck) return
        scope.launch {
            if (UpdatePolicy.isCheckDue(System.currentTimeMillis(), store.lastCheckedAt, UpdatePolicy.SETTINGS_INTERVAL_MS)) {
                check(userInitiated = false)
            }
        }
    }

    /** The daily job: checks when due and posts one notification per new version. */
    suspend fun backgroundCheck() {
        if (!UpdatePolicy.isCheckDue(System.currentTimeMillis(), store.lastCheckedAt, UpdatePolicy.BACKGROUND_INTERVAL_MS)) return
        check(userInitiated = false, foreground = false)
        val release = (_state.value as? UpdateState.Available)?.release ?: return
        val prefs = settings.state.value.updates
        if (UpdatePolicy.shouldNotify(release, prefs.skippedVersion, store.notifiedVersion, prefs.notify) &&
            UpdateNotifications.showAvailable(appContext, release)
        ) {
            store.notifiedVersion = release.version
        }
    }

    private suspend fun check(userInitiated: Boolean, foreground: Boolean = true): Unit = checkLock.withLock {
        val before = _state.value
        if (before is UpdateState.Downloading || before is UpdateState.Installing || before is UpdateState.ReadyToInstall) return@withLock
        if (userInitiated) _state.value = UpdateState.Checking
        when (val result = checker.check()) {
            is CheckResult.Success -> {
                val next = UpdatePolicy.evaluate(result.release, installed, result.checkedAt)
                _state.value = next
                // Seen in the settings (badge, screen): the daily job doesn't notify about it again.
                if (foreground && next is UpdateState.Available) store.notifiedVersion = next.release.version
            }
            is CheckResult.Error -> if (userInitiated) {
                _state.value = UpdateState.Failed(result.reason, offeredRelease(before))
            }
        }
        Unit
    }

    /** "Download and Install". */
    fun download() {
        val release = offeredRelease(_state.value) ?: return
        if (downloadJob?.isActive == true) return
        val metered = appContext.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        if (!UpdatePolicy.downloadAllowed(settings.state.value.updates.wifiOnly, metered)) {
            _state.value = UpdateState.Failed(UpdateFailure.MeteredNetwork, release)
            return
        }
        _state.value = UpdateState.Downloading(release, 0L, release.apkSize)
        downloadJob = scope.launch {
            val result = downloader.download(release, installed) { downloaded ->
                val progress = UpdateState.Downloading(release, downloaded, release.apkSize)
                _state.value = progress
                if (!screenVisible) UpdateNotifications.showProgress(appContext, progress)
            }
            UpdateNotifications.cancelProgress(appContext)
            when (result) {
                is DownloadResult.Verified -> {
                    _state.value = UpdateState.ReadyToInstall(release)
                    if (screenVisible && canInstall()) install()
                }
                is DownloadResult.Failed -> _state.value = UpdateState.Failed(result.reason, release)
                is DownloadResult.Manual -> _state.value = UpdateState.ManualOnly(result.reason, release)
            }
        }
    }

    fun cancelDownload() {
        val current = _state.value as? UpdateState.Downloading ?: return
        downloadJob?.cancel()
        downloadJob = null
        UpdateNotifications.cancelProgress(appContext)
        downloader.clear()
        _state.value = UpdateState.Available(current.release)
    }

    /** Whether the system lets ZFL install packages ("Install unknown apps"). */
    fun canInstall(): Boolean = appContext.packageManager.canRequestPackageInstalls()

    /** "Install": backup, then the system installer. */
    fun install() {
        val release = (_state.value as? UpdateState.ReadyToInstall)?.release ?: return
        _state.value = UpdateState.Installing(release)
        scope.launch {
            val apk = downloader.apkFile(release)
            // Verified again: the file could have been removed since (storage cleanup).
            val verified = if (apk.isFile) downloader.verify(apk, installed) else DownloadResult.Failed(UpdateFailure.Network)
            if (verified !is DownloadResult.Verified) {
                _state.value = when (verified) {
                    is DownloadResult.Manual -> UpdateState.ManualOnly(verified.reason, release)
                    else -> UpdateState.Available(release)
                }
                return@launch
            }
            if (!installer.backUp(installed.versionName, release.version)) {
                _state.value = UpdateState.Failed(UpdateFailure.BackupFailed, release)
                return@launch
            }
            runCatching { installer.install(apk, installed.packageName) }.onFailure {
                Log.w(TAG, "Couldn't start the install", it)
                _state.value = UpdateState.Failed(UpdateFailure.InstallFailed, release)
            }
        }
    }

    /** From [UpdateInstallReceiver]. On success the process is usually gone before this runs. */
    fun onInstallFinished(status: Int, message: String?) {
        val release = (_state.value as? UpdateState.Installing)?.release
        Log.i(TAG, "Install status $status: $message")
        _state.value = when {
            status == PackageInstaller.STATUS_SUCCESS -> UpdateState.Idle
            release == null -> _state.value
            // Dismissed system dialog: the verified APK is still there.
            status == PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateState.ReadyToInstall(release)
            else -> UpdateState.Failed(UpdateFailure.InstallFailed, release)
        }
    }

    /** "Skip This Version". */
    fun skip(version: String) {
        settings.updateUpdates { it.copy(skippedVersion = version) }
        UpdateNotifications.cancelAvailable(appContext)
    }

    /** The release still offered in [state], for retries after a failure. */
    private fun offeredRelease(state: UpdateState): ReleaseInfo? = when (state) {
        is UpdateState.Available -> state.release
        is UpdateState.Failed -> state.release
        is UpdateState.ReadyToInstall -> state.release
        else -> null
    }

    companion object {
        private const val TAG = "ZflUpdate"

        @Volatile
        private var instance: UpdateManager? = null

        fun get(context: Context): UpdateManager =
            instance ?: synchronized(this) { instance ?: UpdateManager(context).also { instance = it } }
    }
}
