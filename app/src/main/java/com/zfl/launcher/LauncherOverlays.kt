package com.zfl.launcher

import android.content.pm.ShortcutInfo
import androidx.compose.ui.geometry.Rect
import com.zfl.launcher.data.HomeEntry

/** Long-press menu that is currently open: for which item, and where its icon is on screen. */
data class MenuTarget(
    val entry: HomeEntry,
    val iconBounds: Rect,
    val inDock: Boolean,
    val shortcuts: List<ShortcutInfo>,
    /** False for apps opened from the App Library that aren't on the Home Screen. */
    val onHome: Boolean = true,
    /** Opened from the App Library: offers pinning and the category there. */
    val inLibrary: Boolean = false,
)

/** Which search UI is open. */
enum class SearchMode {
    /** Home Screen search: suggestions and a search field above the keyboard. */
    Spotlight,
    /** The App Library search: every app in alphabetical order with a letter index. */
    Library,
}

/** A folder opened on top of the home screen; it grows out of [iconBounds]. */
data class OpenFolder(
    val id: String,
    val iconBounds: Rect,
    /** Opened via "Rename": focus the title field right away. */
    val renaming: Boolean = false,
)
