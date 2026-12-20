package com.zfl.launcher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.PackageInstaller
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Installs and updates of other apps in progress, in every profile, from the
 * [PackageInstaller] sessions [LauncherApps] shares with launchers. Only sessions that name
 * their package up front are shown: stores do (`SessionParams.setAppPackageName`), a plain
 * `adb install` does not. Keyed by [AppInstall.key].
 *
 * Session events arrive on one background thread, which alone touches [sessions]; reading a
 * session list is a binder call carrying icons, so it never runs on the main thread. A
 * successful session stays [AppInstall.finished] for [FINISHED_LINGER_MS], long enough for
 * the app to appear in [AppRepository] and for its icon to reveal itself.
 */
class InstallSessions(context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val ownPackage = context.packageName
    private val worker = Executors.newSingleThreadScheduledExecutor { Thread(it, "zfl-installs") }

    private val _installs = MutableStateFlow<Map<String, AppInstall>>(emptyMap())
    val installs: StateFlow<Map<String, AppInstall>> = _installs

    /** By session id; touched only on [worker]. */
    private val sessions = HashMap<Int, AppInstall>()

    /** Sessions that are not shown (system updates, ZFL itself): their progress needs no reload. */
    private val ignored = HashSet<Int>()

    private val callback = object : PackageInstaller.SessionCallback() {
        override fun onCreated(sessionId: Int) = reload()
        override fun onBadgingChanged(sessionId: Int) = reload(badged = sessionId)
        override fun onActiveChanged(sessionId: Int, active: Boolean) =
            update(sessionId) { it.copy(active = active) }

        override fun onProgressChanged(sessionId: Int, progress: Float) =
            update(sessionId) { it.copy(progress = progress) }

        override fun onFinished(sessionId: Int, success: Boolean) {
            val session = sessions[sessionId] ?: return
            if (success) {
                sessions[sessionId] = session.copy(progress = 1f, active = false, finished = true)
                worker.schedule({ remove(sessionId) }, FINISHED_LINGER_MS, TimeUnit.MILLISECONDS)
            } else {
                sessions.remove(sessionId)
            }
            publish()
        }
    }

    init {
        launcherApps.registerPackageInstallerSessionCallback(worker, callback)
        worker.execute { reload() }
    }

    /** Re-reads every session; [badged] is the one whose label or icon has just changed. */
    private fun reload(badged: Int? = null) {
        val infos = runCatching { launcherApps.allPackageInstallerSessions }
            .onFailure { Log.w(TAG, "Cannot read install sessions", it) }
            .getOrNull() ?: return
        val next = HashMap<Int, AppInstall>()
        ignored.clear()
        infos.forEach { info ->
            val install = info.toInstall(sessions[info.sessionId], bumpIcon = info.sessionId == badged)
            if (install != null) next[info.sessionId] = install else ignored += info.sessionId
        }
        // Finished sessions are gone from the system's list but still revealing their icon.
        sessions.forEach { (id, install) -> if (install.finished) next[id] = install }
        sessions.clear()
        sessions.putAll(next)
        publish()
    }

    private fun update(sessionId: Int, change: (AppInstall) -> AppInstall) {
        if (sessionId in ignored) return
        val session = sessions[sessionId] ?: return reload()
        val next = change(session)
        if (next == session) return
        sessions[sessionId] = next
        publish()
    }

    private fun remove(sessionId: Int) {
        if (sessions.remove(sessionId) != null) publish()
    }

    /** A package has at most one session that matters: the newest one. */
    private fun publish() {
        _installs.value = sessions.values.sortedBy { it.sessionId }.associateBy { it.key }
    }

    private fun PackageInstaller.SessionInfo.toInstall(previous: AppInstall?, bumpIcon: Boolean): AppInstall? {
        val packageName = appPackageName ?: return null
        // Staged (APEX, mainline) and parent sessions are system updates, not apps on the Home Screen.
        if (isStaged || isMultiPackage || packageName == ownPackage) return null
        val version = previous?.iconVersion ?: 0
        return AppInstall(
            sessionId = sessionId,
            packageName = packageName,
            profile = profileId(user),
            label = appLabel?.toString()?.takeIf { it.isNotBlank() },
            icon = appIcon,
            iconVersion = if (bumpIcon) version + 1 else version,
            progress = progress,
            active = isActive,
            installer = installerPackageName,
        )
    }

    /** Must be called when the owner is destroyed. */
    fun close() {
        launcherApps.unregisterPackageInstallerSessionCallback(callback)
        worker.shutdownNow()
    }

    private companion object {
        const val TAG = "ZflInstalls"
        const val FINISHED_LINGER_MS = 3_000L
    }
}
