package com.zfl.launcher.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderTierTest {
    private val gib = 1024L * 1024L * 1024L
    private val frame120 = 8_333_333L

    private fun signals(mpc: Int = 0, lowRam: Boolean = false, ramGib: Double = 6.0) =
        DeviceSignals(mpc, lowRam, (ramGib * gib).toLong())

    @Test
    fun undeclaredMidRangePhonesStartAtHighAndAreJudgedByTheirFrames() {
        // POCO X5 (6 GB, reports 5.3 GiB) and a Realme P3 Lite 6/8 GB declare no performance class.
        assertEquals(RenderTier.High, initialTier(signals(ramGib = 5.3)))
        assertEquals(RenderTier.High, initialTier(signals(ramGib = 7.4)))
    }

    @Test
    fun weakSignalsStartLower() {
        // A "4 GB" phone reports ~3.6 GiB; Android Go devices are low-RAM by definition.
        assertEquals(RenderTier.Medium, initialTier(signals(ramGib = 3.6)))
        assertEquals(RenderTier.Low, initialTier(signals(ramGib = 2.7)))
        assertEquals(RenderTier.Low, initialTier(signals(lowRam = true, ramGib = 6.0)))
    }

    @Test
    fun declaredPerformanceClassWinsOverRam() {
        assertEquals(RenderTier.High, initialTier(signals(mpc = 33, ramGib = 3.6)))
        assertEquals(RenderTier.High, initialTier(signals(mpc = 35, lowRam = true)))
        // An older class (Android 11/12) says nothing about the GPU today.
        assertEquals(RenderTier.Medium, initialTier(signals(mpc = 31, ramGib = 3.6)))
    }

    @Test
    fun unknownRamDoesNotLowerTheTier() {
        assertEquals(RenderTier.High, initialTier(DeviceSignals(0, false, 0L)))
    }

    @Test
    fun explicitChoiceWinsOverLearnedTierAndTemperature() {
        assertEquals(RenderTier.High, effectiveTier(GraphicsQuality.High, RenderTier.Low, hot = true))
        assertEquals(RenderTier.Low, effectiveTier(GraphicsQuality.Efficient, RenderTier.High, hot = false))
        assertEquals(RenderTier.Medium, effectiveTier(GraphicsQuality.Auto, RenderTier.Medium, hot = false))
        assertEquals(RenderTier.Medium, effectiveTier(GraphicsQuality.Auto, RenderTier.High, hot = true))
        assertEquals(RenderTier.Low, effectiveTier(GraphicsQuality.Auto, RenderTier.Low, hot = true))
    }

    @Test
    fun framesWithinBudgetNeverLowerTheTier() {
        val governor = TierGovernor(RenderTier.High)
        repeat(10_000) { assertFalse(governor.onFrame(frame120 / 2, frame120)) }
        assertEquals(RenderTier.High, governor.tier)
    }

    @Test
    fun consistentlyHeavyFramesLowerOneTierAfterTwoWindows() {
        val governor = TierGovernor(RenderTier.High, windowFrames = 10, strikesToLower = 2)
        var lowered = 0
        repeat(19) { if (governor.onFrame(frame120 * 2, frame120)) lowered++ }
        assertEquals(0, lowered)
        assertTrue(governor.onFrame(frame120 * 2, frame120))
        assertEquals(RenderTier.Medium, governor.tier)
        // Counting starts over at the new tier: one more heavy window is not enough.
        repeat(10) { governor.onFrame(frame120 * 2, frame120) }
        assertEquals(RenderTier.Medium, governor.tier)
        repeat(10) { governor.onFrame(frame120 * 2, frame120) }
        assertEquals(RenderTier.Low, governor.tier)
        // Nothing below Low.
        repeat(100) { assertFalse(governor.onFrame(frame120 * 3, frame120)) }
        assertEquals(RenderTier.Low, governor.tier)
    }

    @Test
    fun aGoodWindowBetweenHeavyOnesClearsTheStrike() {
        val governor = TierGovernor(RenderTier.High, windowFrames = 10, strikesToLower = 2)
        repeat(10) { governor.onFrame(frame120 * 2, frame120) }
        repeat(10) { governor.onFrame(frame120 / 2, frame120) }
        repeat(10) { governor.onFrame(frame120 * 2, frame120) }
        assertEquals(RenderTier.High, governor.tier)
    }

    @Test
    fun aFewSlowFramesInAWindowAreNotAStrike() {
        val governor = TierGovernor(RenderTier.High, windowFrames = 10, heavyShare = 0.3f, strikesToLower = 1)
        repeat(100) { i -> governor.onFrame(if (i % 10 < 2) frame120 * 2 else frame120 / 2, frame120) }
        assertEquals(RenderTier.High, governor.tier)
    }

    @Test
    fun missingGpuTimingsAreIgnored() {
        val governor = TierGovernor(RenderTier.High, windowFrames = 1, strikesToLower = 1)
        repeat(10) { assertFalse(governor.onFrame(0L, frame120)) }
        repeat(10) { assertFalse(governor.onFrame(frame120, 0L)) }
        assertEquals(RenderTier.High, governor.tier)
    }
}
