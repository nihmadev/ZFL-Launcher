package com.zfl.launcher.ui.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.zfl.launcher.ui.glass.WallpaperBlur
import kotlin.math.ceil

/*
 * Blur of the Home Screen behind folders, menus and search.
 *
 * Animating a blur radius re-blurs the whole screen on every frame, which mid-range GPUs
 * can't do at 120 Hz. Instead the home content is recorded into a layer and drawn twice:
 * sharp ([recordHomeContent]) and overlaid with a blurred, opaque backdrop fading in with
 * alpha p ([BlurredHomeCopy]). The blurred copy includes the wallpaper, which is otherwise
 * drawn by the system behind the transparent launcher window.
 *
 * Only alpha animates. Nothing that is recorded reads the progress, so while an overlay
 * opens the recorded content stays the same and the platform reuses the blurred image: the
 * blur runs again only when the home content itself changes. The copy is blurred at a
 * fraction of the screen resolution ([homeBlurDownscale]) and scaled back up, which looks the
 * same for a blur this wide and costs a fraction of the fill rate and memory.
 */

/** Progress of the home blur (0 = sharp, 1 = fully blurred) and whether any blur is shown. */
class HomeBlur(private val progress: State<Float>) {
    /** Changes only when the blur appears or disappears, not on every frame of the fade. */
    val shown: Boolean by derivedStateOf { progress.value > 0f }

    /** The fade, 0..1; read it only in layer blocks, where it never re-records content. */
    val alpha: Float get() = progress.value.coerceIn(0f, 1f)
}

/** Records the foreground; fades it only when no opaque wallpaper can cover the sharp copy. */
fun Modifier.recordHomeContent(layer: GraphicsLayer, blur: HomeBlur, hasWallpaper: Boolean): Modifier = this
    .graphicsLayer {
        alpha = if (hasWallpaper) 1f else 1f - blur.alpha
        // Fading each draw call avoids an extra full-screen offscreen pass.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    .drawWithContent {
        if (!blur.shown) {
            drawContent()
        } else {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
    }

/**
 * How many times smaller than the screen the blurred copy is rendered for a blur of
 * [radiusPx] screen pixels: as small as possible while the blur, measured in pixels of the
 * small copy, stays wide enough ([MIN_SCALED_RADIUS_PX]) to hide the upscaling.
 */
fun homeBlurDownscale(radiusPx: Float): Int =
    (radiusPx / MIN_SCALED_RADIUS_PX).toInt().coerceIn(1, MAX_BLUR_DOWNSCALE)

/** The blur radius in pixels of the downscaled copy never gets narrower than this. */
internal const val MIN_SCALED_RADIUS_PX: Float = 6f

/** A quarter of the screen size: 1/16 of the pixels to blur. */
internal const val MAX_BLUR_DOWNSCALE: Int = 4

/** Blurs [wallpaper] and the recorded foreground together, then fades in the complete backdrop. */
@Composable
fun BlurredHomeCopy(
    layer: GraphicsLayer,
    wallpaper: ImageBitmap?,
    blur: HomeBlur,
    radius: Dp,
    modifier: Modifier = Modifier,
) {
    val radiusPx = with(LocalDensity.current) { radius.toPx() }
    val downscale = homeBlurDownscale(radiusPx)
    // One instance: an unchanged effect lets the GPU reuse the blurred result between frames.
    val effect = remember(radiusPx, downscale) {
        val scaled = radiusPx / downscale
        BlurEffect(scaled, scaled, TileMode.Clamp)
    }
    Spacer(
        modifier
            // The node is 1/downscale of the screen; its layer scales it back up from the corner.
            .layout { measurable, constraints ->
                val width = ceil(constraints.maxWidth / downscale.toFloat()).toInt()
                val height = ceil(constraints.maxHeight / downscale.toFloat()).toInt()
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                val p = blur.alpha
                alpha = p
                scaleX = downscale.toFloat()
                scaleY = downscale.toFloat()
                transformOrigin = TransformOrigin(0f, 0f)
                // Without the effect a hidden copy costs nothing: an invisible node isn't drawn.
                renderEffect = if (p > 0f) effect else null
                clip = p > 0f
            }
            .drawBehind {
                if (!blur.shown) return@drawBehind
                val k = 1f / downscale
                scale(k, k, pivot = Offset.Zero) {
                    // The preview is center-cropped to the full display at 1/3 scale. Keep that
                    // mapping when the keyboard resizes the window: crop, never squash the image.
                    if (wallpaper != null) {
                        drawImage(
                            wallpaper,
                            dstSize = IntSize(
                                wallpaper.width * WallpaperBlur.PREVIEW_DOWNSCALE,
                                wallpaper.height * WallpaperBlur.PREVIEW_DOWNSCALE,
                            ),
                        )
                    }
                    drawLayer(layer)
                }
            },
    )
}
