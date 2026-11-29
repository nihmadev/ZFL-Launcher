package com.zfl.launcher.ui.home

import android.app.Activity
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import com.ivanchan.launcher.combined.transitions.LauncherGeometry
import com.ivanchan.launcher.combined.transitions.LauncherScene
import com.ivanchan.launcher.combined.transitions.MotionMath
import com.ivanchan.launcher.combined.transitions.CombinedTransitionController
import com.zfl.launcher.data.AppEntry
import com.zfl.launcher.data.AppInfo
import com.zfl.launcher.data.HomeEntry
import kotlin.math.abs

internal class NativeTransitionCellData(var entry: HomeEntry, var placement: TransitionPlacement?) {
    var view: View? = null
    var artworkWindow: Rect = Rect.Zero
    var corner: Float = 0f
    var artwork: () -> ImageBitmap? = { null }
}

internal data class NativeLaunch(val app: AppInfo, val bounds: Rect)

/**
 * Purpose: Adapt ZFL's real cells to the combined animation runtime without changing its clocks.
 * Invocation: MainActivity's LauncherHost callbacks and common app-launch gate.
 * Contract: Activity-owned, main-thread registry; composition removes cells on disposal. Only a
 * settled visible grid participates. App identity includes profile; bounds disambiguate duplicates.
 * No package icon reload, network, reflection into ZFL, or independent launch implementation.
 * Verification: Source checks only; native ComposeView capture and touch require Android testing.
 * Visual: Original cell snapshots ripple; the selected styled icon becomes the white launch card.
 */
internal class NativeTransitionHost(private val activity: Activity) {
    val cells: MutableSet<NativeTransitionCellData> = linkedSetOf()
    val strips: MutableSet<View> = linkedSetOf()
    val grids: MutableSet<TransitionGrid> = linkedSetOf()
    var workspaceAvailable: Boolean = false
    private val ready = Runnable { CombinedTransitionController.onLauncherModelReady(activity) }

    /** Coalesce cell-layout notifications after Compose has measured all current children. */
    fun modelReady() {
        root().removeCallbacks(ready)
        root().post(ready)
    }

    /** Activity teardown owns the final callback removal; composition owns its individual cells. */
    fun dispose() {
        root().removeCallbacks(ready)
        cells.clear()
        strips.clear()
        grids.clear()
    }

    fun root(): ViewGroup = activity.findViewById(android.R.id.content)

    /** Loading is distinct from an unsupported surface: do not consume the cold entry token early. */
    fun laidOut(): Boolean = root().isLaidOut && grids.any { it.geometry != null }

    private fun data(view: View): NativeTransitionCellData? = cells.firstOrNull { it.view === view }

    fun source(app: AppInfo, bounds: Rect): View? = cells.firstOrNull {
        val candidate = (it.entry as? AppEntry)?.app
        candidate?.key == app.key && it.view?.let(LauncherGeometry::visible) == true &&
            abs(it.artworkWindow.left - bounds.left) < 1f &&
            abs(it.artworkWindow.top - bounds.top) < 1f &&
            abs(it.artworkWindow.width - bounds.width) < 1f &&
            abs(it.artworkWindow.height - bounds.height) < 1f && it.artwork() != null &&
            (it.placement?.grid?.visible ?: workspaceAvailable)
    }?.view

    fun bounds(view: View): RectF {
        val rect = requireNotNull(data(view)).artworkWindow
        val location = IntArray(2)
        view.getLocationInWindow(location)
        return RectF(rect.left - location[0], rect.top - location[1], rect.right - location[0], rect.bottom - location[1])
    }

    fun drawable(view: View): Drawable = BitmapDrawable(
        activity.resources, requireNotNull(requireNotNull(data(view)).artwork()).asAndroidBitmap(),
    )

    fun corner(view: View): Float = requireNotNull(data(view)).corner

    /**
     * Purpose: Capture only the selected/current surface using actual packed cell coordinates.
     * Invocation: Native controller before hiding originals. Contract: No guessed dense indices;
     * widgets retain their slots, offscreen pages are excluded, dock children are never grid items.
     * Verification: Registry and scene contract review; runtime remains untested.
     * Visual: Grid anchor follows its measured frame; floating dock preserves its bottom inset.
     */
    fun scene(selected: View?): LauncherScene? {
        val selectedGrid = selected?.let(::data)?.placement?.grid
        val surface = selectedGrid ?: grids.firstOrNull {
            it.home && it.visible && workspaceAvailable
        } ?: return null
        if (!surface.visible) return null
        val geometry = surface.geometry ?: return null
        val root = root()
        if (!root.isLaidOut || geometry.cellHeight <= 0f) return null
        val location = IntArray(2)
        root.getLocationInWindow(location)
        val scene = LauncherScene(
            root, root, surface.home,
            geometry.origin.x - location[0] + geometry.cellWidth * geometry.columns / 2f,
            geometry.origin.y - location[1] + geometry.cellHeight * (MotionMath.centerRow(geometry.columns, geometry.rows) + 0.5f),
            geometry.cellHeight,
        )
        for (cell in cells) {
            val placement = cell.placement ?: continue
            val view = cell.view ?: continue
            if (placement.grid !== surface || !LauncherGeometry.visible(view)) continue
            scene.addIcon(view, geometry.grid.columnOf(placement.cell), geometry.grid.rowOf(placement.cell), geometry.columns, geometry.rows)
        }
        if (surface.home && workspaceAvailable) {
            strips.filter(LauncherGeometry::visible).forEach(scene::addStrip)
        }
        return scene
    }
}
