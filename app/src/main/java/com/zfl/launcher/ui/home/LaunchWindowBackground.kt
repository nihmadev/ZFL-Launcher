package com.zfl.launcher.ui.home

import android.graphics.drawable.ColorDrawable
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.toArgb

/** Keep the window opaque while Home is covered. Restore wallpaper behind the full
 * return card after its first draw, before the readiness gate lets the card shrink.
 * Disposing a cancelled or replaced request also restores the original window. */
@Composable
internal fun LaunchWindowBackground(window: Window, host: AppLaunchTransitions) {
    val request = host.request ?: return
    val phase = host.stage.phase
    if (phase == AppLaunchPhase.Opening) return
    if (phase == AppLaunchPhase.Returning) {
        if (host.returnFrameCommitted) return
        if (host.focused) {
            DisposableEffect(window, request) {
                val view = window.decorView
                val observer = view.viewTreeObserver
                var active = true
                val commit = Runnable {
                    if (active && host.request === request && host.stage.phase == AppLaunchPhase.Returning) {
                        host.returnFrameCommitted = true
                    }
                }
                if (view.isHardwareAccelerated) {
                    observer.registerFrameCommitCallback(commit)
                    view.invalidate()
                } else {
                    view.postOnAnimation(commit)
                }
                onDispose {
                    active = false
                    if (observer.isAlive) observer.unregisterFrameCommitCallback(commit)
                    view.removeCallbacks(commit)
                }
            }
        }
    }
    DisposableEffect(window, request) {
        val flag = WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER
        val showWallpaper = window.attributes.flags and flag != 0
        val previous = window.decorView.background
        window.setBackgroundDrawable(ColorDrawable(request.color.toArgb()))
        if (showWallpaper) window.clearFlags(flag)
        onDispose {
            if (showWallpaper) window.addFlags(flag)
            window.setBackgroundDrawable(previous)
        }
    }
}
