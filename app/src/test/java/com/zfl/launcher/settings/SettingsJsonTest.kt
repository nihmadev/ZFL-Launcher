package com.zfl.launcher.settings

import androidx.compose.ui.unit.dp
import com.zfl.launcher.data.LibraryConfig
import com.zfl.launcher.data.LibraryView
import com.zfl.launcher.data.NewAppPlacement
import com.zfl.launcher.data.UserCategory
import com.zfl.launcher.ui.glass.GlassMode
import com.zfl.launcher.ui.icon.IconAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsJsonTest {
    @Test
    fun roundTripsFullSettingsState() {
        val original = SettingsState(
            hideNavigation = true,
            swipeSensitivity = SwipeSensitivity.High,
            blurEffect = false,
            customTextSize = true,
            textScale = 1.15f,
            gridMargins = GridMargins(14.dp, 20.dp, 8.dp),
            gridAlignment = GridAlignment.Center,
            layoutLocked = true,
            pageTransition = PageTransition.Flip,
            openCloseAnimation = false,
            launchTuning = LaunchTuning(iconTime = 1.5f, dockDelayMs = 321f, splashIconFit = true),
            resumeAnimation = false,
            glassTint = 0.25f,
            glassEdge = false,
            glassMode = GlassMode.Frosted,
            glassRefraction = 0.45f,
            glassTiltLight = false,
            homeBlur = false,
            homeBlurRadius = 12f,
            menuDim = 0.6f,
            iconScale = 1.1f,
            iconCorner = 0.35f,
            showLabels = false,
            homeStyle = AreaStyle(iconScale = 0.9f, labelScale = 1.1f, showLabels = true),
            dockStyle = AreaStyle(iconScale = 1.05f, labelScale = null, showLabels = false),
            folderStyle = AreaStyle.Inherit,
            folders = FolderPreferences(width = 300f, height = 340f, radius = 24f, dim = 0.3f, showTitle = false, titleScale = 1.1f, showPages = false, customGlass = true, tint = 0.2f, edge = false),
            iconAppearance = IconAppearance.Tinted,
            iconTintFromWallpaper = false,
            iconTintColor = 0xFF336699.toInt(),
            iconTintSaturation = 0.55f,
            tintCustomIcons = false,
            iconEdge = false,
            badges = BadgeStyle.Number,
            showDock = false,
            dockSlots = 5,
            dockBackground = false,
            showPagePill = false,
            homeBehavior = HomeBehavior(
                swipeUp = HomeAction.Notifications,
                swipeDown = HomeAction.QuickSettings,
                emptyDoubleTap = HomeAction.LockScreen,
                repeatHome = HomeAction.OpenApp(AppTarget("com.example/.Main", "0")),
                returnPolicy = HomeReturn.MainPage,
                mainPage = 2,
                showToday = false,
                haptics = false,
            ),
            appLibrary = false,
            library = LibraryConfig(
                view = LibraryView.Grid,
                showSuggestions = false,
                showRecent = false,
                newApps = NewAppPlacement.LibraryOnly,
                categories = listOf(UserCategory("user-1", "Work")),
                assignments = mapOf("com.example/.Main#0" to "user-1"),
                pinned = listOf("com.example/.Main#0"),
                groupOrder = listOf("user-1"),
                gridOrder = listOf("user-1"),
                groupAppOrder = mapOf("user-1" to listOf("com.example/.Main#0")),
            ),
            hiddenMenuActions = setOf(MenuAction.RemoveApp, MenuAction.HideApp),
            hiddenApps = setOf("com.hidden/.App#0"),
            customLabels = mapOf("com.example/.Main#0" to "My App"),
            customIcons = mapOf("com.example/.Main#0" to 123456789L),
            dynamicColor = true,
            island = IslandPreferences(
                enabled = true,
                charging = true,
                timers = false,
                alwaysOn = true,
                blur = false,
                artworkTint = false,
                compactWidth = 180f,
                sideMargin = 16f,
                topOffset = 4f,
                collapseSeconds = 8f,
            ),
            onboardingDone = true,
        )

        val decoded = settingsFromJson(original.toJson())
        assertEquals(original, decoded)
    }

    @Test
    fun rejectsCorruptOrOversizedJsonAndClampsOutOfRangeValues() {
        assertNull(settingsFromJson(null))
        assertNull(settingsFromJson("not json"))
        assertNull(settingsFromJson("[1,2,3]"))
        assertNull(settingsFromJson("{" + "a".repeat(2 * 1024 * 1024 + 10) + "}"))

        val damaged = """
            {
              "textScale": 99.0,
              "pageTransition": "FutureTransition",
              "glassMode": "FutureGlass",
              "iconAppearance": "FutureLook",
              "dockSlots": 99,
              "homeBehavior": {
                "swipeUp": "main",
                "swipeDown": "unknown_action",
                "mainPage": -5
              },
              "customLabels": {
                "app1#0": "   ",
                "app2#0": "  Valid Name  "
              },
              "customIcons": {
                "app1#0": -1,
                "app2#0": 42
              }
            }
        """.trimIndent()
        val parsed = settingsFromJson(damaged)!!
        assertEquals(SettingsState.MAX_TEXT_SCALE, parsed.textScale)
        assertEquals(PageTransition.Default, parsed.pageTransition)
        assertEquals(SettingsState.DEFAULT_GLASS_MODE, parsed.glassMode)
        assertEquals(IconAppearance.Default, parsed.iconAppearance)
        assertEquals(5, parsed.dockSlots)
        assertEquals(HomeAction.None, parsed.homeBehavior.swipeUp)
        assertEquals(HomeAction.None, parsed.homeBehavior.swipeDown)
        assertEquals(0, parsed.homeBehavior.mainPage)
        assertEquals(mapOf("app2#0" to "Valid Name"), parsed.customLabels)
        assertEquals(mapOf("app2#0" to 42L), parsed.customIcons)
    }
}
