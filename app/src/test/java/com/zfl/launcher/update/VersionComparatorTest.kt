package com.zfl.launcher.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {
    @Test
    fun equalVersionsCompareEqual() {
        assertEquals(0, VersionComparator.compare("0.5.0", "0.5.0"))
        assertEquals(0, VersionComparator.compare("v0.5.0", "0.5.0"))
        assertFalse(VersionComparator.isNewer("0.5.0", "0.5.0"))
    }

    @Test
    fun higherAndLowerVersions() {
        assertTrue(VersionComparator.isNewer("0.4.0", "0.3.0"))
        assertTrue(VersionComparator.isNewer("1.0.0", "0.99.99"))
        assertFalse(VersionComparator.isNewer("0.3.0", "0.4.0"))
        assertTrue(VersionComparator.isNewer("0.3.1", "0.3.0"))
    }

    @Test
    fun differentLengthsPadWithZero() {
        assertEquals(0, VersionComparator.compare("1.2", "1.2.0"))
        assertTrue(VersionComparator.isNewer("1.2.0.1", "1.2"))
        assertFalse(VersionComparator.isNewer("1", "1.0.0"))
    }

    @Test
    fun componentsAreNumericNotLexical() {
        assertTrue(VersionComparator.isNewer("0.10.0", "0.9.0"))
        assertFalse(VersionComparator.isNewer("0.9.0", "0.10.0"))
    }

    @Test
    fun suffixIsLowerThanTheRelease() {
        assertFalse(VersionComparator.isNewer("0.5.0-beta", "0.5.0"))
        assertTrue(VersionComparator.isNewer("0.5.0", "0.5.0-beta"))
        assertTrue(VersionComparator.isNewer("0.5.0-beta", "0.4.9"))
        assertTrue(VersionComparator.isNewer("0.5.0-beta.2", "0.5.0-beta.1"))
        assertTrue(VersionComparator.isNewer("0.5.0-rc", "0.5.0-beta"))
    }

    @Test
    fun garbageIsNotAVersion() {
        listOf(null, "", "v", "latest", "1..2", "1.2.x", "1.2.3.4.5", "-1.0", "1.0-", " ", "v1.0 extra", "9".repeat(80))
            .forEach { assertNull("'$it'", AppVersion.parse(it)) }
        assertNull(VersionComparator.compare("nightly", "0.3.0"))
        assertFalse(VersionComparator.isNewer("nightly", "0.3.0"))
        assertFalse(VersionComparator.isNewer("0.4.0", "garbage"))
    }
}
