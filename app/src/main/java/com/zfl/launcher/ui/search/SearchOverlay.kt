package com.zfl.launcher.ui.search

import android.content.pm.ShortcutInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zfl.launcher.R
import com.zfl.launcher.SearchMode
import com.zfl.launcher.data.AppInfo
import com.zfl.launcher.data.AppRepository
import com.zfl.launcher.data.CachedShortcut
import com.zfl.launcher.data.SettingsSearchEntry
import com.zfl.launcher.data.SpotlightItem
import com.zfl.launcher.data.letterSections
import com.zfl.launcher.data.rankSpotlight
import com.zfl.launcher.data.resolveSpotlightSubmit
import com.zfl.launcher.data.searchApps
import com.zfl.launcher.data.settingsSearchEntries
import com.zfl.launcher.ui.glass.GlassProfile
import com.zfl.launcher.ui.glass.glass
import com.zfl.launcher.ui.icon.AppIconImage
import com.zfl.launcher.ui.icon.IconBadge
import com.zfl.launcher.ui.icon.IconLabel
import com.zfl.launcher.ui.library.LetterIndexedList
import com.zfl.launcher.ui.library.LibraryCallbacks
import com.zfl.launcher.ui.settings.SettingsRoute
import com.zfl.launcher.ui.shape.ContinuousRoundedShape
import com.zfl.launcher.ui.theme.LocalAccent
import com.zfl.launcher.ui.theme.Motion
import com.zfl.launcher.ui.theme.Tokens
import com.zfl.launcher.ui.theme.launcherHaptics

/** What search reports back. */
interface SearchCallbacks {
    fun onLaunch(app: AppInfo, bounds: Rect)
    fun onLaunchShortcut(shortcut: ShortcutInfo, bounds: Rect)
    fun onOpenSettings(route: SettingsRoute)
    fun onLongPress(app: AppInfo, bounds: Rect)
    fun onWebSearch(query: String)
    fun onClose()
}

/**
 * Search over the blurred Home Screen, in one of two looks from iOS27L:
 * - [SearchMode.Spotlight] (home screen swipe): suggestions on top, instant calculator, shortcuts,
 *   ZFL settings, and a search field above the keyboard;
 * - [SearchMode.Library] (App Library pill): field on top and every app A–Z with a letter index.
 * Matching is local and instant; Enter opens the best match.
 */
@Composable
fun SearchOverlay(
    mode: SearchMode?,
    apps: List<AppInfo>,
    suggestions: List<AppInfo>,
    shortcuts: List<CachedShortcut>,
    repository: AppRepository,
    callbacks: SearchCallbacks,
) {
    BackHandler(enabled = mode != null, onBack = callbacks::onClose)
    var lastMode by remember { mutableStateOf(mode) }
    if (mode != null) lastMode = mode
    AnimatedVisibility(
        visible = mode != null,
        enter = fadeIn(Motion.fade()) + slideInVertically(Motion.expand()) { -it / 12 },
        exit = fadeOut(Motion.fade()) + slideOutVertically(Motion.expand()) { -it / 12 },
    ) {
        var query by remember { mutableStateOf("") }
        val context = LocalContext.current
        val locale = LocalConfiguration.current.locales[0]
        val settingsEntries = remember(locale) { settingsSearchEntries(context) }

        Box(
            Modifier
                .fillMaxSize()
                .background(Tokens.Scrim)
                .pointerInput(Unit) { detectTapGestures { callbacks.onClose() } }
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding(),
        ) {
            when (lastMode) {
                SearchMode.Library -> {
                    val results = remember(query, apps) { searchApps(apps, query) }
                    LibrarySearch(query, { query = it }, results, callbacks)
                }
                else -> {
                    val spotlightItems = remember(query, apps, shortcuts, settingsEntries) {
                        rankSpotlight(query, apps, shortcuts, settingsEntries)
                    }
                    SpotlightSearch(
                        query = query,
                        onQueryChange = { query = it },
                        items = spotlightItems,
                        suggestions = suggestions,
                        repository = repository,
                        callbacks = callbacks,
                    )
                }
            }
        }
    }
}

// region Spotlight

