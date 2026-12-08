package com.zfl.launcher.ui.home

import com.zfl.launcher.settings.LaunchTuning
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Purpose: regress valid dock return intervals and tall-grid sibling movement.
 * Invocation: the existing JVM unit-test suite.
 * Contract: exercise real motion functions at supported tuning/grid boundaries; isolate global tuning.
 * Verification: can also run against the exact pure-source host projection without an Android build.
 */
class LaunchMotionRegressionTest {
    private lateinit var saved: LaunchTuning

    @Before fun saveTuning() { saved = LaunchMotion.tuning }
    @After fun restoreTuning() { LaunchMotion.tuning = saved }

    @Test fun everyLegalDockDelayReturnsBeforeSceneCleanup() {
        for (speed in listOf(0.25f, 1f, 3f)) {
            for (wait in 0..1000 step 25) {
                LaunchMotion.tuning = LaunchTuning(iconTime = speed, dockDelayMs = wait.toFloat())
                for (ring in 0..6) {
                    val end = LaunchMotion.sceneDuration(ring)
                    assertTrue("ring=$ring speed=$speed wait=$wait", end > wait)
                    assertEquals(1f, LaunchMotion.stripRemaining(wait.toFloat(), end), 0f)
                    assertEquals(0f, LaunchMotion.stripRemaining(end.toFloat(), end), 0f)
                }
            }
        }
    }

    @Test fun everySupportedGridCellParticipatesAndSettles() {
        LaunchMotion.tuning = LaunchTuning()
        for (columns in 4..6) for (rows in 4..8) {
            for (column in 0 until columns) for (row in 0 until rows) {
                val ring = LaunchMotion.ring(column, row, columns, rows)
                assertTrue("$columns x $rows ($column,$row)", LaunchMotion.cellScale(ring, 1f) > 1f)
                assertEquals(1f, LaunchMotion.cellScale(ring, 0f), 0f)
            }
        }
        for (ring in 0..5) assertEquals(1f + (6 - ring), LaunchMotion.cellScale(ring, 1f), 0f)
        LaunchMotion.tuning = LaunchTuning(iconSpread = 0f)
        for (ring in 0..6) assertEquals(1f, LaunchMotion.cellScale(ring, 1f), 0f)
    }
}
