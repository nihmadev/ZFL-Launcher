package com.zfl.launcher

import com.zfl.launcher.ui.settings.SettingsRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsRouteResolutionTest {

    @Test
    fun resolvesWeatherAliasAndValidRoutes() {
        assertEquals(SettingsRoute.Weather, resolveSettingsRoute(SettingsActivity.ROUTE_WEATHER))
        assertEquals(SettingsRoute.Weather, resolveSettingsRoute("Weather"))
        assertEquals(SettingsRoute.Glass, resolveSettingsRoute("Glass"))
        assertEquals(SettingsRoute.Glass, resolveSettingsRoute("glass"))
        assertEquals(SettingsRoute.Grid, resolveSettingsRoute("  Grid "))
        assertEquals(SettingsRoute.Island, resolveSettingsRoute("Island"))
        assertEquals(SettingsRoute.Backup, resolveSettingsRoute("Backup"))
    }

    @Test
    fun rejectsUnknownMainAndEditorOnlyRoutes() {
        assertNull(resolveSettingsRoute(null))
        assertNull(resolveSettingsRoute(""))
        assertNull(resolveSettingsRoute("   "))
        assertNull(resolveSettingsRoute("unknown_route"))
        assertNull(resolveSettingsRoute(SettingsRoute.Main.name))
        assertNull(resolveSettingsRoute(SettingsRoute.LibraryCategory.name))
    }
}
