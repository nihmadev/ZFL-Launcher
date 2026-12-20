package com.zfl.launcher.ui.home

import com.zfl.launcher.ui.icon.InstallIconImage
import com.zfl.launcher.data.InstallEntry
import com.zfl.launcher.ui.shape.shapeBorder
import com.zfl.launcher.ui.widgets.PageWidgetBody
import com.zfl.launcher.data.PageWidgetEntry
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import com.zfl.launcher.data.GridSpec
import androidx.compose.ui.unit.Dp
import com.zfl.launcher.settings.SwipeSensitivity
import com.zfl.launcher.settings.LocalSettingsState
import com.zfl.launcher.settings.HomeBehavior
import com.zfl.launcher.settings.HomeAction
import com.zfl.launcher.settings.HomeBinding
import androidx.compose.ui.platform.LocalWindowInfo
import com.zfl.launcher.ui.shape.IconShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.zfl.launcher.R
import com.zfl.launcher.data.AppEntry
import com.zfl.launcher.data.FolderEntry
import com.zfl.launcher.data.HomeEntry
import androidx.compose.ui.unit.DpSize
import com.zfl.launcher.data.PlaceholderEntry
import com.zfl.launcher.data.itemAtCell
import com.zfl.launcher.data.packCells
import com.zfl.launcher.data.span
import com.zfl.launcher.ui.glass.GlassProfile
import com.zfl.launcher.ui.glass.glass
import com.zfl.launcher.ui.icon.AppIconImage
import com.zfl.launcher.ui.library.WindowBounds
import com.zfl.launcher.ui.shape.ContinuousRoundedShape
import com.zfl.launcher.ui.theme.Tokens
import kotlin.math.roundToInt
import com.zfl.launcher.ui.theme.launcherHaptics
import com.zfl.launcher.ui.theme.Haptics
import com.zfl.launcher.ui.theme.Motion

private val PromptGlassShape = ContinuousRoundedShape(20.dp)
private val PillGlassShape = ContinuousRoundedShape(Tokens.PillHeight / 2)

