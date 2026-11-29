package com.zfl.launcher.ui.home

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.viewinterop.AndroidView
import com.zfl.launcher.data.AppEntry
import com.zfl.launcher.data.HomeEntry
import com.zfl.launcher.ui.icon.LocalIconLoader
import com.zfl.launcher.settings.LocalSettingsState
import androidx.compose.ui.platform.LocalDensity

internal val LocalNativeTransitions = staticCompositionLocalOf<NativeTransitionHost?> { null }
internal val LocalTransitionPlacement = staticCompositionLocalOf<TransitionPlacement?> { null }

/** A grid's measured geometry and current-page eligibility, updated by its existing layout. */
internal class TransitionGrid(val home: Boolean) {
    var geometry: GridGeometry? = null
    var visible: Boolean = false
}

internal data class TransitionPlacement(val grid: TransitionGrid, val cell: Int)

/**
 * Purpose: Give the native animation engine a real View containing the existing Compose cell.
 * Invocation: HomeIcon on the workspace, dock and folder; previews retain their original path.
 * Contract: The parent composition supplies settings, artwork and badges. No recycled View is
 * rebound to another app. AndroidView owns attachment; onRelease unregisters and disposes it.
 * Verification: Source integration only; Android build, touch and software capture tests pending.
 * Visual: The original icon, label and badge remain the cell's only presentation.
 */
@Composable
internal fun NativeTransitionCell(
    entry: HomeEntry,
    slot: IconSlot,
    modifier: Modifier,
    content: @Composable ((Rect) -> Unit) -> Unit,
) {
    val host = LocalNativeTransitions.current
    if (host == null) {
        Box(modifier) { content {} }
        return
    }
    val placement = LocalTransitionPlacement.current
    val loader = LocalIconLoader.current
    val iconPx = with(LocalDensity.current) { slot.iconSize.roundToPx() }
    val corner = LocalSettingsState.current.iconCorner
    val parent = rememberCompositionContext()
    val current = rememberUpdatedState(content)
    val cell = remember(entry.id, placement?.grid) { NativeTransitionCellData(entry, placement) }
    SideEffect {
        cell.entry = entry
        cell.placement = placement
        cell.corner = corner
        cell.artwork = { (cell.entry as? AppEntry)?.app?.let { loader.cached(it, iconPx) } }
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            ComposeView(context).apply {
                id = View.generateViewId()
                setParentCompositionContext(parent)
                cell.view = this
                host.cells.add(cell)
                addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> host.modelReady() }
                setContent { current.value { cell.artworkWindow = it } }
            }
        },
        update = { it.setParentCompositionContext(parent) },
        onRelease = {
            host.cells.remove(cell)
            cell.view = null
            it.disposeComposition()
        },
    )
}

/**
 * Purpose: Present the dock and page pill as one native snapshot strip, including glass.
 * Invocation: HomeScreen's bottom Column. Contract: Child cells stay descendants of this View,
 * so the engine excludes the selected dock cell before taking its one strip snapshot.
 * Verification: Source only; glass and clipping need device checks.
 * Visual: The existing complete bottom bar enters from the bottom after the grid starts.
 */
@Composable
internal fun NativeTransitionStrip(modifier: Modifier, content: @Composable () -> Unit) {
    val host = LocalNativeTransitions.current
    if (host == null) {
        Box(modifier) { content() }
        return
    }
    val parent = rememberCompositionContext()
    val current = rememberUpdatedState(content)
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { context ->
            ComposeView(context).apply {
                id = View.generateViewId()
                setParentCompositionContext(parent)
                host.strips.add(this)
                setContent {
                    CompositionLocalProvider(LocalTransitionPlacement provides null) { current.value() }
                }
            }
        },
        update = { it.setParentCompositionContext(parent) },
        onRelease = {
            host.strips.remove(it)
            it.disposeComposition()
        },
    )
}
