package com.zfl.launcher.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Policy regression tests use the real enum; no Android UI or mocked settings store. */
class AppThemeModeTest {
    @Test
    fun systemTracksBothConfigurations() {
        assertFalse(AppThemeMode.System.isDark(false))
        assertTrue(AppThemeMode.System.isDark(true))
    }

    @Test
    fun explicitChoicesIgnoreSystemChanges() {
        for (systemDark in listOf(false, true)) {
            assertFalse(AppThemeMode.Light.isDark(systemDark))
            assertTrue(AppThemeMode.Dark.isDark(systemDark))
        }
    }

    @Test
    fun storedChoicesRoundTripAndMissingValuesFollowSystem() {
        for (mode in AppThemeMode.entries) assertEquals(mode, AppThemeMode.fromStored(mode.name))
        assertEquals(AppThemeMode.System, AppThemeMode.fromStored(null))
        assertEquals(AppThemeMode.System, AppThemeMode.fromStored(""))
        assertEquals(AppThemeMode.System, AppThemeMode.fromStored("removed-value"))
    }
}
