package com.zfl.launcher.island

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Accessibility service that owns the Island window (an accessibility overlay is the one window
 * type above the status bar, so the capsule around the camera can be touched) and runs
 * user-assigned global home gestures (notifications, quick settings, lock screen) via
 * [performGlobalAction]. It subscribes to no events and cannot read window content.
 */
class IslandWindowService : AccessibilityService() {
    override fun onServiceConnected(): Unit {
        super.onServiceConnected()
        IslandAccess.windowService(this, this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?): Unit = Unit

    override fun onInterrupt(): Unit = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        IslandAccess.windowService(this, null)
        return super.onUnbind(intent)
    }

    override fun onDestroy(): Unit {
        IslandAccess.windowService(this, null)
        super.onDestroy()
    }
}
