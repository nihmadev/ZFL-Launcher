package com.zfl.launcher.update

/** What the Software Update screen shows. The UI only draws this state. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAt: Long) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState

    /** [downloaded] of [total] bytes; the APK is verified once it is complete. */
    data class Downloading(val release: ReleaseInfo, val downloaded: Long, val total: Long) : UpdateState {
        val progress: Float get() = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
    }

    /** A verified APK waits for the user (unknown-apps permission, or the system dialog was dismissed). */
    data class ReadyToInstall(val release: ReleaseInfo) : UpdateState
    data class Installing(val release: ReleaseInfo) : UpdateState

    /** [release] is still offered after the failure when there was one. */
    data class Failed(val reason: UpdateFailure, val release: ReleaseInfo?) : UpdateState

    /** This build can't install the release itself; the user updates from the release page. */
    data class ManualOnly(val reason: ManualReason, val release: ReleaseInfo) : UpdateState
}

enum class UpdateFailure {
    /** Offline, timeout or an HTTP error. */
    Network,
    /** GitHub's unauthenticated request limit was reached. */
    RateLimited,
    /** The release or checksum file could not be read. */
    InvalidRelease,
    /** "Download on Wi-Fi Only" is on and the current network is metered. */
    MeteredNetwork,
    NotEnoughSpace,
    /** The downloaded file doesn't match its published SHA-256. */
    ChecksumMismatch,
    /** The APK is another app, or not newer than the installed one. */
    WrongPackage,
    /** The `.zfl` backup before installing could not be written; nothing was installed. */
    BackupFailed,
    /** The system installer reported an error. */
    InstallFailed,
}

enum class ManualReason {
    /** A debuggable build: release APKs are signed with another key. */
    DebugBuild,
    /** The release is signed with another certificate than the installed app. */
    DifferentSignature,
}

/** The installed app, as compared with a release. */
data class InstalledApp(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    /** SHA-256 digests (hex) of the current signing certificates. */
    val signers: Set<String>,
    val debuggable: Boolean,
)

/** What a downloaded APK declares. */
data class ArchiveFacts(
    val packageName: String,
    val versionCode: Long,
    val signers: Set<String>,
    /** Earlier certificates of a rotated signing key (APK signature scheme v3), oldest first. */
    val signerHistory: List<String>,
)

enum class ArchiveCheck { Ok, WrongPackage, NotNewer, DifferentSignature }

/** Pure decisions of the updater; the Android side only gathers inputs and acts on them. */
object UpdatePolicy {
    /** Background checks: about once a day (the job may run a few hours early within its flex). */
    const val BACKGROUND_INTERVAL_MS: Long = 20L * 60 * 60 * 1000
    /** Quiet check when the settings open. */
    const val SETTINGS_INTERVAL_MS: Long = 12L * 60 * 60 * 1000

    /** Whether a check is due; a clock moved backwards counts as due. */
    fun isCheckDue(now: Long, lastCheckedAt: Long, interval: Long): Boolean =
        lastCheckedAt <= 0L || now < lastCheckedAt || now - lastCheckedAt >= interval

    /** Whether [release] is newer than [installed]: by version name, and by versionCode when the notes state one. */
    fun isNewer(release: ReleaseInfo, installed: InstalledApp): Boolean =
        VersionComparator.isNewer(release.version, installed.versionName) &&
            (release.versionCode == null || release.versionCode > installed.versionCode)

    /** The state after a successful check. */
    fun evaluate(release: ReleaseInfo?, installed: InstalledApp, checkedAt: Long): UpdateState = when {
        release == null || !isNewer(release, installed) -> UpdateState.UpToDate(checkedAt)
        installed.debuggable -> UpdateState.ManualOnly(ManualReason.DebugBuild, release)
        else -> UpdateState.Available(release)
    }

    /** One notification per version, never for a skipped one, only when the user wants them. */
    fun shouldNotify(release: ReleaseInfo, skippedVersion: String?, notifiedVersion: String?, enabled: Boolean): Boolean =
        enabled && release.version != skippedVersion && release.version != notifiedVersion

    /** The red dot on "Software Update" in the settings. */
    fun showsBadge(state: UpdateState, skippedVersion: String?): Boolean {
        val release = when (state) {
            is UpdateState.Available -> state.release
            is UpdateState.ReadyToInstall -> state.release
            is UpdateState.ManualOnly -> state.release
            else -> return false
        }
        return release.version != skippedVersion
    }

    fun downloadAllowed(wifiOnly: Boolean, metered: Boolean): Boolean = !wifiOnly || !metered

    /** Room for the download, the installer's copy of it and the installed app. */
    fun hasRoomFor(apkSize: Long, usableBytes: Long): Boolean = usableBytes >= apkSize * 3 + SPACE_MARGIN_BYTES

    private const val SPACE_MARGIN_BYTES: Long = 32L * 1024 * 1024

    /**
     * The APK must be this app, strictly newer, and signed by the installed certificate (or a
     * rotated key whose history contains it, which Android also accepts as an update).
     */
    fun checkArchive(archive: ArchiveFacts, installed: InstalledApp): ArchiveCheck = when {
        archive.packageName != installed.packageName -> ArchiveCheck.WrongPackage
        archive.versionCode <= installed.versionCode -> ArchiveCheck.NotNewer
        installed.signers.isEmpty() || archive.signers.isEmpty() -> ArchiveCheck.DifferentSignature
        archive.signers == installed.signers -> ArchiveCheck.Ok
        installed.signers.size == 1 && installed.signers.first() in archive.signerHistory -> ArchiveCheck.Ok
        else -> ArchiveCheck.DifferentSignature
    }
}
