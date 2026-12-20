package com.zfl.launcher.ui.glass

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.min
import com.zfl.launcher.ui.theme.LiquidGlassTokens

/**
 * Node behind [glass]: tracks the window position, draws Liquid glass when the style asks
 * for it and it can be drawn, Frosted glass otherwise, then the content on top.
 *
 * Everything that changes while the element is on screen (position, light, touch) is read
 * in the draw phase; nothing here causes a recomposition.
 */
internal class GlassNode(
    private var shape: Shape,
    private var tint: Color,
    private var stroke: Color,
    private var profile: GlassProfile,
) : DelegatingNode(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    override val shouldAutoInvalidate: Boolean get() = false

    private var windowPos = Offset.Zero
    // Where the element is at rest inside a [GlassAnchor], Unspecified outside one.
    private var restPos = Offset.Unspecified
    // The window position the wallpaper is sampled at in this frame: live or at rest.
    private var samplePos = Offset.Zero

    // Outline, rebuilt only when the size, direction or shape change.
    private var outlineSize = Size.Unspecified
    private var outlineDirection = LayoutDirection.Ltr
    private val path = Path()
    private var outlineValid = false

    private val frosted = FrostedGlass()

    // Liquid glass state: created on first use on Android 13+.
    private var liquid: LiquidGlassPainter? = null
    private val frame = LiquidGlassFrame()
    private var liquidDrawn = false

    // Cached offscreen Liquid glass backdrop when stationary (e.g. dock and pill during swipes).
    private var liquidLayer: GraphicsLayer? = null
    private var liquidCacheValid = false
    private var prevDrawPos = Offset.Unspecified
    private var cachedSource: GlassSource? = null
    private var cachedStyle: GlassStyle? = null
    private var cachedSize = Size.Unspecified
    private var cachedPos = Offset.Unspecified
    private var cachedShape: Shape? = null
    private var cachedTint = Color.Unspecified
    private var cachedStroke = Color.Unspecified
    private var cachedProfile: GlassProfile? = null
    private var cachedDirection = LayoutDirection.Ltr
    private var cachedLightAngle = 0f
    private var layerDensity: Density? = null

    // Background brightness under the element, recomputed when it moves or the wallpaper changes.
    private var toneValid = false
    private var toneSource: GlassSource? = null
    private var tonePos = Offset.Unspecified
    private var toneSize = Size.Unspecified
    private var toneAlpha = 0f
    private var luminance = 0.5f

    // Touch reaction of buttons, see [GlassPress]. Only touch profiles get a pointer node: on a
    // panel it would swallow touches meant for what lies under it (a swipe that starts on the
    // dock must still turn the page).
    private var touchNode: GlassTouchNode? = null
    private val press = GlassPress { coroutineScope }

    override fun onAttach() {
        syncTouchNode()
    }

    fun update(shape: Shape, tint: Color, stroke: Color, profile: GlassProfile) {
        var changed = false
        if (shape != this.shape) {
            this.shape = shape
            outlineValid = false
            changed = true
        }
        if (tint != this.tint) {
            this.tint = tint
            toneValid = false
            changed = true
        }
        if (stroke != this.stroke) {
            this.stroke = stroke
            changed = true
        }
        if (profile != this.profile) {
            this.profile = profile
            if (isAttached) syncTouchNode()
            changed = true
        }
        if (changed) {
            liquidCacheValid = false
            invalidateDraw()
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val pos = coordinates.positionInWindow()
        val rest = nearestAnchor()?.restPositionOf(coordinates) ?: Offset.Unspecified
        val liveChanged = pos != windowPos
        val restChanged = rest != restPos
        windowPos = pos
        restPos = rest
        // Anchored glass below High only redraws when its rest position changes: while the
        // anchored content moves, the platform moves the recorded drawing along with it.
        val anchored = rest.isSpecified && currentValueOf(LocalGlassStyle).tier != RenderTier.High
        if (if (anchored) restChanged else liveChanged) invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        if (!outlineValid || size != outlineSize || layoutDirection != outlineDirection) {
            path.reset()
            path.addOutline(shape.createOutline(size, layoutDirection, this))
            frame.outline = glassOutlineOf(shape, size, layoutDirection, this)
            outlineSize = size
            outlineDirection = layoutDirection
            outlineValid = true
            liquidCacheValid = false
            frosted.onResize()
        }
        // Read in the draw phase, so a new wallpaper, style or light redraws this node.
        val source = currentValueOf(LocalGlassSource)
        val style = currentValueOf(LocalGlassStyle)
        samplePos = if (restPos.isSpecified && style.tier != RenderTier.High) restPos else windowPos

        liquidDrawn = false
        if (style.mode == GlassMode.Liquid && source?.sharp != null && Build.VERSION.SDK_INT >= LIQUID_GLASS_MIN_SDK) {
            // A pressed button grows and follows the finger, content included; the hit area stays put.
            if (press.measure(size.width, size.height, LiquidGlassTokens.PressGrow.toPx(), LiquidGlassTokens.DragStretch.toPx())) {
                liquidCacheValid = false
                withTransform({
                    translate(press.translationX, press.translationY)
                    scale(press.scaleX, press.scaleY, center)
                }) {
                    liquidDrawn = drawLiquidDirect(source, style)
                    if (liquidDrawn) this@draw.drawContent()
                }
            } else {
                liquidDrawn = drawLiquidCachedOrDirect(source, style)
                if (liquidDrawn) drawContent()
            }
            if (liquidDrawn) return
        } else {
            releaseLiquidLayer()
        }

        // Frosted, or the flat tint without a wallpaper.
        val color = if (tint.isSpecified) tint else Color.White.copy(alpha = style.tintAlpha)
        with(frosted) {
            drawBody(path, source, color, samplePos, style.fallback)
            if (style.edge) drawEdge(path, stroke)
        }
        drawContent()
    }

    @RequiresApi(LIQUID_GLASS_MIN_SDK)
    private fun ContentDrawScope.drawLiquidCachedOrDirect(source: GlassSource, style: GlassStyle): Boolean {
        if (frame.outline == null || source.body == null) return false
        val lightAngle = currentValueOf(LocalGlassLight).angle
        val moving = prevDrawPos != samplePos
        prevDrawPos = samplePos
        if (moving) {
            liquidCacheValid = false
            return drawLiquidDirect(source, style, lightAngle)
        }
        val margin = LiquidGlassTokens.ShadowRadius.toPx() + LiquidGlassTokens.ShadowOffsetY.toPx()
        val w = ceil(size.width + margin * 2f).toInt()
        val h = ceil(size.height + margin * 2f).toInt()
        if (w <= 0 || h <= 0) return false
        val layer = liquidLayer ?: requireGraphicsContext().createGraphicsLayer().also {
            it.compositingStrategy = LayerCompositingStrategy.Offscreen
            liquidLayer = it
        }
        val hit = liquidCacheValid &&
            source === cachedSource &&
            style == cachedStyle &&
            size == cachedSize &&
            samplePos == cachedPos &&
            shape == cachedShape &&
            tint == cachedTint &&
            stroke == cachedStroke &&
            profile == cachedProfile &&
            layoutDirection == cachedDirection &&
            lightAngle == cachedLightAngle
        if (!hit) {
            prepareFrame(source, style, lightAngle)
            val painter = liquid ?: LiquidGlassPainter().also { liquid = it }
            var ok = false
            // The layer's own overload with a plain Density: recording through the node's draw
            // scope (`ContentDrawScope.record`) makes the shared scope's density point at itself
            // and the first density read inside overflows the stack.
            layer.record(recordDensity(), layoutDirection, IntSize(w, h)) {
                translate(margin, margin) {
                    ok = with(painter) { draw(frame, source) }
                }
            }
            if (!ok) {
                liquidCacheValid = false
                return false
            }
            liquidCacheValid = true
            cachedSource = source
            cachedStyle = style
            cachedSize = size
            cachedPos = samplePos
            cachedShape = shape
            cachedTint = tint
            cachedStroke = stroke
            cachedProfile = profile
            cachedDirection = layoutDirection
            cachedLightAngle = lightAngle
        }
        translate(-margin, -margin) {
            drawLayer(layer)
        }
        return true
    }

    @RequiresApi(LIQUID_GLASS_MIN_SDK)
    private fun DrawScope.drawLiquidDirect(
        source: GlassSource,
        style: GlassStyle,
        lightAngle: Float = currentValueOf(LocalGlassLight).angle,
    ): Boolean {
        prepareFrame(source, style, lightAngle)
        val painter = liquid ?: LiquidGlassPainter().also { liquid = it }
        return with(painter) { draw(frame, source) }
    }

    private fun DrawScope.prepareFrame(source: GlassSource, style: GlassStyle, lightAngle: Float) {
        updateTone(source, style)
        val rimToken = when (profile) {
            GlassProfile.Panel -> LiquidGlassTokens.PanelRim
            GlassProfile.Button -> LiquidGlassTokens.ButtonRim
            GlassProfile.SmallButton -> LiquidGlassTokens.SmallButtonRim
            GlassProfile.Tile -> LiquidGlassTokens.TileRim
        }
        val rim = effectiveRim(rimToken.toPx(), size.width, size.height)
        frame.windowPos = samplePos
        frame.rim = rim
        // Never further than the middle: the sample would come out on the other side.
        frame.refraction = min(
            rim * LiquidGlassTokens.MaxRefraction * style.refraction.coerceIn(0f, 1f),
            min(size.width, size.height) / 2f,
        )
        frame.highlight = stroke
        frame.edge = style.edge
        frame.aberration = style.tier == RenderTier.High
        frame.lightAngle = lightAngle
        val touch = press.touch
        frame.touchX = touch.x
        frame.touchY = touch.y
        frame.touchAmount = press.amount.coerceIn(0f, 1f)
    }

    /** Recomputes the tint for the background brightness only when something it depends on changed. */
    private fun updateTone(source: GlassSource, style: GlassStyle) {
        if (toneValid && source === toneSource && samplePos == tonePos && outlineSize == toneSize && style.tintAlpha == toneAlpha) return
        toneValid = true
        toneSource = source
        tonePos = samplePos
        toneSize = outlineSize
        toneAlpha = style.tintAlpha
        val k = source.downscale.toFloat()
        luminance = source.luminance?.mean(
            samplePos.x / k, samplePos.y / k,
            (samplePos.x + outlineSize.width) / k, (samplePos.y + outlineSize.height) / k,
        ) ?: luminance
        if (tint.isSpecified) {
            fixedTone(tint.red, tint.green, tint.blue, tint.alpha, luminance, frame.tone)
        } else {
            glassTone(luminance, style.tintAlpha, frame.tone)
        }
    }

    private fun syncTouchNode() {
        val node = touchNode
        if (profile.touch && node == null) {
            touchNode = delegate(GlassTouchNode(press, ::touchEnabled))
        } else if (!profile.touch && node != null) {
            undelegate(node)
            touchNode = null
        }
    }

    /** A standalone copy of the draw scope's density, reused while the density stays the same. */
    private fun DrawScope.recordDensity(): Density =
        layerDensity?.takeIf { it.density == density && it.fontScale == fontScale }
            ?: Density(density, fontScale).also { layerDensity = it }

    private fun releaseLiquidLayer() {
        liquidLayer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        liquidLayer = null
        liquidCacheValid = false
    }

    /** Frosted glass has nothing to light up: its buttons don't react. */
    private fun touchEnabled(): Boolean = liquidDrawn

    override fun onDetach() {
        releaseLiquidLayer()
        press.reset()
    }
}
