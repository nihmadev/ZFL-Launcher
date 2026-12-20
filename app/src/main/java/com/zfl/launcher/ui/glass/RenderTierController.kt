package com.zfl.launcher.ui.glass

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Owns the [RenderTier] of the launcher window: starts from [initialTier], learns from the
 * GPU time of the frames the window actually renders ([TierGovernor]) and drops one tier
 * while the device is hot. The learned tier is kept for this device, OS build and app
 * version; nothing else is stored and nothing leaves the device.
 *
 * A lowered tier takes effect only after the window has been idle for [APPLY_DELAY_MS], so
 * the look never changes in the middle of an animation. Main thread, except the frame
 * callback, which runs on its own thread and only feeds the governor.
 */
class RenderTierController(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val powerManager: PowerManager? = context.getSystemService(PowerManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val mainExecutor = context.mainExecutor
    private val deviceKey = "${Build.FINGERPRINT}|${versionCode(context)}"
    private val signals = deviceSignals(context)

    private var learned: RenderTier = storedTier() ?: initialTier(signals)
    private var quality = GraphicsQuality.Auto
    private var hot = false

    /** The tier to draw with; snapshot state, so readers in the draw phase follow it. */
    var tier: RenderTier by mutableStateOf(effectiveTier(quality, learned, hot))
        private set

    private var window: Window? = null
    private var metricsThread: HandlerThread? = null
    private var governor: TierGovernor? = null
    @Volatile private var pending: RenderTier? = null

    private val applyPending = Runnable {
        val next = pending ?: return@Runnable
        pending = null
        if (next < learned) {
            learned = next
            prefs.edit { putString(KEY_TIER, next.name).putString(KEY_DEVICE, deviceKey) }
            Log.i(GLASS_TAG, "Render tier lowered to $next after slow frames")
            publish()
            if (learned == RenderTier.Low) stopListening()
        }
    }

    private val frameListener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        val governor = governor ?: return@OnFrameMetricsAvailableListener
        if (hot) return@OnFrameMetricsAvailableListener
        if (governor.onFrame(metrics.getMetric(FrameMetrics.GPU_DURATION), metrics.getMetric(FrameMetrics.DEADLINE))) {
            pending = governor.tier
        }
        // Applied once the window has stopped drawing for a moment.
        if (pending != null) {
            main.removeCallbacks(applyPending)
            main.postDelayed(applyPending, APPLY_DELAY_MS)
        }
    }

    private val thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
        val nowHot = status >= PowerManager.THERMAL_STATUS_SEVERE
        if (nowHot != hot) {
            hot = nowHot
            publish()
        }
    }

    /** Starts watching [window] while it is shown; [stop] undoes it. */
    fun start(window: Window) {
        this.window = window
        powerManager?.addThermalStatusListener(mainExecutor, thermalListener)
        hot = (powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_SEVERE
        publish()
        syncListening()
    }

    fun stop() {
        powerManager?.removeThermalStatusListener(thermalListener)
        stopListening()
        main.removeCallbacks(applyPending)
        window = null
    }

    /** The user's choice in settings: only Auto learns from frames. */
    fun setQuality(quality: GraphicsQuality) {
        if (quality == this.quality) return
        this.quality = quality
        publish()
        syncListening()
    }

    private fun publish() {
        tier = effectiveTier(quality, learned, hot)
    }

    private fun syncListening() {
        val listen = window != null && quality == GraphicsQuality.Auto && learned > RenderTier.Low
        if (listen && metricsThread == null) {
            val thread = HandlerThread("ZflFrameMetrics").also { it.start() }
            metricsThread = thread
            governor = TierGovernor(learned)
            window?.addOnFrameMetricsAvailableListener(frameListener, Handler(thread.looper))
        } else if (!listen) {
            stopListening()
        }
    }

    private fun stopListening() {
        val thread = metricsThread ?: return
        runCatching { window?.removeOnFrameMetricsAvailableListener(frameListener) }
        thread.quitSafely()
        metricsThread = null
        governor = null
        pending = null
    }

    /** The tier learned earlier on this exact device build and app version, if any. */
    private fun storedTier(): RenderTier? {
        if (prefs.getString(KEY_DEVICE, null) != deviceKey) return null
        return RenderTier.entries.firstOrNull { it.name == prefs.getString(KEY_TIER, null) }
    }

    private companion object {
        const val PREFS = "render_tier"
        const val KEY_TIER = "learned_tier"
        const val KEY_DEVICE = "device"
        const val APPLY_DELAY_MS = 700L

        fun deviceSignals(context: Context): DeviceSignals {
            val activityManager = context.getSystemService(ActivityManager::class.java)
            val memory = ActivityManager.MemoryInfo().also { activityManager?.getMemoryInfo(it) }
            return DeviceSignals(
                mediaPerformanceClass = Build.VERSION.MEDIA_PERFORMANCE_CLASS,
                lowRamDevice = activityManager?.isLowRamDevice ?: false,
                totalRamBytes = memory.totalMem,
            )
        }

        fun versionCode(context: Context): Long = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        }.getOrDefault(0L)
    }
}
