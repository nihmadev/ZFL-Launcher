package com.zfl.launcher.data

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.zfl.launcher.R
import com.zfl.launcher.ui.settings.SettingsRoute
import com.zfl.launcher.ui.settings.SettingsStyle

/** Searchable ZFL settings destination shown in Spotlight results. */
data class SettingsSearchEntry(
    val route: SettingsRoute,
    override val title: String,
    override val subtitle: String,
    override val keywords: List<String>,
    val icon: ImageVector,
    val tileColor: Color,
) : SearchableSetting {
    override val id: String = route.name
}

private data class SettingsIndexSpec(
    val route: SettingsRoute,
    val titleRes: Int,
    val keywordsRes: Int,
    val icon: ImageVector,
    val tileColor: Color,
)

private val Specs: List<SettingsIndexSpec> = listOf(
    SettingsIndexSpec(
        route = SettingsRoute.HomeScreen,
        titleRes = R.string.row_home_screen,
        keywordsRes = R.string.search_kw_home_screen,
        icon = Icons.Rounded.Dock,
        tileColor = SettingsStyle.Tile.Purple,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Grid,
        titleRes = R.string.row_grid,
        keywordsRes = R.string.search_kw_grid,
        icon = Icons.Rounded.GridView,
        tileColor = SettingsStyle.Tile.Indigo,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Folders,
        titleRes = R.string.area_folders,
        keywordsRes = R.string.search_kw_folders,
        icon = Icons.Rounded.Folder,
        tileColor = SettingsStyle.Tile.Blue,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.AppLibrary,
        titleRes = R.string.library_title,
        keywordsRes = R.string.search_kw_app_library,
        icon = Icons.Rounded.ViewModule,
        tileColor = SettingsStyle.Tile.Teal,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Icons,
        titleRes = R.string.row_icons,
        keywordsRes = R.string.search_kw_icons,
        icon = Icons.Rounded.Apps,
        tileColor = SettingsStyle.Tile.Orange,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Glass,
        titleRes = R.string.row_glass,
        keywordsRes = R.string.search_kw_glass,
        icon = Icons.Rounded.BlurOn,
        tileColor = SettingsStyle.Tile.Cyan,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Transition,
        titleRes = R.string.row_transition,
        keywordsRes = R.string.search_kw_transition,
        icon = Icons.Rounded.ViewCarousel,
        tileColor = SettingsStyle.Tile.Red,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Animations,
        titleRes = R.string.row_animations,
        keywordsRes = R.string.search_kw_animations,
        icon = Icons.Rounded.Animation,
        tileColor = SettingsStyle.Tile.Yellow,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.HomeBehavior,
        titleRes = R.string.gestures_home,
        keywordsRes = R.string.search_kw_home_behavior,
        icon = Icons.Rounded.TouchApp,
        tileColor = SettingsStyle.Tile.Green,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.ContextMenu,
        titleRes = R.string.row_context_menu,
        keywordsRes = R.string.search_kw_context_menu,
        icon = Icons.AutoMirrored.Rounded.ViewList,
        tileColor = SettingsStyle.Tile.Gray,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Island,
        titleRes = R.string.island_title,
        keywordsRes = R.string.search_kw_island,
        icon = Icons.Rounded.PictureInPictureAlt,
        tileColor = SettingsStyle.Tile.Purple,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Weather,
        titleRes = R.string.widget_weather,
        keywordsRes = R.string.search_kw_weather,
        icon = Icons.Rounded.WbSunny,
        tileColor = SettingsStyle.Tile.Cyan,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.HiddenApps,
        titleRes = R.string.row_hidden_apps,
        keywordsRes = R.string.search_kw_hidden_apps,
        icon = Icons.Rounded.VisibilityOff,
        tileColor = SettingsStyle.Tile.Gray,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.AppIcons,
        titleRes = R.string.row_change_icon,
        keywordsRes = R.string.search_kw_app_icons,
        icon = Icons.Rounded.Category,
        tileColor = SettingsStyle.Tile.Blue,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.AppNames,
        titleRes = R.string.row_change_name,
        keywordsRes = R.string.search_kw_app_names,
        icon = Icons.Rounded.DriveFileRenameOutline,
        tileColor = SettingsStyle.Tile.Green,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Backup,
        titleRes = R.string.row_backup,
        keywordsRes = R.string.search_kw_backup,
        icon = Icons.Rounded.Backup,
        tileColor = SettingsStyle.Tile.Indigo,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Import,
        titleRes = R.string.row_import,
        keywordsRes = R.string.search_kw_import,
        icon = Icons.Rounded.SystemUpdateAlt,
        tileColor = SettingsStyle.Tile.Green,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Language,
        titleRes = R.string.row_language,
        keywordsRes = R.string.search_kw_language,
        icon = Icons.Rounded.Translate,
        tileColor = SettingsStyle.Tile.Blue,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.Update,
        titleRes = R.string.row_software_update,
        keywordsRes = R.string.search_kw_update,
        icon = Icons.Rounded.Update,
        tileColor = SettingsStyle.Tile.Gray,
    ),
    SettingsIndexSpec(
        route = SettingsRoute.License,
        titleRes = R.string.row_license,
        keywordsRes = R.string.search_kw_license,
        icon = Icons.Rounded.Gavel,
        tileColor = SettingsStyle.Tile.Gray,
    ),
)

/** Builds the localized Spotlight index of ZFL settings sections from string resources. */
fun settingsSearchEntries(context: Context): List<SettingsSearchEntry> {
    val subtitle = context.getString(R.string.search_settings_subtitle)
    return Specs.map { spec ->
        val rawKeywords = context.getString(spec.keywordsRes)
        SettingsSearchEntry(
            route = spec.route,
            title = context.getString(spec.titleRes),
            subtitle = subtitle,
            keywords = rawKeywords.split(KEYWORD_SPLIT).filter { it.isNotBlank() },
            icon = spec.icon,
            tileColor = spec.tileColor,
        )
    }
}

private val KEYWORD_SPLIT: Regex = Regex("[\\s,]+")
