package com.zfl.launcher.ui.home

import com.zfl.launcher.settings.SettingsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeBlurTest {
    @Test
    fun wideBlursAreRenderedAtAQuarterOfTheScreen() {
        // 40 dp at density 2.34 (POCO X5 with its density override) is ~94 px.
        assertEquals(MAX_BLUR_DOWNSCALE, homeBlurDownscale(94f))
        assertEquals(MAX_BLUR_DOWNSCALE, homeBlurDownscale(400f))
    }

    @Test
    fun narrowBlursKeepEnoughResolution() {
        assertEquals(1, homeBlurDownscale(0f))
        assertEquals(1, homeBlurDownscale(11f))
        assertEquals(2, homeBlurDownscale(12f))
        assertEquals(3, homeBlurDownscale(20f))
    }

    @Test
    fun theDownscaledBlurIsNeverNarrowerThanTheMinimum() {
        val densities = listOf(1f, 2f, 2.34f, 2.75f, 3.5f)
        var radius = SettingsState.MIN_HOME_BLUR
        while (radius <= SettingsState.MAX_HOME_BLUR) {
            for (density in densities) {
                val px = radius * density
                val scaled = px / homeBlurDownscale(px)
                assertTrue("radius $radius dp at $density", scaled >= MIN_SCALED_RADIUS_PX || homeBlurDownscale(px) == 1)
            }
            radius += 1f
        }
    }
}
