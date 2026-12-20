package com.zfl.launcher.ui.home

import com.zfl.launcher.settings.LaunchTuning
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Purpose: protect launch sequencing and motion math without changing the shipped animation.
 * Invocation: the existing JVM unit-test suite.
 * Contract: each test starts with default tuning and restores the exact previous global value,
 * including when an assertion fails; non-default controls are exercised separately.
 * Verification: run AppLaunchSequenceTest with the existing JUnit dependency.
 */
class AppLaunchSequenceTest {
    @Test fun overviewCancelsPendingCardAndSkipsOnlyOneResume() {
        val sequence = AppLaunchSequence()
        val token = sequence.begin()
        sequence.dispatch(token)
        sequence.pause()
        sequence.enterOverview()
        assertTrue(sequence.resume())
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
        assertFalse(sequence.dispatch(token))
        assertFalse(sequence.resume())
        sequence.enterOverview()
        val next = sequence.begin()
        assertTrue(sequence.dispatch(next))
        sequence.pause()
        assertFalse(sequence.resume())
        assertEquals(AppLaunchPhase.Returning, sequence.stage.phase)
    }

    private lateinit var savedTuning: LaunchTuning

    @Before
    fun saveTuningAndUseDefaults() {
        savedTuning = LaunchMotion.tuning
        LaunchMotion.tuning = LaunchTuning()
    }

    @After
    fun restoreTuning() {
        LaunchMotion.tuning = savedTuning
    }

    @Test fun newerTapReplacesPendingLaunchAndOldCallbacksCannotDispatch() {
        val sequence = AppLaunchSequence()
        val first = sequence.begin()
        val second = sequence.begin()
        assertFalse(sequence.dispatch(first))
        sequence.finish(first)
        assertEquals(AppLaunchPhase.Opening, sequence.stage.phase)
        assertTrue(sequence.dispatch(second))
        assertFalse(sequence.dispatch(second))
    }

    @Test fun returnRequiresDispatchAndActualDeparture() {
        val sequence = AppLaunchSequence()
        sequence.resume()
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
        val token = sequence.begin()
        sequence.resume()
        assertEquals(AppLaunchPhase.Opening, sequence.stage.phase)
        sequence.dispatch(token)
        sequence.resume()
        assertEquals(AppLaunchPhase.Dispatched, sequence.stage.phase)
        sequence.pause()
        sequence.pause() // onStop after onPause is idempotent.
        assertEquals(AppLaunchPhase.Away, sequence.stage.phase)
        sequence.resume()
        assertEquals(AppLaunchPhase.Returning, sequence.stage.phase)
        sequence.finish(token)
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
    }

    @Test fun interruptionNeverDispatchesAnUnissuedTap() {
        val sequence = AppLaunchSequence()
        val token = sequence.begin()
        sequence.pause()
        sequence.resume()
        assertFalse(sequence.dispatch(token))
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
    }

    @Test fun failedLaunchCannotArmReturn() {
        val sequence = AppLaunchSequence()
        val token = sequence.begin()
        assertTrue(sequence.dispatch(token))
        sequence.finish(token)
        sequence.pause()
        sequence.resume()
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
    }

    @Test fun resetInvalidatesOpeningAndReturningWork() {
        val sequence = AppLaunchSequence()
        val token = sequence.begin()
        sequence.dispatch(token)
        sequence.pause()
        sequence.resume()
        sequence.reset()
        val next = sequence.begin()
        sequence.finish(token)
        assertTrue(sequence.dispatch(next))
    }

    @Test fun pauseDuringReturnDoesNotReplayItLater() {
        val sequence = AppLaunchSequence()
        val token = sequence.begin()
        sequence.dispatch(token)
        sequence.pause()
        sequence.resume()
        sequence.pause()
        sequence.resume()
        assertEquals(AppLaunchPhase.Idle, sequence.stage.phase)
    }

