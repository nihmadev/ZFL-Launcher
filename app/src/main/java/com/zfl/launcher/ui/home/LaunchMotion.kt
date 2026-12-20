package com.zfl.launcher.ui.home

import com.zfl.launcher.settings.LaunchTuning
import com.zfl.launcher.ui.theme.Tokens
import kotlin.math.abs

/**
 * Purpose: the tuned timing of the app open/return motion, kept as plain numbers.
 * Invocation: AppLaunchOverlay (card), AppLaunchTransitions (grid clock), IconGrid and the dock.
 * Contract: the card presses then grows (Settings → Animation tuning, [tuning]; defaults 0.84,
 * 225 + 225 ms on a cubic-bezier ease); sibling icons fly outward over 450 ms and back in by ring;
 * the dock drops after 300 ms. On return the card has its own eased curve ([cardReturnRemaining]).
 * All times are milliseconds and scale with the system animator duration setting.
 * Verification: AppLaunchSequenceTest covers the pure functions; pixels need a device.
 * Visual: center icons settle first, outer rings later, dock last.
 */
internal object LaunchMotion {
    /** Live values from Settings → Animation tuning; AppLaunchOverlay keeps this current. */
    @Volatile
    var tuning: LaunchTuning = LaunchTuning()
    /** Sibling icons' outward time (Tokens.AppLaunchSpreadMs), scaled by the icon timing. */
    val OPEN_MS: Int get() = (Tokens.AppLaunchSpreadMs * tuning.iconTime).toInt().coerceAtLeast(1)
    val STRIP_START_MS: Int get() = tuning.dockDelayMs.toInt()

    private val DELAYS = Tokens.AppLaunchRingDelaysMs
    private val DURATIONS = Tokens.AppLaunchRingDurationsMs

    /** Only the background fills the card. Keep the artwork inside both axes throughout the motion. */
    fun artworkScale(press: Float, growth: Float, scaleX: Float, scaleY: Float, target: Float): Float =
        minOf(scaleX, scaleY, press + (target - press) * growth)

    fun clamp(x: Float): Float = x.coerceIn(0f, 1f)
    fun delay(ring: Int): Int = (DELAYS[ring.coerceIn(0, 6)] * tuning.iconTime).toInt()
    fun duration(ring: Int): Int = (DURATIONS[ring.coerceIn(0, 6)] * tuning.iconTime).toInt().coerceAtLeast(1)

    fun centerRow(columns: Int, rows: Int): Int {
        if (columns == 4 && rows in 4..6) return if (rows == 6) 2 else 1
        if (columns == 5 && rows == 4) return 1
        return maxOf(0, (rows - 1) / 2)
    }

    fun ring(column: Int, row: Int, columns: Int, rows: Int): Int {
        val left = maxOf(0, (columns - 1) / 2)
        val right = maxOf(left, columns / 2)
        val horizontal = minOf(abs(column - left), abs(column - right))
        return minOf(6, horizontal + abs(row - centerRow(columns, rows)))
    }

    fun sceneDuration(maxRing: Int): Int {
        val reference = delay(maxRing) + duration(maxRing) - (Tokens.AppLaunchSceneTrimMs * tuning.iconTime).toInt()
        val floor = (Tokens.AppLaunchSceneFloorMs * tuning.iconTime).toInt()
        val scene = if (reference > STRIP_START_MS) reference else floor
        // A legal long dock wait still needs a travel interval before the grid clock cleans up.
        return if (scene > STRIP_START_MS) scene else STRIP_START_MS + floor
    }

    /**
     * Purpose: keep every supported ring in the sibling flight, including ring 6 on tall grids.
     * Invocation: AppLaunchTransitions.cellScale, for both directions of the shared grid clock.
     * Contract: rings 0..5 retain their tuned spread; ring 6 uses the minimum moving spread.
     * Verification: LaunchMotionRegressionTest enumerates all supported grid cells.
     * Visual: bottom-corner icons fly with their page instead of only appearing/disappearing.
     */
    fun cellScale(ring: Int, remaining: Float): Float =
        1f + (6 - ring).coerceAtLeast(1) * remaining * tuning.iconSpread

