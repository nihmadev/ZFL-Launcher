package com.zfl.launcher.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.zfl.launcher.ui.theme.Tokens
import com.zfl.launcher.data.AppEntry
import com.zfl.launcher.data.AppInfo
import com.zfl.launcher.data.HomeEntry
import com.zfl.launcher.settings.LocalSettingsState
import com.zfl.launcher.ui.icon.LocalIconLoader
import com.zfl.launcher.ui.library.WindowBounds
import kotlin.math.abs
import kotlinx.coroutines.awaitCancellation

internal val LocalAppLaunchTransitions = staticCompositionLocalOf<AppLaunchTransitions?> { null }

/** Ring of the home-grid cell an icon sits in (LaunchGridCell); null outside the grid (dock). */
internal val LocalLaunchRing = staticCompositionLocalOf<Int?> { null }

internal class AppLaunchSource(val bounds: WindowBounds) {
    var app: AppInfo? = null
    var enabled: Boolean = false
    var corner: Float = 0f
    var artwork: () -> ImageBitmap? = { null }
    /** The app's own splash background (see SplashColors); null until resolved or if unknown. */
    var splash: Color? = null
    /** Home-grid ring of this icon; null for the dock. Used by the per-ring close (Animation tuning). */
    var ring: Int? = null
}

internal data class AppLaunchRequest(
    val source: AppLaunchSource,
    val bounds: Rect,
    val image: ImageBitmap,
    val restingBounds: Rect,
    val launch: () -> Boolean,
    /** Card fill: the app's splash background, else Tokens.AppCardColor. */
    val color: Color,
    /** The icon's own background colour (see iconBackgroundColor); null if it cannot be read. */
    val iconColor: Color? = null,
)

/**
 * Average colour of the icon's own background: opaque pixels on a square ring 12% in from each
 * edge, inside any mask's rounded corners. Used by Animation tuning "Icon at splash size" as the
 * card colour before it turns into the splash colour. Null for a hardware bitmap (pixels cannot
 * be read) or when the ring has no opaque pixel. About 130 pixel reads, once per tap.
 */
internal fun iconBackgroundColor(image: ImageBitmap): Color? {
    val bitmap = image.asAndroidBitmap()
    if (bitmap.config == android.graphics.Bitmap.Config.HARDWARE) return null
    val w = bitmap.width
    val h = bitmap.height
    if (w < 4 || h < 4) return null
    val l = (w * 0.12f).toInt()
    val t = (h * 0.12f).toInt()
    val r = w - 1 - l
    val b = h - 1 - t
    var red = 0L
    var green = 0L
    var blue = 0L
    var n = 0
    fun add(x: Int, y: Int) {
        val p = bitmap.getPixel(x, y)
        if ((p ushr 24) >= 200) {
            red += (p shr 16) and 0xFF
            green += (p shr 8) and 0xFF
            blue += p and 0xFF
            n++
        }
    }
    val steps = 32
    for (i in 0..steps) {
        val x = l + (r - l) * i / steps
        val y = t + (b - t) * i / steps
        add(x, t); add(x, b); add(l, y); add(r, y)
    }
    if (n == 0) return null
    return Color(red = (red / n).toInt(), green = (green / n).toInt(), blue = (blue / n).toInt())
}

/**
 * Purpose: connect existing Compose icons to one launcher-owned card, without View snapshots.
 * Invocation: MainActivity.launch and lifecycle; HomeIcon registers geometry and cached artwork.
 * Contract: Activity-owned/main-thread only. Identity includes profile and exact tapped bounds.
 * New taps replace pending animation; a generation gate dispatches the latest request once.
 * Search/library/widget sources use the ordinary launch route. No decode, I/O or frame suppression.
 * Verification: state logic has host tests; Android rendering and performance acceptance pending.
 * Visual: the styled icon grows in a ZFL-colored card; Home remains drawn below it at all times.
 */
internal class AppLaunchTransitions {
    val sources: MutableSet<AppLaunchSource> = linkedSetOf()
    val rootBounds: WindowBounds = WindowBounds()
    private val sequence = AppLaunchSequence()
    var stage: AppLaunchStage by mutableStateOf(sequence.stage)
        private set
    var request: AppLaunchRequest? by mutableStateOf(null)
        private set

    /** Home window focus, from MainActivity.onWindowFocusChanged; the return waits for it. */
    var focused: Boolean by mutableStateOf(false)
    var returnFrameCommitted: Boolean by mutableStateOf(false)
    /** True once the current return actually played (ZFL's own resume zoom stays off then). */
    var returnPlayed: Boolean = false
        private set
    /** Grid-only return: release the card and its hidden source while every visible icon enters. */
    var returningWithoutCard: Boolean by mutableStateOf(false)
        private set

    /** Home-page grids that take part in the sibling fly-out / fly-in. */
    val scenes: MutableSet<LaunchGridScene> = linkedSetOf()
    var activeScene: LaunchGridScene? by mutableStateOf(null)
        private set
    private var gridMode by mutableStateOf(GridMotion.None)
    private var gridElapsed by mutableFloatStateOf(0f)
    private var gridDuration = 0

