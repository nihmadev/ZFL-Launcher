package com.zfl.launcher.settings

/** Device-local. A launcher backup must never opt another device into wallpaper access. */
enum class WallpaperSource {
    Automatic, Private, Restricted;

    companion object {
        fun resolve(saved: String?, granted: Boolean): WallpaperSource = when {
            saved == null && granted -> Automatic
            else -> entries.firstOrNull { it.name == saved } ?: Restricted
        }
    }
}
