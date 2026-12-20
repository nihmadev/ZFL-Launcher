package com.zfl.launcher.ui.home

import com.zfl.launcher.data.PageWidgetEntry
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.zfl.launcher.ui.library.WindowBounds
import com.zfl.launcher.ui.theme.launcherHaptics
import androidx.compose.ui.unit.dp
import com.zfl.launcher.data.AppEntry
import com.zfl.launcher.data.FolderEntry
import com.zfl.launcher.data.HomeEntry
import com.zfl.launcher.data.InstallEntry
import com.zfl.launcher.data.PlaceholderEntry
import com.zfl.launcher.ui.icon.AppIconImage
import com.zfl.launcher.ui.icon.IconBadge
import com.zfl.launcher.ui.icon.IconLabel
import com.zfl.launcher.ui.icon.InstallIconImage
import com.zfl.launcher.ui.icon.installLabel
import com.zfl.launcher.ui.icon.rememberInstallPhase
import androidx.compose.ui.res.stringResource
import com.zfl.launcher.R
import com.zfl.launcher.ui.theme.Haptics

/** What a [HomeIcon] reports back. Bounds and pointers are in window coordinates. */
interface HomeIconCallbacks {
    fun onTap(entry: HomeEntry, iconBounds: Rect)
    /** Normal mode long-press: show the menu (a drag may follow if the finger moves). */
    fun onLongPress(entry: HomeEntry, iconBounds: Rect, pointer: Offset)
    /** Edit mode: the finger moved past the touch slop on this icon. */
    fun onDragStart(entry: HomeEntry, iconBounds: Rect, pointer: Offset)
    fun onRemove(entry: AppEntry)
}

/**
 * One app or folder on the home screen, in the dock or in an open folder, drawn with the
 * [slot] of its area (icon size, touch width and name).
 *
 * Normal mode: tap opens, long-press shows the menu. Edit mode: icons jiggle, apps get a
 * "−" badge instead of their notification badge, dragging starts as soon as the finger moves, taps open folders.
 * RegisterAppLaunchSource exposes this cell's existing measured icon and cached artwork to the
 * optional root overlay; it adds no layout/View boundary. See that owner for lifecycle/validation.
 *
 * @param jiggleSeed varies the jiggle phase per icon (its position works well).
 * @param hidden keeps the slot but draws nothing (the icon is lifted by the menu).
 * @param mergeTarget an app is hovering over this one and will make a folder.
 * @param labelModifier lets an expanding folder reveal names independently of the icons.
 */
@Composable
fun HomeIcon(
    entry: HomeEntry,
    slot: IconSlot,
    editMode: Boolean,
    jiggleSeed: Int,
    callbacks: HomeIconCallbacks,
    modifier: Modifier = Modifier,
    hidden: Boolean = false,
    mergeTarget: Boolean = false,
    labelModifier: Modifier = Modifier,
) {
    if (entry is PlaceholderEntry || entry is PageWidgetEntry) return
    val haptic = launcherHaptics()
    val iconBounds = remember { WindowBounds() }
    val launchHidden = RegisterAppLaunchSource(entry, slot, iconBounds, enabled = !hidden && !editMode)
    val columnBounds = remember { WindowBounds() }
    var pressed by remember { mutableStateOf(false) }
    val currentEntry by rememberUpdatedState(entry)
    val currentCallbacks by rememberUpdatedState(callbacks)

    // Keyed on the mode so the gesture handler restarts when edit mode toggles.
    val gestures = if (editMode) {
        Modifier.pointerInput(true) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val start = down.position
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        currentCallbacks.onTap(currentEntry, iconBounds.current())
                        break
                    }
                    if ((change.position - start).getDistance() > viewConfiguration.touchSlop) {
                        change.consume()
                        haptic.performHapticFeedback(Haptics.Lift)
                        currentCallbacks.onDragStart(currentEntry, iconBounds.current(), columnBounds.current().topLeft + change.position)
                        break
                    }
                }
            }
        }
    } else {
        Modifier.pointerInput(false) {
            detectTapGestures(
                onPress = {
                    pressed = true
                    tryAwaitRelease()
                    pressed = false
                },
                onTap = { currentCallbacks.onTap(currentEntry, iconBounds.current()) },
                onLongPress = { position ->
                    haptic.performHapticFeedback(Haptics.Lift)
                    currentCallbacks.onLongPress(currentEntry, iconBounds.current(), columnBounds.current().topLeft + position)
                },
            )
        }
    }

    Column(
        modifier
            .width(slot.width)
            .then(columnBounds.modifier)
            .graphicsLayer { alpha = if (hidden || launchHidden) 0f else 1f }
            .jiggle(editMode, jiggleSeed)
            .then(gestures),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            MergeHalo(visible = mergeTarget && entry is AppEntry, size = slot.iconSize)
            val iconModifier = iconBounds.modifier
            // Edit mode hides badges, as on iOS: nothing sits next to the "−" button.
            val badge = if (editMode) IconBadge.Hidden else IconBadge.Shown
            when (entry) {
                is AppEntry -> AppIconImage(entry.app, iconModifier, size = slot.iconSize, dimmed = pressed, badge = badge)
                is FolderEntry -> FolderIcon(entry, iconModifier, size = slot.iconSize, highlighted = mergeTarget, badge = badge)
                is InstallEntry -> InstallIconImage(entry, iconModifier, size = slot.iconSize)
                is PlaceholderEntry, is PageWidgetEntry -> Unit
            }
            if (editMode && entry is AppEntry) {
                RemoveBadge(
                    onClick = { (currentEntry as? AppEntry)?.let(currentCallbacks::onRemove) },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-8).dp, y = (-8).dp),
                )
            }
        }
        if (slot.showLabel) {
            LabelSpacer()
            Box(labelModifier) {
                IconLabel(
                    when (entry) {
                        is AppEntry -> installLabel(rememberInstallPhase(entry.app.badgeKey)) ?: entry.app.label
                        is FolderEntry -> entry.name
                        // Before the session is known (just restored), it is still loading.
                        is InstallEntry -> installLabel(rememberInstallPhase(entry.installKey)) ?: stringResource(R.string.install_loading)
                        is PlaceholderEntry, is PageWidgetEntry -> ""
                    },
                    scale = slot.labelScale,
                )
            }
        }
    }
}
