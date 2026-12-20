package com.zfl.launcher.update

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.os.storage.StorageManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Outcome of downloading and verifying a release APK. */
sealed interface DownloadResult {
    data class Verified(val file: File) : DownloadResult
    data class Failed(val reason: UpdateFailure) : DownloadResult
    data class Manual(val reason: ManualReason) : DownloadResult
}

/**
 * Downloads a release APK into the app's no-backup storage and verifies it before anything
 * installs it: the size and SHA-256 published with the release, then the package name, a higher
 * versionCode and the installed signing certificate. A file that fails any check is deleted.
 * A broken connection is not resumed; the next attempt starts over.
 */
class UpdateDownloader(context: Context, private val versionName: String) {
    private val appContext = context.applicationContext
    val directory: File = File(appContext.noBackupFilesDir, "update")

    fun apkFile(release: ReleaseInfo): File = File(directory, ReleaseJson.apkName(release.version))

    /** Removes every downloaded or partial APK. */
    fun clear() {
        directory.listFiles()?.forEach { it.delete() }
    }

    suspend fun download(
        release: ReleaseInfo,
        installed: InstalledApp,
        onProgress: (downloaded: Long) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        clear()
        directory.mkdirs()
        if (!UpdatePolicy.hasRoomFor(release.apkSize, allocatableBytes())) {
            return@withContext DownloadResult.Failed(UpdateFailure.NotEnoughSpace)
        }
        val target = apkFile(release)
        val partial = File(directory, target.name + ".part")
        try {
            val expected = fetchChecksum(release) ?: return@withContext DownloadResult.Failed(UpdateFailure.InvalidRelease)
            val digest = fetchApk(release, partial, onProgress)
            if (digest == null) {
                partial.delete()
                return@withContext DownloadResult.Failed(UpdateFailure.Network)
            }
            if (!digest.equals(expected, ignoreCase = true)) {
                Log.w(TAG, "SHA-256 mismatch for ${target.name}")
                partial.delete()
                return@withContext DownloadResult.Failed(UpdateFailure.ChecksumMismatch)
            }
            if (!partial.renameTo(target)) throw IOException("Couldn't move the download into place")
            verify(target, installed)
        } catch (e: IOException) {
            Log.w(TAG, "Download failed", e)
            partial.delete()
            target.delete()
            DownloadResult.Failed(UpdateFailure.Network)
        } finally {
            // Cancellation (and every other exit) leaves no partial file behind.
            partial.delete()
        }
    }

    /** Free space including cached data the system may clear; unknown counts as enough (the installer checks too). */
    private fun allocatableBytes(): Long {
        val storage = appContext.getSystemService(StorageManager::class.java)
        return runCatching { storage.getAllocatableBytes(storage.getUuidForPath(directory)) }.getOrDefault(Long.MAX_VALUE)
    }

    /** Package, versionCode and signature of an already downloaded [file]; deletes it unless it passes. */
    fun verify(file: File, installed: InstalledApp): DownloadResult {
        val archive = UpdatePackages.archiveFacts(appContext, file)
        val check = archive?.let { UpdatePolicy.checkArchive(it, installed) } ?: ArchiveCheck.WrongPackage
        if (check == ArchiveCheck.Ok) return DownloadResult.Verified(file)
        Log.w(TAG, "Rejected ${file.name}: $check")
        file.delete()
        return when (check) {
            ArchiveCheck.DifferentSignature -> DownloadResult.Manual(ManualReason.DifferentSignature)
            else -> DownloadResult.Failed(UpdateFailure.WrongPackage)
        }
    }

    private fun fetchChecksum(release: ReleaseInfo): String? {
        val connection = UpdateHttp.open(release.sha256Url, versionName)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("Checksum: HTTP ${connection.responseCode}")
            val text = connection.inputStream.use { UpdateHttp.readBounded(it, ReleaseJson.MAX_CHECKSUM_BYTES.toInt()) }
            return ReleaseJson.parseSha256File(text, ReleaseJson.apkName(release.version))
        } finally {
            connection.disconnect()
        }
    }

    /** Streams the APK into [partial], hashing it on the way; null when its length is wrong. */
    private suspend fun fetchApk(release: ReleaseInfo, partial: File, onProgress: (Long) -> Unit): String? {
        val connection = UpdateHttp.open(release.apkUrl, versionName)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("APK: HTTP ${connection.responseCode}")
            val declared = connection.contentLengthLong
            if (declared >= 0 && declared != release.apkSize) throw IOException("APK length $declared, expected ${release.apkSize}")
            return connection.inputStream.use { input ->
                partial.outputStream().use { output -> copyHashing(input, output, release.apkSize, onProgress) }
            }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun copyHashing(input: InputStream, output: java.io.OutputStream, size: Long, onProgress: (Long) -> Unit): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        var reported = -1
        while (true) {
            coroutineContext.ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > size) return null
            digest.update(buffer, 0, read)
            output.write(buffer, 0, read)
            val percent = (total * 100 / size).toInt()
            if (percent != reported) {
                reported = percent
                onProgress(total)
            }
        }
        return if (total == size) Sha256.hex(digest.digest()) else null
    }

    private companion object {
        const val TAG = "ZflUpdate"
    }
}

/** SHA-256 helpers. */
object Sha256 {
    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    fun ofFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return hex(digest.digest())
    }

    fun matches(file: File, expectedHex: String): Boolean = ofFile(file).equals(expectedHex.trim(), ignoreCase = true)
}

/** Reads package facts from the [PackageManager]. */
object UpdatePackages {
    fun installedApp(context: Context): InstalledApp {
        val pm = context.packageManager
        val info = packageInfo(pm, context.packageName)
        return InstalledApp(
            packageName = context.packageName,
            versionName = info.versionName.orEmpty(),
            versionCode = info.longVersionCode,
            signers = info.signingInfo?.apkContentsSigners?.digests().orEmpty(),
            debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
        )
    }

    fun archiveFacts(context: Context, file: File): ArchiveFacts? {
        val pm = context.packageManager
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        }.getOrNull() ?: return null
        val signing = info.signingInfo ?: return null
        return ArchiveFacts(
            packageName = info.packageName,
            versionCode = info.longVersionCode,
            signers = signing.apkContentsSigners.digests(),
            signerHistory = if (signing.hasMultipleSigners()) emptyList() else signing.signingCertificateHistory.orEmpty().map { it.digest() },
        )
    }

    private fun packageInfo(pm: PackageManager, packageName: String): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }

    private fun Array<Signature>?.digests(): Set<String> = this?.map { it.digest() }?.toSet().orEmpty()

    private fun Signature.digest(): String = Sha256.hex(MessageDigest.getInstance("SHA-256").digest(toByteArray()))
}
