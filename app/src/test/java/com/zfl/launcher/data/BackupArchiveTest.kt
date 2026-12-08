package com.zfl.launcher.data

import com.zfl.launcher.settings.HomeAction
import com.zfl.launcher.settings.HomeBehavior
import com.zfl.launcher.settings.LauncherSettings
import com.zfl.launcher.settings.SettingsState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupArchiveTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun roundTripsLayoutSettingsIconsAndPhotosAndStripsDeadAppWidgets() = runBlocking {
        val srcIcons = temp.newFolder("src-icons")
        val srcWidgets = temp.newFolder("src-widgets")
        val appKey = "com.example/.Main#0"
        val iconFile = File(srcIcons, LauncherSettings.customIconFileName(appKey)).apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val photoWidgetId = "widget-photo-1"
        val photoFile = File(srcWidgets, WidgetPhotos.photoFileName(photoWidgetId)).apply {
            writeBytes(byteArrayOf(9, 8, 7, 6))
        }

        val stackWithDeadAppWidget = WidgetStack(
            id = "stack-1",
            size = WidgetSize.Medium,
            items = listOf(
                WidgetItem("w-clock", WidgetKind.Clock, WidgetSize.Medium),
                AppWidgetItem("aw-in-stack", 77, "com.other/.Widget", Span(4, 2)),
            ),
            current = 1,
        )
        val layout = LayoutData(
            pages = listOf(
                listOf(
                    AppItem(appKey),
                    FolderItem("folder-1", "Tools", listOf("com.a/.A#0", "com.b/.B#0")),
                    WidgetItem(photoWidgetId, WidgetKind.Photo, WidgetSize.Small, photo = 111L),
                    AppWidgetItem("aw-top", 88, "com.other/.TopWidget", Span(4, 2)),
                    stackWithDeadAppWidget,
                ),
            ),
            dock = listOf(AppItem("com.phone/.Dial#0")),
            today = listOf(WidgetItem("w-weather", WidgetKind.Weather, WidgetSize.Large)),
            grid = GridSpec(4, 6),
        )
        val settings = SettingsState(
            dockSlots = 5,
            homeBehavior = HomeBehavior(swipeDown = HomeAction.Notifications, emptyDoubleTap = HomeAction.LockScreen),
            customLabels = mapOf(appKey to "Custom"),
            customIcons = mapOf(appKey to 111L),
            hiddenApps = setOf("com.hidden/.App#0"),
        )

        val archiveBytes = ByteArrayOutputStream().use { out ->
            BackupArchive.writeBackup(
                output = out,
                appVersionName = "0.4.0",
                layout = layout,
                settings = settings,
                iconFileForKey = { key -> File(srcIcons, LauncherSettings.customIconFileName(key)) },
                widgetFileForId = { id -> File(srcWidgets, WidgetPhotos.photoFileName(id)) },
                nowMillis = 1_700_000_000_000L,
            )
            out.toByteArray()
        }

        val stagingDir = File(temp.root, "staging")
        val staged = BackupArchive.readBackup(ByteArrayInputStream(archiveBytes), stagingDir) { false }.getOrThrow()
        assertEquals(2, staged.preview.missingAppWidgets)
        assertEquals(1, staged.preview.manifest.stats.pages)
        assertEquals(1, staged.preview.manifest.stats.folders)
        assertEquals(1, staged.preview.manifest.stats.customIcons)
        assertEquals(1, staged.preview.manifest.stats.widgetPhotos)

        val destIcons = temp.newFolder("dest-icons")
        val staleIcon = File(destIcons, "stale.png").apply { writeBytes(byteArrayOf(0)) }
        val destWidgets = temp.newFolder("dest-widgets")
        val stalePhoto = File(destWidgets, "stale.jpg").apply { writeBytes(byteArrayOf(0)) }

        val order = mutableListOf<String>()
        var savedLayout: LayoutData? = null
        var savedSettings: SettingsState? = null

        BackupArchive.applyBackup(
            staged = staged,
            iconsDir = destIcons,
            widgetsDir = destWidgets,
            isAppWidgetAlive = { false },
            saveLayout = {
                order += "layout"
                savedLayout = it
            },
            saveSettings = {
                order += "settings"
                savedSettings = it
            },
            nowMillis = 2_000_000_000_000L,
        )

        assertEquals(listOf("layout", "settings"), order)
        assertFalse(staleIcon.exists())
        assertFalse(stalePhoto.exists())
        assertTrue(File(destIcons, iconFile.name).readBytes().contentEquals(iconFile.readBytes()))
        assertTrue(File(destWidgets, photoFile.name).readBytes().contentEquals(photoFile.readBytes()))

        val restoredLayout = savedLayout!!
        val restoredWidgets = restoredLayout.allPageWidgets()
        assertTrue(restoredWidgets.none { it is AppWidgetItem })
        // Stack had 1 built-in widget and 1 dead AppWidgetItem, so it unwraps cleanly to w-clock.
        assertTrue(restoredWidgets.any { it.id == "w-clock" })
        val restoredPhoto = restoredWidgets.filterIsInstance<WidgetItem>().first { it.id == photoWidgetId }
        val restoredSettings = checkNotNull(savedSettings)
        assertEquals(2_000_000_000_000L, restoredPhoto.photo)
        assertEquals(2_000_000_000_000L, restoredSettings.customIcons[appKey])
        assertEquals(HomeAction.Notifications, restoredSettings.homeBehavior.swipeDown)
        assertEquals(HomeAction.LockScreen, restoredSettings.homeBehavior.emptyDoubleTap)
        assertNull(restoredLayout.findWidget("aw-top"))
    }

    @Test
    fun rejectsZipSlipCorruptedManifestAndUnsupportedVersion() {
        val traversalBytes = zipOf(
            "manifest.json" to """{"formatVersion":1,"appVersionName":"0.4.0","createdAtMillis":1}""",
            "layout.json" to LayoutData.Empty.toJson(),
            "settings.json" to "{}",
            "icons/../../evil.png" to "bad",
        )
        val stage1 = File(temp.root, "stage1")
        val traversalResult = BackupArchive.readBackup(ByteArrayInputStream(traversalBytes), stage1)
        assertTrue(traversalResult.isFailure)
        assertFalse(stage1.exists())

        val futureVersionBytes = zipOf(
            "manifest.json" to """{"formatVersion":999,"appVersionName":"9.0.0","createdAtMillis":1}""",
            "layout.json" to LayoutData.Empty.toJson(),
            "settings.json" to "{}",
        )
        val stage2 = File(temp.root, "stage2")
        val futureResult = BackupArchive.readBackup(ByteArrayInputStream(futureVersionBytes), stage2)
        assertTrue(futureResult.exceptionOrNull() is UnsupportedBackupVersionException)
        assertFalse(stage2.exists())

        val missingLayoutBytes = zipOf(
            "manifest.json" to """{"formatVersion":1,"appVersionName":"0.4.0","createdAtMillis":1}""",
            "settings.json" to "{}",
        )
        val stage3 = File(temp.root, "stage3")
        assertTrue(BackupArchive.readBackup(ByteArrayInputStream(missingLayoutBytes), stage3).isFailure)
    }

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().use { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        out.toByteArray()
    }
}
