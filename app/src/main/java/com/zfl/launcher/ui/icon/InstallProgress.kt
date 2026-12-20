package com.zfl.launcher.ui.icon

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import com.zfl.launcher.R
import com.zfl.launcher.data.AppInstall
import com.zfl.launcher.data.InstallEntry
import com.zfl.launcher.data.InstallPhase
import com.zfl.launcher.settings.LocalSettingsState
import com.zfl.launcher.ui.theme.Motion
import com.zfl.launcher.ui.theme.Tokens
import kotlin.math.roundToInt

/**
 * Installs in progress by [AppInstall.key]. Each icon reads only its own entry through derived
 * state, and the progress only in the draw phase: a progress step redraws one icon.
 */
@Stable
class InstallSource(val sessions: State<Map<String, AppInstall>>)

val LocalInstalls = staticCompositionLocalOf<InstallSource?> { null }

/** The phase of the install of [key] ([AppInstall.key]); recomposes only when the phase changes. */
@Composable
fun rememberInstallPhase(key: String): InstallPhase? {
    val source = LocalInstalls.current ?: return null
    val phase by remember(source, key) { derivedStateOf { source.sessions.value[key]?.phase } }
    return phase
}

/** What an installing app says instead of its name, or `null` for its name. */
@Composable
fun installLabel(phase: InstallPhase?): String? = when (phase) {
    InstallPhase.Waiting -> stringResource(R.string.install_waiting)
    InstallPhase.Loading -> stringResource(R.string.install_loading)
    InstallPhase.Installing -> stringResource(R.string.install_installing)
    InstallPhase.Done, null -> null
}

/** Progress and reveal of one icon, read while drawing. */
@Stable
class InstallOverlay internal constructor(private val install: State<AppInstall?>, private val reveal: State<Float>) {
    val progress: Float get() = install.value?.let { if (it.finished) 1f else it.progress } ?: 1f
    /** 0 while installing; grows to 1 as the installed icon clears from the middle outwards. */
    val revealed: Float get() = reveal.value
}

/** The overlay for the app of [key] while it is being installed or has just been, else `null`. */
@Composable
fun rememberInstallOverlay(key: String): InstallOverlay? {
    val source = LocalInstalls.current ?: return null
    val phase = rememberInstallPhase(key) ?: return null
    val install = remember(source, key) { derivedStateOf { source.sessions.value[key] } }
    val reveal = remember(key) { Animatable(0f) }
    LaunchedEffect(phase == InstallPhase.Done) {
        if (phase == InstallPhase.Done) reveal.animateTo(1f, tween(Motion.INSTALL_REVEAL_MS, easing = Motion.IosEasing))
        else reveal.snapTo(0f)
    }
    return remember(install, reveal) { InstallOverlay(install, reveal.asState()) }
}

/**
 * Draws [image] the way iOS draws an app being installed: darkened, with a clear ring in the
 * middle and a clear pie that fills clockwise from 12 o'clock. Once installed, the clear
 * circle grows past the corners.
 */
fun DrawScope.drawInstalling(image: ImageBitmap, dst: IntSize, overlay: InstallOverlay) {
    val side = size.minDimension
    val pie = side * Tokens.InstallPieRatio
    val ringInner = pie + side * Tokens.InstallRingGapRatio
    val ringOuter = ringInner + side * Tokens.InstallRingWidthRatio
    val revealed = overlay.revealed
    drawImage(image, dstSize = dst, colorFilter = InstallDimFilter)
    if (revealed > 0f) {
        val radius = lerp(ringOuter, side * Tokens.InstallRevealRatio, revealed)
        clipPath(Path().apply { addOval(Rect(center, radius)) }) { drawImage(image, dstSize = dst) }
        return
    }
    val ring = Path().apply {
        fillType = PathFillType.EvenOdd
        addOval(Rect(center, ringOuter))
        addOval(Rect(center, ringInner))
    }
    clipPath(ring) { drawImage(image, dstSize = dst) }
    val sweep = 360f * overlay.progress.coerceIn(0f, 1f)
    if (sweep <= 0f) return
    val sector = Path().apply {
        moveTo(center.x, center.y)
        arcTo(Rect(center, pie), -90f, sweep, forceMoveTo = false)
        close()
    }
    clipPath(sector) { drawImage(image, dstSize = dst) }
}

private val InstallDimFilter = ColorFilter.tint(Tokens.InstallDim, BlendMode.SrcAtop)

/**
 * Icon of an app that is not installed yet ([InstallEntry]): the store's icon in the current
 * icon style, or a blank plate, with the install progress over it.
 */
@Composable
fun InstallIconImage(entry: InstallEntry, modifier: Modifier = Modifier, size: Dp = LocalSettingsState.current.iconSize) {
    val loader = LocalIconLoader.current
    val resources = LocalContext.current.resources
    val sizePx = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    val source = LocalInstalls.current
    // Changes when a session starts or the store sets its icon or name, not with its progress.
    val badging by remember(source, entry.installKey) {
        derivedStateOf { source?.sessions?.value?.get(entry.installKey)?.let { InstallBadging(it.sessionId, it.iconVersion, it.icon, it.label) } }
    }
    val shortcutId = "install-${badging?.sessionId ?: -1}"
    val iconVersion = badging?.iconVersion ?: 0
    // Null until the icon style is known; changes with it, like an app's own icon.
    val cacheKey = loader.shortcutCacheKey(entry.id, shortcutId, iconVersion, sizePx)
    var image by remember(entry.id) { mutableStateOf(loader.cachedShortcut(entry.id, shortcutId, iconVersion, sizePx)) }
    if (cacheKey != null) {
        LaunchedEffect(cacheKey) {
            val bitmap = badging?.icon
            image = loader.loadShortcut(entry.id, shortcutId, iconVersion, sizePx) {
                bitmap?.let { BitmapDrawable(resources, it) } ?: ColorDrawable(Tokens.InstallPlaceholder.toArgb())
            } ?: return@LaunchedEffect
        }
    }
    val overlay = rememberInstallOverlay(entry.installKey)
    val name = badging?.label ?: entry.packageName
    Spacer(
        modifier
            .size(size)
            .semantics {
                contentDescription = name
                role = Role.Image
            }
            .drawBehind {
                val bitmap = image ?: return@drawBehind
                val dst = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt())
                if (overlay != null) drawInstalling(bitmap, dst, overlay) else drawImage(bitmap, dstSize = dst)
            },
    )
}

/** What an install placeholder shows besides its progress. */
private data class InstallBadging(val sessionId: Int, val iconVersion: Int, val icon: Bitmap?, val label: String?)