    /**
     * Purpose: one linear clock for the sibling icons, dock and (on return) the app card.
     * Invocation: AppLaunchOverlay, in parallel with the card (outward on open, inward on return).
     * Contract: picks the visible home grid; none visible = no sibling motion. Cancellation
     * (new tap, pause, rotation) always restores every cell. Reads happen in draw only.
     */
    suspend fun runGrid(
        outward: Boolean,
        minLength: (maxRing: Int) -> Int = { 0 },
        onFrame: (elapsed: Float, maxRing: Int) -> Unit = { _, _ -> },
    ) {
        val root = rootBounds.current()
        val scene = scenes.firstOrNull { val b = it.bounds.current(); b.width > 0f && root.contains(b.center) }
        if (scene == null && outward) return
        val maxRing = scene?.maxRing ?: 0
        gridDuration = LaunchMotion.sceneDuration(maxRing)
        // Inward, the clock also runs until the app card has closed (its own tuned length).
        val length = if (outward) LaunchMotion.OPEN_MS else maxOf(gridDuration, minLength(maxRing))
        gridElapsed = 0f
        activeScene = scene
        if (scene != null) gridMode = if (outward) GridMotion.Out else GridMotion.In
        try {
            animate(0f, length.toFloat(), animationSpec = tween(length, easing = LinearEasing)) { value, _ ->
                gridElapsed = value
                onFrame(value, maxRing)
            }
            // The two sequential card tweens can finish later than the grid. Keep the final
            // transform until the overlay dispatches or cancels this launch.
            if (outward) awaitCancellation()
        } finally {
            gridMode = GridMotion.None
            activeScene = null
        }
    }

    private fun gridTime(): Float = when (gridMode) {
        GridMotion.Out -> gridDuration * (1f - LaunchMotion.clamp(gridElapsed / LaunchMotion.OPEN_MS))
        else -> gridElapsed
    }

    /** Scale about the grid anchor; every supported ring has a nonzero flight distance. */
    fun cellScale(ring: Int): Float {
        if (gridMode == GridMotion.None) return 1f
        val remaining = if (gridMode == GridMotion.Out && gridElapsed == 0f) 0f else LaunchMotion.remaining(ring, gridTime())
        return LaunchMotion.cellScale(ring, remaining)
    }

    /** Inward, a ring is not drawn until its delay has passed. */
    fun cellAlpha(ring: Int): Float =
        if (gridMode == GridMotion.In && gridElapsed < LaunchMotion.delay(ring)) 0f else 1f

    /** Dock/page-pill drop: travel from its top to the bottom edge, on the grid clock (open runs it reversed). */
    fun stripOffset(groupTop: Float): Float {
        if (gridMode == GridMotion.None) return 0f
        val travel = (rootBounds.current().bottom - groupTop).coerceAtLeast(0f)
        return travel * LaunchMotion.stripRemaining(gridTime(), gridDuration)
    }

    fun start(app: AppInfo, bounds: Rect, launch: () -> Boolean): Boolean {
        val source = sources.firstOrNull {
            it.enabled && it.app?.key == app.key && sameBounds(it.bounds.current(), bounds)
        } ?: return false
        if (!visible(bounds)) return false
        val image = source.artwork() ?: return false
        // A quick second tap can hit a cell still enlarged by the previous return.
        // Animate from the visible bounds, but validate the next landing at layout size.
        val restingBounds = if (gridMode == GridMotion.In) source.bounds.unscaledBounds(bounds) else bounds
        sequence.begin()
        returnPlayed = false
        returningWithoutCard = false
        request = AppLaunchRequest(source, bounds, image, restingBounds, launch, source.splash ?: Tokens.AppCardColor, iconBackgroundColor(image))
        publish()
        return true
    }

    fun dispatch(token: Long) {
        val pending = request ?: return
        if (!sequence.dispatch(token)) return
        returnFrameCommitted = false
        // Publish before the platform launch: onPause must observe a dispatched request.
        publish()
        if (!pending.launch()) finish(token)
    }

    fun pause() { sequence.pause(); publish() }
    fun enterOverview() { sequence.enterOverview(); publish() }
    fun resume(): Boolean = sequence.resume().also { publish() }
    fun finish(token: Long) { sequence.finish(token); publish() }
    fun reset() { sequence.reset(); publish() }

    /**
     * Purpose: claim the shared-grid return even when there is no full-size card destination.
     * Invocation: AppLaunchOverlay after the existing focus/layout readiness gate.
     * Contract: suppress HomeScreen's separate resume zoom; grid-only mode also releases the
     * original source and full-screen card. A new accepted launch clears this mode.
     * Verification: return branch/source/draw checks plus the host regression probe.
     * Visual: a missing, folder-preview or clipped icon yields the all-icons fly-in alone.
     */
    fun markReturnPlayed(hasLanding: Boolean) {
        returningWithoutCard = !hasLanding
        returnPlayed = true
    }

    fun dispose() { reset(); sources.clear(); scenes.clear() }

