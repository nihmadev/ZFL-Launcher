package com.zfl.launcher.ui.home

import com.zfl.launcher.settings.HomeBinding
import kotlin.math.abs

/** One pointer sequence. A locked horizontal axis never becomes a global vertical swipe. */
class HomeSwipe(private val slop: Float, private val threshold: Float) {
    private var vertical: Boolean? = null
    private var cancelled = false
    private var finished = false
    private var reached: HomeBinding? = null

    val binding: HomeBinding? get() = reached.takeIf { !cancelled && !finished }
    val claimed: Boolean get() = binding != null

    val ownsVertical: Boolean get() = vertical == true && !cancelled && !finished

    fun move(x: Float, y: Float, consumed: Boolean, pointers: Int, enabled: Boolean) {
        if (finished || cancelled) return
        if (consumed || pointers != 1 || !enabled) { cancel(); return }
        if (vertical == null && x * x + y * y > slop * slop) {
            // Defer near-diagonal starts until travel gives a clearer direction.
            vertical = when {
                abs(x) > abs(y) * 1.35f -> false
                abs(y) > abs(x) * 1.15f -> true
                maxOf(abs(x), abs(y)) >= 2 * slop -> abs(y) > abs(x)
                else -> null
            }
        }
        if (vertical == false) { cancel(); return }
        if (vertical == true && reached == null && abs(y) > threshold) {
            reached = if (y < 0) HomeBinding.SwipeUp else HomeBinding.SwipeDown
        }
    }

    fun release(y: Float = 0f, velocity: Float = 0f, flingSpeed: Float = Float.POSITIVE_INFINITY): HomeBinding? {
        if (ownsVertical && reached == null && abs(y) >= maxOf(2 * slop, threshold / 2) &&
            abs(velocity) >= flingSpeed && velocity * y > 0
        ) {
            reached = if (y < 0) HomeBinding.SwipeUp else HomeBinding.SwipeDown
        }
        if (cancelled || finished) return null
        finished = true
        return reached
    }

    fun cancel() { cancelled = true; reached = null }
}
