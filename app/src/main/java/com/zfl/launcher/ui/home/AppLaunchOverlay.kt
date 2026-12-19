package com.zfl.launcher.ui.home

import android.view.RoundedCorner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.zfl.launcher.settings.LocalSettingsState
import com.zfl.launcher.ui.shape.iconOutline
import com.zfl.launcher.ui.theme.Tokens
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Purpose: the white "app card" open/return animation (Settings → open/close animation).
 * Invocation: HomeScreen's last child, above HomeOverlays. Started by MainActivity.launchFromIcon.
 * Sequence:
 *  1. Tap: the tapped icon hides; the icon itself presses (0.84, 225 ms), then grows to fill the
 *     screen (225 ms), both on the tuned open ease. From halfway (LaunchTuning.colorStart) the
 *     growing icon turns into the app's splash colour, solid by LaunchTuning.colorEnd. Sibling
 *     icons fly outward. Every number here is a slider in Settings → Animation tuning.
 *  2. Full card: the app is launched with a clip-reveal from the full-screen card and the icon
 *     splash style, so the app's splash appears over the card. The card STAYS full while Home is
 *     paused/stopped (removing it at dispatch flashed Home before the app drew).
 *  3. Return: the card stays full until Home is resumed, focused and laid out (35 ms minimum,
 *     48 ms stable), then shrinks into the icon while siblings fly back in by ring, on ONE
 *     clock: the card closes over LaunchTuning.closeMs (512 ms) on its eased close curve.
 *     Without the original icon visible at full size, the card is omitted and all icons fly in.
 * Contract: generation-checked; a new tap, pause before dispatch, rotation or disposal never
 * dispatches an old tap. If Home is not paused within 3 s of dispatch the card is released.
 * Verification: host sequence/readiness tests; Android build + on-device look still required.
 * Visual: appCard — the tapped icon grows (one uniform scale, cropped on the long axis, never
 * stretched) and changes into the app's splash colour (white if unknown) past halfway; its corners
 * are never sharp: they ease from the icon's rounding to the phone screen's own corner radius and
 * back on close. The app's splash then appears on that colour. Closing is the reverse: the card
 * starts as the app's background colour, fully opaque, and turns back into the icon.
 */
