package com.zfl.launcher.ui.home

import com.zfl.launcher.settings.HomeBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeSequenceTest {
    @Test fun diagonalStartCanResolveBeforeDistanceThreshold() {
        val swipe = HomeSwipe(8f, 40f)
        swipe.move(7f, 6f, false, 1, true)
        assertFalse(swipe.ownsVertical)
        swipe.move(12f, 18f, false, 1, true)
        assertTrue(swipe.ownsVertical)
        assertFalse(swipe.claimed)
        swipe.move(25f, 45f, false, 1, true)
        assertEquals(HomeBinding.SwipeDown, swipe.release())
        assertNull(swipe.release())
    }

    @Test fun shortFlickNeedsDistanceSpeedAndMatchingDirection() {
        fun flick(y: Float, speed: Float, consumed: Boolean = false): HomeBinding? {
            val swipe = HomeSwipe(8f, 40f)
            swipe.move(3f, y, consumed, 1, true)
            return swipe.release(y, speed, 900f)
        }
        assertEquals(HomeBinding.SwipeDown, flick(22f, 950f))
        assertEquals(HomeBinding.SwipeUp, flick(-22f, -950f))
        assertNull(flick(19f, 1200f))
        assertNull(flick(22f, 800f))
        assertNull(flick(22f, -950f))
        assertNull(flick(22f, 1200f, true))
    }

    @Test fun horizontalPagingCannotTurnIntoFlick() {
        val swipe = HomeSwipe(8f, 40f)
        swipe.move(20f, 9f, false, 1, true)
        swipe.move(22f, 50f, false, 1, true)
        assertNull(swipe.release(50f, 1400f, 900f))
    }
}