    fun remaining(ring: Int, elapsed: Float): Float {
        val inverse = 1f - clamp((elapsed - delay(ring)) / duration(ring))
        val square = inverse * inverse
        return square * square * square * square
    }

    /**
     * Card return progress (1 = full screen, 0 = on its icon) at [elapsed] ms of the grid return.
     * Every card, centre, edge or dock, closes over [LaunchTuning.closeMs] (512 ms) on the eased
     * close curve ([LaunchTuning.closeEasing], cubic-bezier 0.13, 0.15, 0.02, 1): it starts gently and
     * lands softly. The icons around it keep their own ring timing.
     * With [LaunchTuning.perRingClose] the card instead follows its own icon's ring curve
     * ([sourceRing]; null = dock, which uses the outer ring), stretched by closeMs / 350 so the
     * centre lands at closeMs and edge icons later, together with the icons around them.
     */
    fun cardReturnRemaining(sourceRing: Int?, maxRing: Int, elapsed: Float): Float {
        val end = cardCloseEnd(sourceRing, maxRing).toFloat()
        if (elapsed <= 0f) return 1f
        if (elapsed >= end) return 0f
        if (!tuning.perRingClose) return 1f - tuning.closeEasing.transform(elapsed / end)
        val ring = sourceRing ?: maxRing
        val stretch = ringStretch
        val tail = remaining(ring, end / stretch)
        return clamp((remaining(ring, elapsed / stretch) - tail) / (1f - tail))
    }

    /** Length of the card's close in ms for an icon in [sourceRing] (null = dock). */
    fun cardCloseEnd(sourceRing: Int?, maxRing: Int): Int {
        if (!tuning.perRingClose) return tuning.closeMs.toInt().coerceAtLeast(1)
        val ring = sourceRing ?: maxRing
        val span = minOf(delay(ring) + duration(ring), sceneDuration(maxRing))
        return kotlin.math.ceil(span * ringStretch).toInt().coerceAtLeast(1)
    }

    /** Per-ring close: the close time is the centre ring's length (350 ms at 1x). */
    private val ringStretch: Float get() = tuning.closeMs / (delay(0) + duration(0)).toFloat()

    /**
     * App card colour change: 0 = the icon, 1 = the splash colour, rising linearly between growth
     * [start] and [end] (growth 0 = on the icon, 1 = full screen; close runs it backwards).
     */
    fun cardColorFade(growth: Float, start: Float, end: Float): Float =
        if (end <= start) (if (growth >= end) 1f else 0f) else clamp((growth - start) / (end - start))

    /**
     * Corner ratio (of the card's short side) while the enlarged icon covers a [width] x [height]
     * card. The icon is a square of the long side, cropped on the other axis, so its own corner
     * ([iconRatio] of its side) only reaches the card corner minus the cropped overhang. Keeping the
     * card corner inside that arc means the icon's transparent corners never show; it reaches 0 as
     * soon as the overhang covers the corner, so the corners flatten early in the growth.
     */
    fun cardCornerRatio(width: Float, height: Float, iconRatio: Float): Float {
        val short = minOf(width, height)
        val long = maxOf(width, height)
        if (short <= 0f) return 0f
        val radius = long * iconRatio.coerceIn(0f, 0.5f) - (long - short) / 2f
        return (radius / short).coerceIn(0f, 0.5f)
    }

    /**
     * App card corner radius in px: eases from the icon's corner [startPx] to the phone screen's
     * corner [endPx] with growth (0 = on the icon, 1 = full screen), never sharper than
     * [minimumPx] (the enlarged icon's own corner, so its masked corners never show Home).
     */
    fun cardCornerPx(growth: Float, startPx: Float, endPx: Float, minimumPx: Float): Float =
        maxOf(minimumPx, startPx + (endPx - startPx) * clamp(growth))

    /** Inward dock displacement: fully away during the wait, home at the scene's final frame. */
    fun stripRemaining(elapsed: Float, sceneDuration: Int): Float {
        val inverse = 1f - clamp((elapsed - STRIP_START_MS) / maxOf(1f, (sceneDuration - STRIP_START_MS).toFloat()))
        val square = inverse * inverse
        return square * square * square * square
    }
}