@Composable
internal fun AppLaunchOverlay() {
    val settings = LocalSettingsState.current
    // Settings → Animation tuning: every timing, curve and look value of this motion.
    val tune = settings.launchTuning
    SideEffect { LaunchMotion.tuning = tune }
    val host = LocalAppLaunchTransitions.current ?: return
    val stage = host.stage
    val request = host.request
    // Card geometry: scale = lerp(press, full screen, growth); position follows growth.
    val press = remember(stage.generation) { Animatable(1f) }
    val growth = remember(stage.generation) { Animatable(if (stage.phase == AppLaunchPhase.Opening) 0f else 1f) }
    var target by remember(stage.generation) { mutableStateOf<Rect?>(null) }
    // Return progress written by the shared grid clock (1 = full screen, 0 = on the icon).
    var returnRemaining by remember(stage.generation) { mutableFloatStateOf(1f) }
    LaunchedEffect(stage, settings.openCloseAnimation, settings.resumeAnimation) {
        if (request == null) return@LaunchedEffect
        when (stage.phase) {
            AppLaunchPhase.Opening -> {
                // Turning motion off still dispatches a tap that has already been accepted.
                if (!settings.openCloseAnimation) {
                    host.dispatch(stage.generation)
                    return@LaunchedEffect
                }
                coroutineScope {
                    val siblings = launch { host.runGrid(outward = true) }
                    press.animateTo(tune.pressScale, tween(tune.pressMs.toInt(), easing = tune.openEasing))
                    growth.animateTo(1f, tween(tune.growMs.toInt(), easing = tune.openEasing))
                    withFrameNanos { } // Present the full card before the app is started over it.
                    host.dispatch(stage.generation)
                    siblings.cancel()
                }
            }
            AppLaunchPhase.Dispatched -> {
                // Home normally pauses within a few hundred ms. A launch that never takes over
                // must not leave a white screen on top of Home.
                delay(Tokens.AppLaunchDepartWaitMs)
                host.finish(stage.generation)
            }
            AppLaunchPhase.Returning -> {
                if (!settings.resumeAnimation) {
                    host.finish(stage.generation)
                    return@LaunchedEffect
                }
                val began = withFrameNanos { it / 1_000_000 }
                val readiness = AppEntryReadiness(began, Tokens.AppLaunchSettleMs, Tokens.AppLaunchReturnDelayMs, Tokens.AppLaunchVisualWaitMs)
                var decision = AppEntryDecision.Wait
                while (decision == AppEntryDecision.Wait) {
                    val now = withFrameNanos { it / 1_000_000 }
                    val root = host.rootBounds.current()
                    decision = readiness.observe(now, host.focused && root.width > 0f, root.width, root.height)
                }
                val landing = if (decision == AppEntryDecision.Ready) host.returnBounds() else null
                if (decision == AppEntryDecision.Ready) {
                    target = landing
                    press.snapTo(1f)
                    host.markReturnPlayed(hasLanding = landing != null)
                    val ring = request.source.ring
                    // The grid owns both return paths; only a full-size destination adds the card.
                    host.runGrid(outward = false, minLength = { maxRing ->
                        if (landing != null) LaunchMotion.cardCloseEnd(ring, maxRing) else 0
                    }) { elapsed, maxRing ->
                        if (landing != null) returnRemaining = LaunchMotion.cardReturnRemaining(ring, maxRing, elapsed)
                    }
                }
                host.finish(stage.generation)
            }
            else -> Unit
        }
    }
    val view = LocalView.current
    // One Path refilled every frame (no per-frame allocation).
    val outlinePath = remember { Path() }
    Canvas(Modifier.fillMaxSize().then(host.rootBounds.modifier).graphicsLayer()) {
        // Drawn through Opening, Dispatched, Away and Returning: Home never shows between the
        // full card and the app, and the card is still full when Home comes back.
        val pending = request ?: return@Canvas
        if (stage.phase == AppLaunchPhase.Idle) return@Canvas
        if (host.returningWithoutCard) return@Canvas
        val root = host.rootBounds.current()
        val icon = (target ?: pending.bounds).translate(-root.topLeft)
        if (icon.width <= 0f || icon.height <= 0f) return@Canvas
        val fullX = size.width / icon.width
        val fullY = size.height / icon.height
        val g = (if (target != null) returnRemaining else growth.value).coerceIn(0f, 1f)
        val scaleX = press.value + (fullX - press.value) * g
        val scaleY = press.value + (fullY - press.value) * g
        val width = icon.width * scaleX
        val height = icon.height * scaleY
        val centerX = icon.center.x + (size.width / 2f - icon.center.x) * g
        val centerY = icon.center.y + (size.height / 2f - icon.center.y) * g
        // The card IS the icon: one uniform scale that covers the card (cropped on the long axis,
        // never stretched). From LaunchTuning.colorStart it changes into the splash colour while it keeps
        // growing; no separate colour card grows behind it. Close is the reverse: it starts as the
        // closing app's background colour (fully opaque, nothing fades in) and turns into the icon
        // between its own points (closeColorFull..closeColorGone), late enough that it is never the
        // icon colour while the card is still much bigger than the icon.
        val fade = if (target != null) LaunchMotion.cardColorFade(g, tune.closeColorGone, tune.closeColorFull)
            else LaunchMotion.cardColorFade(g, tune.colorStart, tune.colorEnd)
        // Corners are never sharp: they ease from the icon's rounding to the phone screen's corner
        // radius (Display rounded corner, else Tokens.AppCardScreenCorner), never sharper than the
        // enlarged icon's own corner so its masked corners never show Home.
        val short = minOf(width, height)
        val screenCorner = if (tune.screenCornerDp >= 0.5f) tune.screenCornerDp.dp.toPx()
            else view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius
                ?.toFloat()?.takeIf { it > 0f } ?: Tokens.AppCardScreenCorner.toPx()
        val cornerPx = LaunchMotion.cardCornerPx(
            growth = g,
            startPx = minOf(icon.width, icon.height) * press.value * pending.source.corner,
            endPx = screenCorner,
            minimumPx = LaunchMotion.cardCornerRatio(width, height, pending.source.corner) * short,
        )
        val outline = iconOutline(width, height, (cornerPx / short).coerceAtMost(0.5f), outlinePath)
        val cover = maxOf(scaleX, scaleY)
        val artW = icon.width * cover
        val artH = icon.height * cover
        translate(centerX - width / 2f, centerY - height / 2f) {
            clipPath(outline) {
                if (tune.splashIconFit) {
                    // Animation tuning "Icon at splash size": the card is the icon's own background
                    // colour turning into the splash colour (colorStart..colorEnd; close runs it in
                    // reverse), with the icon on top at its own size, capped at the splash
                    // icon size, so artwork such as "77" is never blown up.
                    val base = pending.iconColor ?: pending.color
                    drawRect(lerp(base, pending.color, fade), size = Size(width, height))
                    val fit = minOf(cover, tune.splashIconDp.dp.toPx() / maxOf(icon.width, icon.height))
                    val fitW = icon.width * fit
                    val fitH = icon.height * fit
                    drawImage(
                        pending.image,
                        dstOffset = IntOffset(((width - fitW) / 2f).roundToInt(), ((height - fitH) / 2f).roundToInt()),
                        dstSize = IntSize(fitW.roundToInt().coerceAtLeast(1), fitH.roundToInt().coerceAtLeast(1)),
                    )
                } else {
                    if (fade < 1f) {
                        drawImage(
                            pending.image,
                            dstOffset = IntOffset(((width - artW) / 2f).roundToInt(), ((height - artH) / 2f).roundToInt()),
                            dstSize = IntSize(artW.roundToInt().coerceAtLeast(1), artH.roundToInt().coerceAtLeast(1)),
                        )
                    }
                    if (fade > 0f) drawRect(pending.color.copy(alpha = pending.color.alpha * fade), size = Size(width, height))
                }
            }
        }
    }
}