@Composable
private fun SpotlightSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    items: List<SpotlightItem<AppInfo, CachedShortcut, SettingsSearchEntry>>,
    suggestions: List<AppInfo>,
    repository: AppRepository,
    callbacks: SearchCallbacks,
) {
    var showMore by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val haptic = launcherHaptics()
    val libraryCallbacks = remember(callbacks) { callbacks.asLibraryCallbacks() }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(24.dp))
        if (query.isBlank()) {
            if (suggestions.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)) {
                    Text(
                        stringResource(R.string.search_suggestions),
                        color = Tokens.TextSecondary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (suggestions.size > SUGGESTIONS_ROW) {
                        Text(
                            stringResource(if (showMore) R.string.search_show_less else R.string.search_show_more),
                            color = Tokens.TextSecondary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(interactionSource = null, indication = null) { showMore = !showMore },
                        )
                    }
                }
                SuggestionsCard(suggestions.take(if (showMore) SUGGESTIONS_ROW * 2 else SUGGESTIONS_ROW), callbacks)
            }
            Spacer(Modifier.weight(1f))
        } else {
            Box(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                SpotlightResultsColumn(
                    query = query,
                    items = items,
                    repository = repository,
                    libraryCallbacks = libraryCallbacks,
                    onCopyMath = { copyMathResult(context, haptic, it.expression, it.result) },
                    onLaunchShortcut = callbacks::onLaunchShortcut,
                    onOpenSettings = callbacks::onOpenSettings,
                    onWebSearch = callbacks::onWebSearch,
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        SearchField(
            query = query,
            onQueryChange = onQueryChange,
            hint = stringResource(R.string.search_hint),
            onSubmit = {
                when (val top = resolveSpotlightSubmit(items)) {
                    is SpotlightItem.App -> callbacks.onLaunch(top.app, Rect.Zero)
                    is SpotlightItem.Math -> copyMathResult(context, haptic, top.expression, top.result)
                    is SpotlightItem.Shortcut -> callbacks.onLaunchShortcut(top.shortcut.shortcut, Rect.Zero)
                    is SpotlightItem.Setting -> callbacks.onOpenSettings(top.setting.route)
                    null -> if (query.isNotBlank()) callbacks.onWebSearch(query)
                }
            },
            modifier = Modifier.padding(bottom = 12.dp),
        )
    }
}

@Composable
private fun SuggestionsCard(apps: List<AppInfo>, callbacks: SearchCallbacks) {
    Column(
        Modifier
            .fillMaxWidth()
            .glass(ContinuousRoundedShape(28.dp))
            .consumeTaps()
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        apps.chunked(SUGGESTIONS_ROW).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { app ->
                    Column(Modifier.width(Tokens.IconSize + 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        TappableIcon(app, 62.dp, callbacks)
                        Spacer(Modifier.height(6.dp))
                        IconLabel(app.label)
                    }
                }
                repeat(SUGGESTIONS_ROW - row.size) { Spacer(Modifier.width(Tokens.IconSize + 16.dp)) }
            }
        }
    }
}

// endregion

// region App Library search

@Composable
private fun LibrarySearch(
    query: String,
    onQueryChange: (String) -> Unit,
    results: List<AppInfo>,
    callbacks: SearchCallbacks,
) {
    // A–Z sections; digits and symbols go under "#".
    val sections = remember(results) { letterSections(results) { it.label } }
    val rows = remember(callbacks) { callbacks.asLibraryCallbacks() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(
                query = query,
                onQueryChange = onQueryChange,
                hint = stringResource(R.string.library_title),
                onSubmit = {
                    when {
                        results.isNotEmpty() && query.isNotBlank() -> callbacks.onLaunch(results.first(), Rect.Zero)
                        query.isNotBlank() -> callbacks.onWebSearch(query)
                    }
                },
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.action_cancel),
                color = Tokens.TextPrimary,
                fontSize = 16.sp,
                modifier = Modifier
                    .clickable(interactionSource = null, indication = null, onClick = callbacks::onClose)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
        LetterIndexedList(sections, rows, Modifier.weight(1f).consumeTaps())
    }
}

// endregion

// region Shared parts

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(50.dp)
            .glass(CircleShape, profile = GlassProfile.Button)
            .consumeTaps()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = Tokens.TextSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text(hint, color = Tokens.TextSecondary, fontSize = 17.sp)
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = Tokens.TextPrimary, fontSize = 17.sp),
                cursorBrush = SolidColor(LocalAccent.current.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                Icons.Rounded.Cancel,
                contentDescription = null,
                tint = Tokens.TextSecondary,
                modifier = Modifier
                    .size(20.dp)
                    .clickable(interactionSource = null, indication = null) { onQueryChange("") },
            )
        }
    }
}

/** Search rows are the App Library's list rows. */
private fun SearchCallbacks.asLibraryCallbacks(): LibraryCallbacks = object : LibraryCallbacks {
    override fun onLaunch(app: AppInfo, bounds: Rect) = this@asLibraryCallbacks.onLaunch(app, bounds)
    override fun onLongPress(app: AppInfo, bounds: Rect, pointer: Offset) =
        this@asLibraryCallbacks.onLongPress(app, bounds)
}

@Composable
private fun TappableIcon(app: AppInfo, size: Dp, callbacks: SearchCallbacks) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    AppIconImage(
        app = app,
        size = size,
        badge = IconBadge.Shown,
        modifier = Modifier
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .pointerInput(app.key) {
                detectTapGestures(
                    onTap = { callbacks.onLaunch(app, bounds) },
                    onLongPress = { callbacks.onLongPress(app, bounds) },
                )
            },
    )
}

/** Stops taps on content from reaching the "tap outside to close" handler behind it. */
private fun Modifier.consumeTaps(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/** App search helper kept in `ui.search` for existing settings pickers. */
internal fun search(apps: List<AppInfo>, query: String): List<AppInfo> = searchApps(apps, query)

private const val SUGGESTIONS_ROW = 4

// endregion
