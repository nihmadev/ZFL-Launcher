package com.zfl.launcher.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.R
import com.zfl.launcher.settings.WallpaperSource

@Composable
internal fun WallpaperChoices(vm: SettingsViewModel, actions: SettingsActions) {
    val store = vm.settings.wallpaper
    val choice by store.choice.collectAsStateWithLifecycle()
    val hasCopy by store.hasCopy.collectAsStateWithLifecycle()
    val source = WallpaperSource.resolve(choice, actions.hasWallpaperAccess)
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) vm.importWallpaper(uri)
    }
    fun pick() = picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    SettingsCard {
        CheckRow(stringResource(R.string.photo_private), source == WallpaperSource.Private) {
            if (hasCopy) store.select(WallpaperSource.Private) else pick()
        }
        if (hasCopy) {
            NavRow(Icons.Rounded.Wallpaper, stringResource(R.string.photo_replace), ::pick)
            NavRow(Icons.Rounded.Delete, stringResource(R.string.photo_delete), vm::deleteWallpaper)
        }
        CheckRow(stringResource(R.string.photo_auto), source == WallpaperSource.Automatic) {
            store.select(WallpaperSource.Automatic)
            if (!actions.hasWallpaperAccess) actions.requestWallpaperAccess()
        }
        CheckRow(stringResource(R.string.photo_off), source == WallpaperSource.Restricted) {
            store.select(WallpaperSource.Restricted)
        }
    }
    SectionFooter(stringResource(R.string.photo_info))
}