    fun returnBounds(): Rect? {
        val pending = request ?: return null
        val source = pending.source
        if (source !in sources || !source.enabled) return null
        return fullSizeAppReturnBounds(source.bounds.current(), pending.restingBounds, rootBounds.current())
    }

    private fun publish() {
        stage = sequence.stage
        if (stage.phase == AppLaunchPhase.Idle) request = null
    }

    private fun visible(bounds: Rect): Boolean {
        val root = rootBounds.current()
        return bounds.width > 0f && bounds.height > 0f && root.width > 0f && root.height > 0f &&
            bounds.left >= root.left && bounds.top >= root.top &&
            bounds.right <= root.right && bounds.bottom <= root.bottom
    }

    private fun sameBounds(a: Rect, b: Rect): Boolean =
        abs(a.left - b.left) < 1f && abs(a.top - b.top) < 1f &&
            abs(a.right - b.right) < 1f && abs(a.bottom - b.bottom) < 1f
}

/**
 * Purpose: accept only the complete original icon as an app-card return destination.
 * Invocation: AppLaunchTransitions.returnBounds after exact-source registration/enabled checks.
 * Contract: boundsInWindow can clip a partly hidden icon to the window; both containment and the
 * original artwork dimensions must match (the existing sub-pixel geometry tolerance is 1 px).
 * Position may change while the app is away; no folder thumbnail or off-page substitute qualifies.
 * Verification: AppLaunchReturnTargetTest covers clipping, scale, relocation and empty geometry.
 * Visual: absent full-size artwork selects the grid-only entrance, without a shrinking card.
 */
internal fun fullSizeAppReturnBounds(bounds: Rect, original: Rect, root: Rect): Rect? = bounds.takeIf {
    it.width > 0f && it.height > 0f && root.width > 0f && root.height > 0f &&
        it.left >= root.left && it.top >= root.top && it.right <= root.right && it.bottom <= root.bottom &&
        abs(it.width - original.width) < 1f && abs(it.height - original.height) < 1f
}

/**
 * Purpose: register an existing icon; add no layout, nested composition or bitmap capture.
 * Invocation: HomeIcon for workspace/dock/folder, including its existing hidden/edit-mode state.
 * Contract: composition disposal removes this exact source. Cache reads use the area's icon size;
 * missing artwork leaves launch to MainActivity's original route. Previews have no host.
 * Verification: source/parse checks; device interaction pending. Visual: registration draws nothing.
 */
@Composable
internal fun RegisterAppLaunchSource(entry: HomeEntry, slot: IconSlot, bounds: WindowBounds, enabled: Boolean): Boolean {
    val host = LocalAppLaunchTransitions.current ?: return false
    val loader = LocalIconLoader.current
    val app = (entry as? AppEntry)?.app
    val sizePx = with(LocalDensity.current) { slot.iconSize.roundToPx() }.coerceAtLeast(1)
    val corner = LocalSettingsState.current.iconCorner
    val ring = LocalLaunchRing.current
    val source = remember(host, entry.id, bounds) { AppLaunchSource(bounds) }
    SideEffect {
        source.app = app
        source.enabled = enabled && app != null
        source.corner = corner
        source.ring = ring
        source.artwork = { app?.let { loader.cached(it, sizePx) } }
    }
    // Resolve off the main thread while the icon is on screen, so a tap never waits for it.
    val context = LocalContext.current
    // Any resource qualifier (night mode, size, density, locale) can change the colour.
    val configKey = LocalConfiguration.current.hashCode()
    LaunchedEffect(source, app?.key, app?.iconVersion, configKey) {
        source.splash = app?.let { SplashColors.resolve(context.applicationContext, it, configKey) }
    }
    DisposableEffect(host, source) {
        host.sources.add(source)
        onDispose { host.sources.remove(source) }
    }
    // Hide only the artwork the card stands in for; grid-only return includes every icon.
    return host.request?.source === source && !host.returningWithoutCard
}

internal enum class GridMotion { None, Out, In }

/** A home-page grid: its window bounds and the outermost occupied icon ring. */
internal class LaunchGridScene(val bounds: WindowBounds) {
    var maxRing: Int = 0
}

/**
 * Purpose: move one home-grid icon with the sibling clock, scaled about the grid anchor.
 * Invocation: IconGrid for single-cell entries on home pages only (not folders or previews).
 * Contract: draw-phase transform only; no layout change, bitmap or extra View. [pivot] is the
 * anchor (grid center column, reference center row) in this cell's own size fractions.
 * Visual: icons burst outward behind the growing card, then fly back in ring by ring.
 */
@Composable
internal fun LaunchGridCell(
    host: AppLaunchTransitions,
    scene: LaunchGridScene,
    ring: Int,
    pivot: TransformOrigin,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            if (host.activeScene !== scene) return@graphicsLayer
            val scale = host.cellScale(ring)
            scaleX = scale
            scaleY = scale
            alpha = host.cellAlpha(ring)
            transformOrigin = pivot
        },
        contentAlignment = Alignment.TopCenter,
    ) { CompositionLocalProvider(LocalLaunchRing provides ring) { content() } }
}