    @Test fun firstReadyObservationNeverIncludesTimeSpentUnready() {
        val readiness = AppEntryReadiness(0, 48, 0, 420)
        assertEquals(AppEntryDecision.Wait, readiness.observe(0, false, 100f, 200f))
        assertEquals(AppEntryDecision.Wait, readiness.observe(200, true, 100f, 200f))
        assertEquals(AppEntryDecision.Wait, readiness.observe(247, true, 100f, 200f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(248, true, 100f, 200f))
    }

    @Test fun losingReadinessRestartsTheClockEvenWithIdenticalDimensions() {
        val readiness = AppEntryReadiness(0, 48, 0, 420)
        readiness.observe(0, true, 100f, 200f)
        readiness.observe(40, false, 100f, 200f)
        assertEquals(AppEntryDecision.Wait, readiness.observe(100, true, 100f, 200f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(148, true, 100f, 200f))
    }

    @Test fun resizeRestartsReadinessAndMissingTargetsHaveBoundedOptionalWait() {
        val readiness = AppEntryReadiness(0, 48, 0, 420)
        readiness.observe(0, true, 100f, 200f)
        assertEquals(AppEntryDecision.Wait, readiness.observe(48, true, 200f, 100f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(96, true, 200f, 100f))
        val missing = AppEntryReadiness(0, 48, 0, 420)
        assertEquals(AppEntryDecision.Wait, missing.observe(419, false, 100f, 200f))
        assertEquals(AppEntryDecision.Skip, missing.observe(420, false, 100f, 200f))
    }

    @Test fun returnWaitsForTheReferenceMinimumDelay() {
        val readiness = AppEntryReadiness(0, 10, 35, 1500)
        readiness.observe(0, true, 100f, 200f)
        assertEquals(AppEntryDecision.Wait, readiness.observe(20, true, 100f, 200f))
        assertEquals(AppEntryDecision.Ready, readiness.observe(35, true, 100f, 200f))
    }

    @Test fun motionMatchesTheTunedReferenceTiming() {
        // 4x6 grid: center row 2, rings grow outward from the two middle columns.
        assertEquals(2, LaunchMotion.centerRow(4, 6))
        assertEquals(0, LaunchMotion.ring(1, 2, 4, 6))
        assertEquals(0, LaunchMotion.ring(2, 2, 4, 6))
        assertEquals(4, LaunchMotion.ring(0, 5, 4, 6))
        assertEquals(1015, LaunchMotion.sceneDuration(4)) // 45 + 1470 - 500
        assertEquals(650, LaunchMotion.sceneDuration(0))
        assertEquals(1f, LaunchMotion.remaining(2, 0f), 0f)
        assertEquals(0f, LaunchMotion.remaining(2, 1115f), 0f) // 45 + 1070
        assertEquals(1f, LaunchMotion.stripRemaining(299f, 1015), 0f)
        // Every card (centre, edge or dock) closes over the tuned close time on the eased curve.
        val cardEnd = LaunchMotion.cardCloseEnd(2, 3)
        assertEquals(512, cardEnd)
        assertEquals(1f, LaunchMotion.cardReturnRemaining(2, 3, 0f), 0f)
        assertEquals(0f, LaunchMotion.cardReturnRemaining(2, 3, cardEnd.toFloat()), 0f)
        var last = 1f
        for (t in 0..cardEnd step 5) {
            val r = LaunchMotion.cardReturnRemaining(2, 3, t.toFloat())
            assertTrue(r <= last + 1e-6f)
            last = r
        }
        // Eased: it starts gently (under 15% of the way after 5% of the time).
        assertTrue(LaunchMotion.cardReturnRemaining(0, 3, cardEnd * 0.05f) > 0.85f)
        // Per-ring close: the centre lands at the close time, outer rings and the dock later.
        val saved = LaunchMotion.tuning
        try {
            LaunchMotion.tuning = com.zfl.launcher.settings.LaunchTuning(perRingClose = true)
            assertEquals(512, LaunchMotion.cardCloseEnd(0, 3))
            assertTrue(LaunchMotion.cardCloseEnd(2, 3) > 512)
            assertEquals(LaunchMotion.cardCloseEnd(3, 3), LaunchMotion.cardCloseEnd(null, 3))
            for (ring in listOf(0, 1, 2, 3, null)) {
                val end = LaunchMotion.cardCloseEnd(ring, 3)
                assertEquals(1f, LaunchMotion.cardReturnRemaining(ring, 3, 0f), 0f)
                assertEquals(0f, LaunchMotion.cardReturnRemaining(ring, 3, end.toFloat()), 0f)
                var prev = 1f
                for (t in 0..end step 5) {
                    val r = LaunchMotion.cardReturnRemaining(ring, 3, t.toFloat())
                    assertTrue(r <= prev + 1e-6f)
                    prev = r
                }
            }
        } finally {
            LaunchMotion.tuning = saved
        }
        assertEquals(350f, LaunchMotion.delay(0).toFloat() + LaunchMotion.duration(0), 0f)
    }

    @Test fun nonDefaultCloseTimingsStayFiniteAndLandOnEveryRing() {
        val tunings = listOf(
            LaunchTuning(closeMs = 50f, iconTime = 0.25f, dockDelayMs = 0f),
            LaunchTuning(closeMs = 1500f, iconTime = 3f, dockDelayMs = 1000f),
            LaunchTuning(closeMs = 777f, iconTime = 1.5f, dockDelayMs = 450f,
                closeX1 = 0.2f, closeY1 = 0.1f, closeX2 = 0.8f, closeY2 = 1f),
        )
        for (tuning in tunings) {
            for (perRing in listOf(false, true)) {
                LaunchMotion.tuning = tuning.copy(perRingClose = perRing)
                for (ring in listOf(0, 1, 2, 3, 4, 5, 6, null)) {
                    val end = LaunchMotion.cardCloseEnd(ring, 6)
                    assertTrue(end > 0)
                    assertEquals(1f, LaunchMotion.cardReturnRemaining(ring, 6, 0f), 0f)
                    assertEquals(0f, LaunchMotion.cardReturnRemaining(ring, 6, end.toFloat()), 0f)
                    var previous = 1f
                    for (step in 0..20) {
                        val remaining = LaunchMotion.cardReturnRemaining(ring, 6, end * (step / 20f))
                        assertTrue(remaining.isFinite() && remaining in 0f..1f)
                        assertTrue(remaining <= previous + 1e-6f)
                        previous = remaining
                    }
                }
            }
        }
    }

    @Test fun cardTurnsFromIconToColourPastHalfway() {
        assertEquals(0f, LaunchMotion.cardColorFade(0f, 0.5f, 0.85f), 0f)
        assertEquals(0f, LaunchMotion.cardColorFade(0.5f, 0.5f, 0.85f), 0f)
        assertEquals(0.5f, LaunchMotion.cardColorFade(0.675f, 0.5f, 0.85f), 1e-5f)
        // Close has its own colour points: the app colour until 51%, fully the icon by 22%.
        val close = com.zfl.launcher.settings.LaunchTuning()
        assertEquals(1f, LaunchMotion.cardColorFade(0.51f, close.closeColorGone, close.closeColorFull), 0f)
        assertEquals(0f, LaunchMotion.cardColorFade(0.22f, close.closeColorGone, close.closeColorFull), 0f)
        assertEquals(1f, LaunchMotion.cardColorFade(0.85f, 0.5f, 0.85f), 0f)
        assertEquals(1f, LaunchMotion.cardColorFade(1f, 0.5f, 0.85f), 0f)
        var last = 0f
        for (i in 0..100) {
            val f = LaunchMotion.cardColorFade(i / 100f, 0.5f, 0.85f)
            assertTrue(f >= last)
            last = f
        }
    }

    @Test fun cardCornerStartsAsIconAndFlattensAsCardStretches() {
        // Square card (the pressed icon): the icon's own corner.
        assertEquals(0.22f, LaunchMotion.cardCornerRatio(100f, 100f, 0.22f), 1e-5f)
        // Full portrait screen: square corners.
        assertEquals(0f, LaunchMotion.cardCornerRatio(1080f, 2400f, 0.22f), 0f)
        // The card corner never exceeds the enlarged icon's corner arc minus the cropped overhang.
        val w = 100f; val h = 120f
        val r = LaunchMotion.cardCornerRatio(w, h, 0.22f) * w
        assertEquals(h * 0.22f - (h - w) / 2f, r, 1e-3f)
    }

    @Test fun cardCornerIsNeverSharp() {
        // Starts at the icon's corner, ends at the screen corner, never below the minimum.
        assertEquals(30f, LaunchMotion.cardCornerPx(0f, 30f, 120f, 0f), 1e-4f)
        assertEquals(75f, LaunchMotion.cardCornerPx(0.5f, 30f, 120f, 0f), 1e-4f)
        assertEquals(120f, LaunchMotion.cardCornerPx(1f, 30f, 120f, 0f), 1e-4f)
        assertEquals(60f, LaunchMotion.cardCornerPx(0.1f, 30f, 120f, 60f), 1e-4f)
        for (i in 0..100) assertTrue(LaunchMotion.cardCornerPx(i / 100f, 30f, 120f, 0f) >= 30f)
    }
}
