package com.zfl.launcher.ui.home

import com.zfl.launcher.data.PageWidgetEntry
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.zfl.launcher.data.GridSpec
import com.zfl.launcher.ui.theme.Tokens
import com.zfl.launcher.data.packCells
import com.zfl.launcher.data.span
import com.zfl.launcher.ui.theme.launcherHaptics
import com.zfl.launcher.ui.theme.Haptics

/** Side margin and the gap between widgets on the Today page, measured from iOS27L. */
private val TodayMargin = 33.dp
private val TodayGap = 36.dp

/** Widgets on the Today page have no names and their own insets ([HomeWidget] slotInset). */
private val TodaySlot = IconSlot(Tokens.IconSize, Tokens.IconSize, showLabel = false, labelScale = 1f)

/**
 * The Today page, left of the first home page: a scrolling stack of widgets, small ones
 * side by side, without labels (as in iOS27L). Long-press on empty space enters edit mode.
 */
@Composable
internal fun TodayPage(
    widgets: List<PageWidgetEntry>,
    editMode: Boolean,
    liftedId: String?,
    callbacks: WidgetCallbacks,
    /** Enters edit mode; false when the layout is locked. */
    onEnterEdit: () -> Boolean,
    onExitEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = launcherHaptics()
    val density = LocalDensity.current
    val windowWidthPx = LocalWindowInfo.current.containerSize.width
    var boxWidthPx by remember(windowWidthPx) { mutableIntStateOf(windowWidthPx) }
    val spans = remember(widgets) { widgets.map { it.span } }
    val width = with(density) { (boxWidthPx.toDp() - TodayMargin * 2).coerceAtLeast(0.dp) }
    // The Today page has its own grid: as tall as its widgets, whatever the Home Screen grid is.
    val grid = GridSpec(GridSpec.TODAY_COLUMNS, spans.sumOf { it.rows }.coerceAtLeast(1))
    // Two small widgets and the gap between them fill the width; a cell is half a small widget.
    val cellWidth = (width + TodayGap) / grid.columns
    val small = cellWidth * 2 - TodayGap
    val rowHeight = (small + TodayGap) / 2
    val cells = remember(spans, grid.rows) { packCells(spans, grid) }
    val usedRows = remember(widgets, cells, spans) {
        widgets.indices.maxOfOrNull { i -> grid.rowOf(cells[i] ?: 0) + spans[i].rows } ?: 0
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { if (it.width > 0 && it.width != boxWidthPx) boxWidthPx = it.width }
            .pointerInput(editMode) {
                detectTapGestures(
                    onLongPress = {
                        if (!editMode && onEnterEdit()) haptic.performHapticFeedback(Haptics.Lift)
                    },
                    onTap = { if (editMode) onExitEdit() },
                )
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                // Each slot carries half a gap on every side, so the outer margin loses half a gap.
                .padding(horizontal = TodayMargin - TodayGap / 2, vertical = 16.dp)
                .height(rowHeight * usedRows),
        ) {
            widgets.forEachIndexed { index, widget ->
                val cell = cells[index] ?: return@forEachIndexed
                val slotSize = DpSize(cellWidth * spans[index].columns, rowHeight * spans[index].rows)
                key(widget.id) {
                    HomeWidget(
                        entry = widget,
                        slot = TodaySlot,
                        editMode = editMode,
                        jiggleSeed = 500 + index,
                        callbacks = callbacks,
                        withLabel = false,
                        draggable = false,
                        slotInset = TodayGap / 2,
                        slotSize = slotSize,
                        hidden = widget.id == liftedId,
                        modifier = Modifier
                            .offset(x = cellWidth * grid.columnOf(cell), y = rowHeight * grid.rowOf(cell))
                            .size(slotSize),
                    )
                }
            }
        }
    }
}
