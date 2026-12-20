package com.zfl.launcher.ui.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.zfl.launcher.settings.HomeBinding
import androidx.compose.ui.input.pointer.util.VelocityTracker

/** Main runs after child widgets but before the parent pager. Reserve vertical motion before dispatch. */
internal fun Modifier.homeSwipe(
    enabled: Boolean,
    threshold: Float,
    flingSpeed: Float,
    canHandle: (HomeBinding) -> Boolean,
    stillEnabled: () -> Boolean,
    onAction: (HomeBinding) -> Unit,
): Modifier = if (!enabled) this else pointerInput(threshold, flingSpeed, enabled) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
        val sequence = HomeSwipe(viewConfiguration.touchSlop, threshold)
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                // A second finger, child consumption or focus loss invalidates even an armed action.
                if (event.changes.size != 1 || !stillEnabled() || change.isConsumed) {
                    sequence.cancel()
                    break
                }
                val travel = change.position - down.position
                tracker.addPosition(change.uptimeMillis, change.position)
                sequence.move(travel.x, travel.y, false, 1, true)
                if (!sequence.ownsVertical) {
                    if (!change.pressed) break
                    continue
                }
                val direction = sequence.binding ?: if (travel.y < 0) HomeBinding.SwipeUp else HomeBinding.SwipeDown
                if (!canHandle(direction)) break
                change.consume()
                if (!change.pressed) {
                    sequence.release(travel.y, tracker.calculateVelocity().y, flingSpeed)?.let(onAction)
                    break
                }
            }
        } finally {
            sequence.cancel()
        }
    }
}