/** One home screen page; long-press on empty space enters edit mode, a tap leaves it. */
@Composable
internal fun PageContent(
    page: Int,
    entries: List<HomeEntry>,
    grid: GridSpec,
    metrics: AreaMetrics,
    cells: Map<String, Int>,
    isCurrent: () -> Boolean,
    activeDrag: Boolean,
    editMode: Boolean,
    drag: DragController,
    liftedId: String?,
    callbacks: HomeIconCallbacks,
    widgetCallbacks: WidgetCallbacks,
    showGlassPrompt: Boolean,
    onGlassPrompt: () -> Unit,
    dismissGlassPrompt: () -> Unit,
    /** Enters edit mode; false when the layout is locked. */
    onEnterEdit: () -> Boolean,
    onExitEdit: () -> Unit,
    behavior: HomeBehavior,
    gesturesEnabled: Boolean,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = launcherHaptics()
    val pageBounds = remember { WindowBounds() }
    val geometryRef = remember { arrayOfNulls<() -> GridGeometry>(1) }
    val settings = LocalSettingsState.current
    val currentAction by rememberUpdatedState(onAction)
    val currentBehavior by rememberUpdatedState(behavior)
    val window = LocalWindowInfo.current
    val enabled = gesturesEnabled && !editMode && window.isWindowFocused
    val currentEnabled by rememberUpdatedState(enabled)
    val spans = remember(entries) { entries.map { it.span } }
    val packedCells = remember(spans, grid, entries, cells) {
        packCells(spans, grid, entries.map { cells[it.id] })
    }
    val currentSpans by rememberUpdatedState(spans)
    val currentPacked by rememberUpdatedState(packedCells)
    // Icons handle their own gestures; the page only reacts to touches on empty space.
    fun isOnIcon(local: Offset): Boolean {
        val gridGeometry = geometryRef[0]?.invoke() ?: return false
        val p = pageBounds.position() + local
        val inside = p.x >= gridGeometry.origin.x && p.y >= gridGeometry.origin.y &&
            p.x < gridGeometry.origin.x + gridGeometry.cellWidth * gridGeometry.columns &&
            p.y < gridGeometry.origin.y + gridGeometry.cellHeight * gridGeometry.rows
        if (!inside) return false
        return itemAtCell(currentSpans, currentPacked, gridGeometry.cellAt(p), gridGeometry.grid) != null
    }

    Box(
        modifier
            .fillMaxSize()
            .then(pageBounds.modifier)
            .pointerInput(editMode, enabled, behavior.emptyDoubleTap) {
                detectTapGestures(
                    onDoubleTap = if (enabled && behavior.emptyDoubleTap != HomeAction.None) ({ p ->
                        if (!isOnIcon(p) && currentEnabled && !drag.isDragging) currentAction(currentBehavior.emptyDoubleTap)
                    }) else null,
                    onLongPress = {
                        if (!editMode && !isOnIcon(it) && onEnterEdit()) haptic.performHapticFeedback(Haptics.Lift)
                    },
                    onTap = { if (editMode && !isOnIcon(it)) onExitEdit() },
                )
            }
            .homeSwipe(
                enabled = enabled,
                threshold = with(density) {
                    when (settings.swipeSensitivity) {
                        SwipeSensitivity.Low -> Tokens.SwipeLow
                        SwipeSensitivity.Standard -> Tokens.SwipeStandard
                        SwipeSensitivity.High -> Tokens.SwipeHigh
                    }.toPx()
                },
                flingSpeed = with(density) { Tokens.SwipeFlingSpeed.toPx() },
                canHandle = { currentBehavior[it] != HomeAction.None },
                stillEnabled = { currentEnabled && !drag.isDragging },
                onAction = {
                    haptic.performHapticFeedback(Haptics.Threshold)
                    currentAction(currentBehavior[it])
                },
            ),
    ) {
        IconGrid(
            entries = entries,
            grid = grid,
            metrics = metrics,
            margins = settings.gridMargins,
            alignment = settings.gridAlignment,
            cells = cells,
            activeDrag = activeDrag,
            header = if (showGlassPrompt) ({ GlassPrompt(onGlassPrompt, dismissGlassPrompt) }) else null,
            onGeometry = { provider ->
                geometryRef[0] = provider
                if (activeDrag && isCurrent()) drag.updatePageGrid(provider())
            },
            dropOrigin = drag::takeDropOrigin,
            launchMotion = true,
        ) { entry, slot ->
            if (entry is PageWidgetEntry) {
                val slotSize = if (slot.cellWidth.isSpecified && slot.cellHeight.isSpecified) {
                    DpSize(slot.cellWidth * entry.span.columns, slot.cellHeight * entry.span.rows)
                } else {
                    DpSize.Unspecified
                }
                HomeWidget(
                    entry = entry,
                    slot = slot,
                    editMode = editMode,
                    jiggleSeed = page * 100 + entries.indexOf(entry),
                    callbacks = widgetCallbacks,
                    // No name under widgets: the widget itself says what it is.
                    withLabel = false,
                    draggable = true,
                    slotSize = slotSize,
                    hidden = entry.id == liftedId,
                    mergeTarget = drag.mergeArmed && drag.mergeCandidate == entry.id,
                )
            } else {
                HomeIcon(
                    entry = entry,
                    slot = slot,
                    editMode = editMode,
                    jiggleSeed = page * 100 + entries.indexOf(entry),
                    callbacks = callbacks,
                    hidden = entry.id == liftedId,
                    mergeTarget = drag.mergeArmed && drag.mergeCandidate == entry.id,
                )
            }
        }
    }
}

/** Faint outline of an empty App Library slot an app can be dropped into. */
@Composable
internal fun DropMarker(iconSize: Dp, modifier: Modifier = Modifier) {
    val settings = LocalSettingsState.current
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, tween(Motion.MARKER_FADE_MS)) }
    val shape = IconShape(settings.iconCorner)
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .graphicsLayer { this.alpha = alpha.value }
                .size(iconSize)
                .background(DropMarkerFill, shape)
                .shapeBorder(1.dp, DropMarkerStroke, shape),
        )
    }
}

private val DropMarkerFill = Color.White.copy(alpha = 0.10f)
private val DropMarkerStroke = Color.White.copy(alpha = 0.22f)

