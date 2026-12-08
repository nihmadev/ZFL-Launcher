package com.zfl.launcher.ui.home

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

/**
 * Purpose: distinguish a complete return icon from a clipped cell or a folder thumbnail.
 * Invocation: existing JVM suite, using the same geometry gate as AppLaunchTransitions.returnBounds.
 * Contract: relocation is allowed; clipping/scaling and unavailable geometry select grid-only return.
 * Verification: pure geometry cases also run with the actual Compose Rect in the host projection.
 */
class AppLaunchReturnTargetTest {
    private val root = Rect(0f, 0f, 100f, 200f)
    private val original = Rect(10f, 10f, 30f, 30f)

    @Test fun completeOriginalMayMoveAndTouchTheWindowBoundary() {
        for (bounds in listOf(original, Rect(80f, 180f, 100f, 200f), Rect(0f, 0f, 20f, 20f))) {
            assertEquals(bounds, fullSizeAppReturnBounds(bounds, original, root))
        }
    }

    @Test fun eachClippedEdgeFallsBackToAllIcons() {
        for (bounds in listOf(
            Rect(-5f, 10f, 15f, 30f), Rect(85f, 10f, 105f, 30f),
            Rect(10f, -5f, 30f, 15f), Rect(10f, 185f, 30f, 205f),
            // boundsInWindow can clip those rectangles before this gate sees them.
            Rect(0f, 10f, 15f, 30f), Rect(85f, 10f, 100f, 30f),
            Rect(10f, 0f, 30f, 15f), Rect(10f, 185f, 30f, 200f),
        )) assertNull(fullSizeAppReturnBounds(bounds, original, root))
    }

    @Test fun folderThumbnailAndUnavailableGeometryCannotReceiveCard() {
        assertNull(fullSizeAppReturnBounds(Rect(10f, 10f, 16f, 16f), original, root))
        assertNull(fullSizeAppReturnBounds(Rect.Zero, original, root))
        assertNull(fullSizeAppReturnBounds(original, original, Rect.Zero))
    }
}
