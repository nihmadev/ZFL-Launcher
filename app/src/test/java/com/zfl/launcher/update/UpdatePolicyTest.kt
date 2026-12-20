package com.zfl.launcher.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class UpdatePolicyTest {
    private val installed = InstalledApp("com.zfl.launcher", "0.3.0", 3, setOf("aa"), debuggable = false)

    private fun release(version: String = "0.4.0", code: Long? = 4) = ReleaseInfo(
        version = version, versionCode = code, publishedAt = 0, notes = "",
        apkUrl = "u", apkSize = 1000, sha256Url = "s", pageUrl = "p",
    )

    @Test
    fun newerReleaseIsAvailable() {
        assertEquals(UpdateState.Available(release()), UpdatePolicy.evaluate(release(), installed, 10))
    }

    @Test
    fun sameOrOlderReleaseIsUpToDate() {
        assertEquals(UpdateState.UpToDate(10), UpdatePolicy.evaluate(release("0.3.0", 3), installed, 10))
        assertEquals(UpdateState.UpToDate(10), UpdatePolicy.evaluate(release("0.2.9", 2), installed, 10))
        assertEquals(UpdateState.UpToDate(10), UpdatePolicy.evaluate(null, installed, 10))
    }

    @Test
    fun versionCodeMustAlsoBeHigherWhenStated() {
        assertFalse(UpdatePolicy.isNewer(release("0.4.0", 3), installed))
        assertTrue(UpdatePolicy.isNewer(release("0.4.0", null), installed))
    }

    @Test
    fun debugBuildsOnlyUpdateManually() {
        val state = UpdatePolicy.evaluate(release(), installed.copy(debuggable = true), 10)
        assertEquals(UpdateState.ManualOnly(ManualReason.DebugBuild, release()), state)
    }

    @Test
    fun throttling() {
        val day = UpdatePolicy.BACKGROUND_INTERVAL_MS
        assertTrue(UpdatePolicy.isCheckDue(now = 1000, lastCheckedAt = 0, interval = day))
        assertFalse(UpdatePolicy.isCheckDue(now = 1000 + day - 1, lastCheckedAt = 1000, interval = day))
        assertTrue(UpdatePolicy.isCheckDue(now = 1000 + day, lastCheckedAt = 1000, interval = day))
        // A clock set back must not block checks forever.
        assertTrue(UpdatePolicy.isCheckDue(now = 500, lastCheckedAt = 1000, interval = day))
        assertFalse(UpdatePolicy.isCheckDue(now = 1000 + UpdatePolicy.SETTINGS_INTERVAL_MS - 1, lastCheckedAt = 1000, interval = UpdatePolicy.SETTINGS_INTERVAL_MS))
    }

    @Test
    fun oneNotificationPerVersionAndNoneForSkipped() {
        val r = release()
        assertTrue(UpdatePolicy.shouldNotify(r, skippedVersion = null, notifiedVersion = null, enabled = true))
        assertFalse(UpdatePolicy.shouldNotify(r, skippedVersion = null, notifiedVersion = "0.4.0", enabled = true))
        assertFalse(UpdatePolicy.shouldNotify(r, skippedVersion = "0.4.0", notifiedVersion = null, enabled = true))
        assertFalse(UpdatePolicy.shouldNotify(r, skippedVersion = null, notifiedVersion = null, enabled = false))
        assertTrue(UpdatePolicy.shouldNotify(release("0.5.0", 5), skippedVersion = "0.4.0", notifiedVersion = "0.4.0", enabled = true))
    }

    @Test
    fun badgeHidesSkippedVersions() {
        assertTrue(UpdatePolicy.showsBadge(UpdateState.Available(release()), null))
        assertFalse(UpdatePolicy.showsBadge(UpdateState.Available(release()), "0.4.0"))
        assertFalse(UpdatePolicy.showsBadge(UpdateState.UpToDate(1), null))
        assertFalse(UpdatePolicy.showsBadge(UpdateState.Downloading(release(), 1, 2), null))
    }

    @Test
    fun meteredNetworksNeedTheWifiOnlyOptionOff() {
        assertFalse(UpdatePolicy.downloadAllowed(wifiOnly = true, metered = true))
        assertTrue(UpdatePolicy.downloadAllowed(wifiOnly = true, metered = false))
        assertTrue(UpdatePolicy.downloadAllowed(wifiOnly = false, metered = true))
    }

    @Test
    fun freeSpaceCoversDownloadAndInstall() {
        val mb = 1024L * 1024
        assertFalse(UpdatePolicy.hasRoomFor(apkSize = 10 * mb, usableBytes = 40 * mb))
        assertTrue(UpdatePolicy.hasRoomFor(apkSize = 10 * mb, usableBytes = 100 * mb))
    }

    @Test
    fun archiveMustBeThisAppNewerAndSameSigner() {
        val good = ArchiveFacts("com.zfl.launcher", 4, setOf("aa"), listOf("aa"))
        assertEquals(ArchiveCheck.Ok, UpdatePolicy.checkArchive(good, installed))
        assertEquals(ArchiveCheck.WrongPackage, UpdatePolicy.checkArchive(good.copy(packageName = "com.evil"), installed))
        assertEquals(ArchiveCheck.NotNewer, UpdatePolicy.checkArchive(good.copy(versionCode = 3), installed))
        assertEquals(ArchiveCheck.DifferentSignature, UpdatePolicy.checkArchive(good.copy(signers = setOf("bb"), signerHistory = listOf("bb")), installed))
        assertEquals(ArchiveCheck.DifferentSignature, UpdatePolicy.checkArchive(good.copy(signers = emptySet()), installed))
        // A rotated key whose lineage contains the installed certificate is a valid update.
        assertEquals(ArchiveCheck.Ok, UpdatePolicy.checkArchive(good.copy(signers = setOf("bb"), signerHistory = listOf("aa", "bb")), installed))
    }

    @Test
    fun sha256OfAFile() {
        val file: File = Files.createTempFile("zfl-update", ".apk").toFile()
        try {
            file.writeText("abc")
            val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
            assertEquals(expected, Sha256.ofFile(file))
            assertTrue(Sha256.matches(file, expected.uppercase()))
            file.appendText("d")
            assertFalse(Sha256.matches(file, expected))
        } finally {
            file.delete()
        }
    }
}