/**
 * The item under the finger while dragging, iOS style: it lifts off the grid with a spring,
 * grows a little and casts a soft shadow, without its label. No outline marks the target:
 * the other icons make room for it instead.
 */
@Composable
internal fun DraggedIcon(drag: DragController) {
    val session = drag.session?.takeIf { it.active } ?: return
    val size = with(LocalDensity.current) { DpSize(session.itemSize.width.toDp(), session.itemSize.height.toDp()) }
    val lift = remember(session) { Animatable(1f) }
    LaunchedEffect(lift) { lift.animateTo(Motion.LIFT_SCALE, Motion.pop()) }
    val iconCorner = LocalSettingsState.current.iconCorner
    val shape = if (session.entry is PageWidgetEntry) ContinuousRoundedShape(Tokens.WidgetRadius) else IconShape(iconCorner)
    Box(
        Modifier
            .offset {
                val topLeft = session.pointer - session.touchOffset
                IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt())
            }
            .graphicsLayer {
                scaleX = lift.value
                scaleY = lift.value
                // The shadow grows in as the item rises.
                shadowElevation = Tokens.DragShadow.toPx() * ((lift.value - 1f) / (Motion.LIFT_SCALE - 1f)).coerceIn(0f, 1f)
                this.shape = shape
                clip = false
            },
    ) {
        when (val entry = session.entry) {
            is AppEntry -> AppIconImage(entry.app, size = size.width)
            is FolderEntry -> FolderIcon(entry, size = size.width)
            is InstallEntry -> InstallIconImage(entry, size = size.width)
            is PageWidgetEntry -> PageWidgetBody(entry, Modifier.size(size), live = false)
            is PlaceholderEntry -> Unit
        }
    }
}

/** Offer source selection once to users who have not yet made a choice. */
@Composable
internal fun GlassPrompt(onClick: () -> Unit, dismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .glass(PromptGlassShape)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Column {
            Text(stringResource(R.string.source_title), color = Tokens.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.photo_info),
                color = Tokens.TextSecondary,
                fontSize = 13.sp,
            )
            androidx.compose.material3.TextButton(onClick = dismiss) {
                Text(stringResource(R.string.source_dismiss), color = Tokens.TextPrimary)
            }
        }
    }
}

/** Pill above the dock: "Search" on the first page, page dots while swiping or on other pages. */
@Composable
internal fun PagePill(
    pager: PagerState,
    firstPage: Int,
    pageCount: Int,
    editMode: Boolean,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Dots in edit mode, while swiping and away from the first page; "Search" otherwise.
    val showDots by remember(pager, firstPage, pageCount, editMode) {
        derivedStateOf { pageCount > 1 && (editMode || pager.isScrollInProgress || pager.currentPage != firstPage) }
    }
    AnimatedContent(
        targetState = showDots,
        transitionSpec = { fadeIn(Motion.fade()) togetherWith fadeOut(Motion.fade()) },
        modifier = modifier
            .height(Tokens.PillHeight)
            .glass(PillGlassShape, profile = GlassProfile.Button)
            .clickable(interactionSource = null, indication = null, enabled = !showDots, onClick = onSearch),
        label = "pill",
    ) { dots ->
        Row(
            Modifier
                .height(Tokens.PillHeight)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (dots) {
                val dotColor = Tokens.TextPrimary
                val dotInactiveColor = dotColor.copy(alpha = 0.35f)
                val dotsWidth = 7.dp * pageCount + 8.dp * (pageCount - 1).coerceAtLeast(0)
                Canvas(Modifier.width(dotsWidth).height(7.dp)) {
                    val radius = 3.5.dp.toPx()
                    val step = 15.dp.toPx()
                    val current = pager.currentPage - firstPage
                    repeat(pageCount) { i ->
                        drawCircle(
                            color = if (i == current) dotColor else dotInactiveColor,
                            radius = radius,
                            center = Offset(radius + i * step, center.y),
                        )
                    }
                }
            } else {
                Icon(Icons.Filled.Search, null, tint = Tokens.TextPrimary, modifier = Modifier.size(14.dp))
                Text(stringResource(R.string.search), color = Tokens.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
