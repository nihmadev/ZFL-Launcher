package com.zfl.launcher.ui.search

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ShortcutInfo
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zfl.launcher.R
import com.zfl.launcher.data.AppInfo
import com.zfl.launcher.data.AppRepository
import com.zfl.launcher.data.CachedShortcut
import com.zfl.launcher.data.SettingsSearchEntry
import com.zfl.launcher.data.SpotlightItem
import com.zfl.launcher.ui.glass.glass
import com.zfl.launcher.ui.icon.AppIconImage
import com.zfl.launcher.ui.icon.IconBadge
import com.zfl.launcher.ui.icon.LocalIconLoader
import com.zfl.launcher.ui.library.AppListRow
import com.zfl.launcher.ui.library.LibraryCallbacks
import com.zfl.launcher.ui.settings.SettingsRoute
import com.zfl.launcher.ui.shape.ContinuousRoundedShape
import com.zfl.launcher.ui.theme.Haptics
import com.zfl.launcher.ui.theme.LocalAccent
import com.zfl.launcher.ui.theme.Tokens

private val CardShape = ContinuousRoundedShape(24.dp)
private val SettingTileShape = ContinuousRoundedShape(10.dp)
private val ShortcutIconShape = ContinuousRoundedShape(10.dp)

/** Copies [result] to the system clipboard, triggers light haptics if enabled, and shows a Toast. */
internal fun copyMathResult(
    context: Context,
    haptic: HapticFeedback,
    expression: String,
    result: String,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText(expression, result))
    haptic.performHapticFeedback(Haptics.Tick)
    Toast.makeText(context, R.string.search_calc_copied, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun SpotlightResultsColumn(
    query: String,
    items: List<SpotlightItem<AppInfo, CachedShortcut, SettingsSearchEntry>>,
    repository: AppRepository,
    libraryCallbacks: LibraryCallbacks,
    onCopyMath: (SpotlightItem.Math) -> Unit,
    onLaunchShortcut: (ShortcutInfo, Rect) -> Unit,
    onOpenSettings: (SettingsRoute) -> Unit,
    onWebSearch: (String) -> Unit,
) {
    val mathIndex = items.indexOfFirst { it is SpotlightItem.Math }
    val mathItem = if (mathIndex >= 0) items[mathIndex] as SpotlightItem.Math else null
    val leadingItems = if (mathIndex > 0) items.subList(0, mathIndex) else emptyList()
    val trailingItems = if (mathIndex >= 0) items.subList(mathIndex + 1, items.size) else items

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (leadingItems.isNotEmpty()) {
            SpotlightItemsCard(
                items = leadingItems,
                repository = repository,
                libraryCallbacks = libraryCallbacks,
                onLaunchShortcut = onLaunchShortcut,
                onOpenSettings = onOpenSettings,
                webSearchQuery = null,
                onWebSearch = onWebSearch,
            )
        }
        if (mathItem != null) {
            MathResultCard(item = mathItem, onClick = { onCopyMath(mathItem) })
        }
        SpotlightItemsCard(
            items = trailingItems,
            repository = repository,
            libraryCallbacks = libraryCallbacks,
            onLaunchShortcut = onLaunchShortcut,
            onOpenSettings = onOpenSettings,
            webSearchQuery = query,
            onWebSearch = onWebSearch,
        )
    }
}

@Composable
private fun SpotlightItemsCard(
    items: List<SpotlightItem<AppInfo, CachedShortcut, SettingsSearchEntry>>,
    repository: AppRepository,
    libraryCallbacks: LibraryCallbacks,
    onLaunchShortcut: (ShortcutInfo, Rect) -> Unit,
    onOpenSettings: (SettingsRoute) -> Unit,
    webSearchQuery: String?,
    onWebSearch: (String) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .glass(CardShape)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(vertical = 6.dp),
    ) {
        items.forEach { item ->
            when (item) {
                is SpotlightItem.App -> AppListRow(item.app, libraryCallbacks)
                is SpotlightItem.Shortcut -> ShortcutResultRow(item.shortcut, repository, onLaunchShortcut)
                is SpotlightItem.Setting -> SettingResultRow(item.setting, onOpenSettings)
                is SpotlightItem.Math -> Unit
            }
        }
        if (webSearchQuery != null) {
            WebSearchRow(webSearchQuery, onWebSearch)
        }
    }
}

@Composable
internal fun MathResultCard(
    item: SpotlightItem.Math,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .glass(CardShape)
            .clip(CardShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = item.expression,
                color = Tokens.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "= ${item.result}",
                color = Tokens.TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = stringResource(R.string.search_calc_copy),
            tint = LocalAccent.current.primary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ShortcutResultRow(
    entry: CachedShortcut,
    repository: AppRepository,
    onLaunch: (ShortcutInfo, Rect) -> Unit,
) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val loader = LocalIconLoader.current
    val resources = LocalResources.current
    val sizePx = with(LocalDensity.current) { SHORTCUT_ICON_SIZE.roundToPx() }
    val cacheKey = loader.shortcutCacheKey(entry.app.key, entry.shortcut.id, entry.app.iconVersion, sizePx)
    val initialBitmap = remember(cacheKey) {
        loader.cachedShortcut(entry.app.key, entry.shortcut.id, entry.app.iconVersion, sizePx)
    }
    val bitmap by produceState<ImageBitmap?>(initialBitmap, cacheKey) {
        if (value == null) {
            value = loader.loadShortcut(
                appKey = entry.app.key,
                shortcutId = entry.shortcut.id,
                iconVersion = entry.app.iconVersion,
                sizePx = sizePx,
            ) {
                repository.shortcutIcon(entry.shortcut, resources.displayMetrics.densityDpi)
            }
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .clickable { onLaunch(entry.shortcut, bounds) }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = null,
                modifier = Modifier
                    .size(SHORTCUT_ICON_SIZE)
                    .clip(ShortcutIconShape),
            )
        } else {
            AppIconImage(app = entry.app, size = SHORTCUT_ICON_SIZE, badge = IconBadge.Hidden)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.label,
                color = Tokens.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.app.label,
                color = Tokens.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingResultRow(
    entry: SettingsSearchEntry,
    onOpen: (SettingsRoute) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpen(entry.route) }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(SHORTCUT_ICON_SIZE),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .background(entry.tileColor, SettingTileShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = entry.icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                color = Tokens.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.subtitle,
                color = Tokens.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WebSearchRow(query: String, onWebSearch: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onWebSearch(query) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Public, contentDescription = null, tint = Tokens.TextPrimary, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(
            stringResource(R.string.search_web, query),
            color = Tokens.TextPrimary,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val SHORTCUT_ICON_SIZE = 40.dp
