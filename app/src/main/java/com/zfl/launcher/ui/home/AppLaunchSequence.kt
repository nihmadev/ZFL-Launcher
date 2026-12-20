package com.zfl.launcher.ui.home

internal enum class AppLaunchPhase { Idle, Opening, Dispatched, Away, Returning }

internal data class AppLaunchStage(val generation: Long, val phase: AppLaunchPhase)

/**
 * Purpose: make launch dispatch single-use and distinguish a real departure from an early resume.
 * Invocation: AppLaunchTransitions forwards accepted taps, animation completion and Activity events.
 * Contract: main-thread owner; a newer tap replaces the pending tap and invalidates its callbacks.
 * Pause confirms departure only after dispatch; explicit interruption cancels unissued work.
 * Verification: AppLaunchSequenceTest exercises replacement, failure, pause/resume and stale tokens.
 */
internal class AppLaunchSequence {
    var stage: AppLaunchStage = AppLaunchStage(0, AppLaunchPhase.Idle)
        private set

    private var overview = false

    fun enterOverview() {
        reset()
        overview = true
    }

    fun begin(): Long {
        overview = false
        stage = AppLaunchStage(stage.generation + 1, AppLaunchPhase.Opening)
        return stage.generation
    }

    fun dispatch(token: Long): Boolean {
        if (stage != AppLaunchStage(token, AppLaunchPhase.Opening)) return false
        stage = stage.copy(phase = AppLaunchPhase.Dispatched)
        return true
    }

    fun pause() {
        when (stage.phase) {
            AppLaunchPhase.Dispatched -> stage = stage.copy(phase = AppLaunchPhase.Away)
            AppLaunchPhase.Opening, AppLaunchPhase.Returning -> reset()
            else -> Unit
        }
    }

    /** Overview owns its own exit. Suppress both the app card and the fallback zoom once. */
    fun resume(): Boolean {
        val fromOverview = overview
        overview = false
        if (stage.phase == AppLaunchPhase.Away) stage = stage.copy(phase = AppLaunchPhase.Returning)
        return fromOverview
    }

    fun finish(token: Long) {
        if (stage.generation == token) reset()
    }

    fun reset() {
        stage = AppLaunchStage(stage.generation + 1, AppLaunchPhase.Idle)
    }
}

internal enum class AppEntryDecision { Wait, Ready, Skip }

/**
 * Purpose: wait for attached geometry without suppressing a single Home frame.
 * Invocation: the return overlay observes geometry once per Compose frame.
 * Contract: readiness must persist across two observations and settleMs; unavailable geometry or
 * a root-size change resets that clock. The deadline bounds only the optional overlay, not Home.
 * Verification: host tests cover a late first ready frame, loss of readiness, resize and deadline.
 */
internal class AppEntryReadiness(
    private val began: Long,
    private val settleMs: Long,
    private val minDelayMs: Long,
    private val waitMs: Long,
) {
    private var readyAt: Long? = null
    private var width: Float = 0f
    private var height: Float = 0f

    fun observe(now: Long, ready: Boolean, newWidth: Float, newHeight: Float): AppEntryDecision {
        if (now - began >= waitMs) return AppEntryDecision.Skip
        if (!ready) {
            readyAt = null
        } else if (readyAt == null || width != newWidth || height != newHeight) {
            readyAt = now
        } else if (now - requireNotNull(readyAt) >= settleMs && now - began >= minDelayMs) {
            return AppEntryDecision.Ready
        }
        width = newWidth
        height = newHeight
        return AppEntryDecision.Wait
    }
}
