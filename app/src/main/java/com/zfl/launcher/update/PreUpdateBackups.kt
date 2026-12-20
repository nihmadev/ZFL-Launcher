package com.zfl.launcher.update

import java.io.File

/** A `.zfl` backup written automatically right before installing an update. */
data class PreUpdateBackup(val file: File, val fromVersion: String, val toVersion: String, val createdAt: Long)

/**
 * Names and retention of the automatic backups in `filesDir/backups/`:
 * `pre-update-<old>-to-<new>.zfl`, the newest [KEEP] kept.
 */
object PreUpdateBackups {
    const val DIRECTORY: String = "backups"
    const val KEEP: Int = 2
    private val SAFE = Regex("[^0-9A-Za-z.]")
    private val NAME = Regex("^pre-update-([0-9A-Za-z._]+)-to-([0-9A-Za-z._]+)\\.zfl$")

    /** Version names are reduced to `[0-9A-Za-z._]` so the file name is unambiguous. */
    fun fileName(fromVersion: String, toVersion: String): String =
        "pre-update-${SAFE.replace(fromVersion, "_").take(32)}-to-${SAFE.replace(toVersion, "_").take(32)}.zfl"

    fun parse(file: File): PreUpdateBackup? {
        val match = NAME.matchEntire(file.name) ?: return null
        if (!file.isFile) return null
        return PreUpdateBackup(file, match.groupValues[1], match.groupValues[2], file.lastModified())
    }

    /** Newest first. */
    fun list(directory: File): List<PreUpdateBackup> =
        directory.listFiles().orEmpty().mapNotNull(::parse).sortedByDescending { it.createdAt }

    /** The backups to delete so that only the newest [keep] remain. */
    fun toPrune(backups: List<PreUpdateBackup>, keep: Int = KEEP): List<PreUpdateBackup> =
        backups.sortedByDescending { it.createdAt }.drop(keep)
}
