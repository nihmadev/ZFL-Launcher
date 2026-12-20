package com.zfl.launcher.ui.glass

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.platform.InspectorInfo

/**
 * Content that moves only for a while and has a fixed place at rest: a page being swiped, the
 * dock sliding away, a folder panel growing out of its tile. Below [RenderTier.High], glass
 * inside it samples the wallpaper where it will be at rest instead of where it is in this
 * frame, so the lens it rendered once moves along with the content: no shader runs and no
 * page is redrawn while it moves. [RenderTier.High] keeps sampling the live position.
 *
 * Content that rests where the window starts (pager pages) needs only [glassAnchor]; other
 * content also measures its rest position with [glassAnchorRest].
 */
class GlassAnchor {
    private var restOrigin: Offset = Offset.Zero
    private var coordinates: LayoutCoordinates? = null

    /** Where [child] (inside the anchored content) is in the window at rest, or null when unknown. */
    internal fun restPositionOf(child: LayoutCoordinates): Offset? {
        val anchor = coordinates?.takeIf { it.isAttached } ?: return null
        if (!child.isAttached) return null
        return restOrigin + anchor.localPositionOf(child, Offset.Zero)
    }

    internal fun attach(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    internal fun rest(origin: Offset) {
        restOrigin = origin
    }
}

/**
 * Marks the anchored content. Goes after the modifiers that move it for a while (the page
 * effect, a slide or grow animation), so positions measured from here leave that motion out.
 */
fun Modifier.glassAnchor(anchor: GlassAnchor): Modifier = this then GlassAnchorElement(anchor)

/** Measures the rest position of the anchored content; goes before the modifiers that move it. */
fun Modifier.glassAnchorRest(anchor: GlassAnchor): Modifier = onPlaced { anchor.rest(it.positionInWindow()) }

/** The anchor of the closest anchored content around [this] glass node, if any. */
internal fun GlassNode.nearestAnchor(): GlassAnchor? = (findNearestAncestor(GlassAnchorNode.KEY) as? GlassAnchorNode)?.anchor

private data class GlassAnchorElement(val anchor: GlassAnchor) : ModifierNodeElement<GlassAnchorNode>() {
    override fun create(): GlassAnchorNode = GlassAnchorNode(anchor)

    override fun update(node: GlassAnchorNode) {
        node.anchor = anchor
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glassAnchor"
    }
}

private class GlassAnchorNode(var anchor: GlassAnchor) : Modifier.Node(), LayoutAwareModifierNode, TraversableNode {
    override val traverseKey: Any get() = KEY

    override fun onPlaced(coordinates: LayoutCoordinates) {
        anchor.attach(coordinates)
    }

    companion object {
        const val KEY: String = "com.zfl.launcher.GlassAnchor"
    }
}
