package com.zfl.launcher.ui.glass

/**
 * How much GPU work the glass, the home blur and the page effects may take on this device.
 * Every tier keeps the same visual language (shapes, tint, edge, light); lower tiers drop the
 * parts that cost the most fill rate. Ordered from the cheapest to the richest.
 */
enum class RenderTier {
    /** Frosted glass for every surface, page effects without offscreen layers. */
    Low,
    /** Liquid glass without chromatic aberration; moving glass reuses its rendered lens. */
    Medium,
    /** The full Liquid lens everywhere, also on content that moves. */
    High;

    /** One tier cheaper, never below [Low]. */
    fun lower(): RenderTier = entries[(ordinal - 1).coerceAtLeast(0)]
}

/** The user's choice in Settings → Glass and blur. */
enum class GraphicsQuality {
    /** The launcher picks the tier from the device and the frames it actually renders. */
    Auto,
    /** Always [RenderTier.High]. */
    High,
    /** Always [RenderTier.Low]: the cheapest look, easiest on the battery. */
    Efficient;

    companion object {
        fun fromStored(name: String?, default: GraphicsQuality): GraphicsQuality = entries.firstOrNull { it.name == name } ?: default
    }
}

/** What the platform tells about the device before anything is drawn. */
data class DeviceSignals(
    /** `Build.VERSION.MEDIA_PERFORMANCE_CLASS`: 0 when the device declares none. */
    val mediaPerformanceClass: Int,
    /** `ActivityManager.isLowRamDevice()`. */
    val lowRamDevice: Boolean,
    /** `ActivityManager.MemoryInfo.totalMem`, bytes. */
    val totalRamBytes: Long,
)

private const val GIB = 1024L * 1024L * 1024L

/** Below this much RAM (a "3 GB" phone reports ~2.7 GiB) the cheapest tier is the only safe one. */
internal const val LOW_TIER_RAM_BYTES: Long = 3L * GIB

/** "4 GB" phones (reporting ~3.6 GiB) ship the weakest GPUs of their generation. */
internal const val MEDIUM_TIER_RAM_BYTES: Long = 9L * GIB / 2

/** Media performance class of Android 13 (T): a recent upper mid-range device or better. */
internal const val CAPABLE_PERFORMANCE_CLASS: Int = 33

/**
 * The tier to start with from static signals only. Most phones declare no performance class
 * and RAM says little about the GPU, so anything that is not clearly weak starts at
 * [RenderTier.High] and [TierGovernor] lowers it when the frames prove it too heavy.
 */
fun initialTier(signals: DeviceSignals): RenderTier = when {
    signals.mediaPerformanceClass >= CAPABLE_PERFORMANCE_CLASS -> RenderTier.High
    signals.lowRamDevice || signals.totalRamBytes in 1 until LOW_TIER_RAM_BYTES -> RenderTier.Low
    signals.totalRamBytes in 1 until MEDIUM_TIER_RAM_BYTES -> RenderTier.Medium
    else -> RenderTier.High
}

/**
 * The tier actually used: the user's explicit choice wins; Auto takes the lower of what was
 * learned for this device and what the temperature allows right now ([hot] lowers it by one).
 */
fun effectiveTier(quality: GraphicsQuality, learned: RenderTier, hot: Boolean): RenderTier = when (quality) {
    GraphicsQuality.High -> RenderTier.High
    GraphicsQuality.Efficient -> RenderTier.Low
    GraphicsQuality.Auto -> if (hot) learned.lower() else learned
}

/**
 * Learns whether the current tier fits the device from the GPU time of rendered frames.
 *
 * Frames come in windows of [windowFrames]; a frame is heavy when the GPU needed more than
 * [heavyRatio] of its frame interval. A window with at least [heavyShare] heavy frames is a
 * strike; [strikesToLower] strikes in a row lower the tier by one, then counting starts over
 * at the new tier. A good window clears the strikes, so one hiccup (an app starting in the
 * background, a screenshot) never lowers anything. It only ever lowers: a cheaper tier is
 * always faster, so its frames say nothing about whether a richer one would fit.
 */
class TierGovernor(
    start: RenderTier,
    private val windowFrames: Int = WINDOW_FRAMES,
    private val heavyRatio: Float = HEAVY_RATIO,
    private val heavyShare: Float = HEAVY_SHARE,
    private val strikesToLower: Int = STRIKES_TO_LOWER,
) {
    var tier: RenderTier = start
        private set

    private var frames = 0
    private var heavy = 0
    private var strikes = 0

    /**
     * Feeds one frame: [gpuNanos] of GPU work and the [intervalNanos] the display gives a
     * frame. Returns true when [tier] was lowered by this frame.
     */
    fun onFrame(gpuNanos: Long, intervalNanos: Long): Boolean {
        if (tier == RenderTier.Low || gpuNanos <= 0L || intervalNanos <= 0L) return false
        frames++
        if (gpuNanos > intervalNanos * heavyRatio) heavy++
        if (frames < windowFrames) return false
        val strike = heavy >= windowFrames * heavyShare
        frames = 0
        heavy = 0
        strikes = if (strike) strikes + 1 else 0
        if (strikes < strikesToLower) return false
        strikes = 0
        tier = tier.lower()
        return true
    }

    companion object {
        const val WINDOW_FRAMES: Int = 90
        const val HEAVY_RATIO: Float = 0.9f
        const val HEAVY_SHARE: Float = 0.3f
        const val STRIKES_TO_LOWER: Int = 2
    }
}
