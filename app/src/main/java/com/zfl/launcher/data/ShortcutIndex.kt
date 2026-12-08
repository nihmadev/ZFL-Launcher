package com.zfl.launcher.data

import android.content.pm.ShortcutInfo
import com.zfl.launcher.SearchMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A launchable app shortcut indexed for Spotlight search. */
data class CachedShortcut(
    override val app: AppInfo,
    val shortcut: ShortcutInfo,
    override val label: String,
    override val rank: Int,
) : SearchableShortcut<AppInfo> {
    override val id: String = "${app.key}:${shortcut.id}"
}

/**
 * Lazily indexes [LauncherApps] shortcuts for visible apps on [Dispatchers.IO] when Spotlight
 * search opens, and refreshes whenever packages, shortcuts, or hidden-app settings change.
 */
class ShortcutIndex(
    private val repository: AppRepository,
    visibleApps: StateFlow<List<AppInfo>>,
    searchMode: StateFlow<SearchMode?>,
    scope: CoroutineScope,
) {
    private val _shortcuts = MutableStateFlow<List<CachedShortcut>>(emptyList())
    val shortcuts: StateFlow<List<CachedShortcut>> = _shortcuts

    private var indexedSignature: Pair<List<String>, Long>? = null

    init {
        scope.launch {
            combine(searchMode, visibleApps, repository.shortcutEpoch) { mode, apps, epoch ->
                Triple(mode, apps, epoch)
            }.collectLatest { (mode, apps, epoch) ->
                if (mode != SearchMode.Spotlight) return@collectLatest
                val signature = apps.map { it.key } to epoch
                if (signature == indexedSignature) return@collectLatest
                val loaded = withContext(Dispatchers.IO) { buildIndex(apps) }
                indexedSignature = signature
                _shortcuts.value = loaded
            }
        }
    }

    private fun buildIndex(apps: List<AppInfo>): List<CachedShortcut> {
        if (!repository.hasShortcutHostPermission()) return emptyList()
        return buildList {
            apps.forEach { app ->
                repository.searchableShortcuts(app).forEach { shortcut ->
                    val label = (shortcut.shortLabel ?: shortcut.longLabel)?.toString()?.trim().orEmpty()
                    if (label.isNotEmpty()) {
                        add(CachedShortcut(app = app, shortcut = shortcut, label = label, rank = shortcut.rank))
                    }
                }
            }
        }
    }
}
