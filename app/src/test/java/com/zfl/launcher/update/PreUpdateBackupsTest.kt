package com.zfl.launcher.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PreUpdateBackupsTest {
    @Test
    fun namesRoundTripAndAreSanitized() {
        assertEquals("pre-update-0.3.0-to-0.4.0.zfl", PreUpdateBackups.fileName("0.3.0", "0.4.0"))
        assertEquals("pre-update-0.3.0-to-0.5.0_beta.zfl", PreUpdateBackups.fileName("0.3.0", "0.5.0-beta"))
        assertEquals("pre-update-.._.._x-to-1.zfl", PreUpdateBackups.fileName("../../x", "1"))
    }

    @Test
    fun keepsTheNewestTwo() {
        val dir = Files.createTempDirectory("zfl-backups").toFile()
        try {
            listOf("0.1.0" to 1000L, "0.2.0" to 3000L, "0.3.0" to 2000L).forEach { (from, time) ->
                File(dir, PreUpdateBackups.fileName(from, "9.0.0")).apply { writeText("x"); setLastModified(time) }
            }
            File(dir, "other.zfl").writeText("x")
            val listed = PreUpdateBackups.list(dir)
            assertEquals(listOf("0.2.0", "0.3.0", "0.1.0"), listed.map { it.fromVersion })
            assertEquals(listOf("0.1.0"), PreUpdateBackups.toPrune(listed).map { it.fromVersion })
            assertNull(PreUpdateBackups.parse(File(dir, "other.zfl")))
        } finally {
            dir.deleteRecursively()
        }
    }
}
