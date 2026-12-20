package com.zfl.launcher.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperSourceTest {
    @Test fun onlyAnExistingGrantEnablesAutomaticByDefault() {
        assertEquals(WallpaperSource.Automatic, WallpaperSource.resolve(null, true))
        assertEquals(WallpaperSource.Restricted, WallpaperSource.resolve(null, false))
        assertEquals(WallpaperSource.Restricted, WallpaperSource.resolve("unknown", true))
    }

    @Test fun explicitChoiceSurvivesPermissionChanges() {
        for (source in WallpaperSource.entries) {
            assertEquals(source, WallpaperSource.resolve(source.name, true))
            assertEquals(source, WallpaperSource.resolve(source.name, false))
        }
    }
}
