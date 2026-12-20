package com.zfl.launcher.data

import android.graphics.Bitmap

/** What an icon of an app being installed says under it, like iOS. */
enum class InstallPhase {
    /** Queued: the installer has not started writing yet. */
    Waiting,
    /** The app is being downloaded (written into the session). */
    Loading,
    /** Downloaded; the system is installing it. */
    Installing,
    /** Installed successfully: the icon reveals itself and the name returns. */
    Done,
}

/**
 * One [android.content.pm.PackageInstaller] session of another app's install or update, as
 * [InstallSessions] reports it. [label] and [icon] come from the installer and may be missing.
 */
data class AppInstall(
    val sessionId: Int,
    val packageName: String,
    /** Profile id ([profileId]) the app is installed for. */
    val profile: String,
    val label: String?,
    val icon: Bitmap?,
    /** Changes whenever the installer sets a new label or icon, so icon caches reload. */
    val iconVersion: Int,
    /** 0..1, see [installPhase]. */
    val progress: Float,
    val active: Boolean,
    /** Package of the app store that runs the session, opened when the icon is tapped. */
    val installer: String?,
    val finished: Boolean = false,
) {
    /** Same as the app's notification [badgeKey]: one per package and profile. */
    val key: String get() = badgeKey(packageName, profile)

    /** Layout key of its Home Screen placeholder while the app is not installed yet. */
    val pendingKey: String get() = pendingAppKey(packageName, profile)

    val phase: InstallPhase get() = installPhase(progress, active, finished)
}

/**
 * The platform reports writing the APKs as 0..[INSTALLING_FROM] of a session's progress and
 * the install itself as the rest (`PackageInstallerSession`: client progress × 0.8 + internal × 0.2).
 */
const val INSTALLING_FROM: Float = 0.8f

fun installPhase(progress: Float, active: Boolean, finished: Boolean): InstallPhase = when {
    finished -> InstallPhase.Done
    progress >= INSTALLING_FROM -> InstallPhase.Installing
    // An inactive session with progress is between two writes, not queued: don't flicker back.
    progress <= 0f && !active -> InstallPhase.Waiting
    else -> InstallPhase.Loading
}

/** Activity part of a placeholder key: no class name can contain ':'. */
private const val PENDING_ACTIVITY = ":install"

/**
 * Layout key ([AppItem.appKey]) of an app that is still being installed. It has the shape of
 * [AppInfo.key] ("package/activity#profile"), so [userOf] and the layout operations treat it
 * like any app, and [promotePendingApps] hands its slot to the real app once it is installed.
 */
fun pendingAppKey(packageName: String, profile: String): String = "$packageName/$PENDING_ACTIVITY#$profile"

fun isPendingAppKey(appKey: String): Boolean = appKey.substringBeforeLast('#').endsWith("/$PENDING_ACTIVITY")

/** Package and profile of an app key, in the [AppInstall.key] form. */
fun installKeyOf(appKey: String): String = badgeKey(appKey.substringBefore('/'), userOf(appKey))

/**
 * Placeholder keys for the sessions in [installing] ([AppInstall.pendingKey], oldest first)
 * whose app is not installed yet: an update of an installed app draws its progress on the
 * existing icon instead. [installed] lists every installed app, hidden ones included.
 */
fun pendingAppKeys(installing: List<String>, installed: Collection<String>): List<String> {
    val packages = installed.mapTo(HashSet(), ::installKeyOf)
    return installing.filter { installKeyOf(it) !in packages }.distinct()
}

/**
 * Gives each placeholder of an app that has just been installed to the app itself: the first
 * of its [installed] activities that is not on the Home Screen yet takes the placeholder's slot
 * (page, dock or folder, cell). A removed placeholder makes the app removed, so "App Library
 * only" and "Remove from Home Screen" still hold. Placeholders whose app is not installed stay.
 */
fun LayoutData.promotePendingApps(installed: List<String>): LayoutData {
    val placed = allAppKeys()
    val pending = (placed + removed).filter(::isPendingAppKey)
    if (pending.isEmpty()) return this
    val renames = HashMap<String, String>()
    pending.forEach { key ->
        installed.firstOrNull { it !in placed && it !in renames.values && installKeyOf(it) == installKeyOf(key) }
            ?.let { renames[key] = it }
    }
    if (renames.isEmpty()) return this
    fun rename(key: String): String = renames[key] ?: key
    fun rename(item: HomeItem): HomeItem = when (item) {
        is AppItem -> AppItem(rename(item.appKey))
        is FolderItem -> item.copy(apps = item.apps.map(::rename))
        else -> item
    }
    return copy(
        pages = pages.map { page -> page.map(::rename) },
        dock = dock.map(::rename),
        removed = removed.mapTo(HashSet(), ::rename),
        cells = cells.mapKeys { (id, _) -> rename(id) },
    )
}
