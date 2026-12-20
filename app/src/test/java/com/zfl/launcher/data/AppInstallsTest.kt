package com.zfl.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Install placeholders: phases, keys, and handing the slot to the installed app. */
class AppInstallsTest {
    private val pending = pendingAppKey("com.new", "0")
    private val real = "com.new/com.new.Main#0"

    /** What [syncedWith] does with the installed apps and the sessions in progress. */
    private fun LayoutData.sync(
        installed: List<String>,
        installing: List<String> = emptyList(),
        newApps: NewAppPlacement = NewAppPlacement.HomeAndLibrary,
    ): LayoutData = promotePendingApps(installed)
        .reconcile(installed + pendingAppKeys(installing, installed), newApps = newApps)

    private val settled = LayoutData(pages = listOf(listOf(AppItem("a/A#0"))), dock = listOf(AppItem("b/B#0")))
        .reconcile(listOf("a/A#0", "b/B#0"))
    private val base = listOf("a/A#0", "b/B#0")

    @Test
    fun phasesFollowThePlatformProgress() {
        assertEquals(InstallPhase.Waiting, installPhase(0f, active = false, finished = false))
        assertEquals(InstallPhase.Loading, installPhase(0f, active = true, finished = false))
        // Between two writes: still loading, not back to waiting.
        assertEquals(InstallPhase.Loading, installPhase(0.3f, active = false, finished = false))
        assertEquals(InstallPhase.Installing, installPhase(INSTALLING_FROM, active = true, finished = false))
        assertEquals(InstallPhase.Done, installPhase(1f, active = false, finished = true))
    }

    @Test
    fun pendingKeysLookLikeAppKeys() {
        assertTrue(isPendingAppKey(pending))
        assertFalse(isPendingAppKey(real))
        assertEquals("0", userOf(pending))
        assertEquals(installKeyOf(real), installKeyOf(pending))
        assertEquals(badgeKey("com.new", "0"), installKeyOf(pending))
    }

    @Test
    fun updatesOfInstalledAppsGetNoPlaceholder() {
        val updating = pendingAppKey("a", "0")
        assertEquals(listOf(pending), pendingAppKeys(listOf(updating, pending, pending), base))
        // Another profile is another install.
        assertEquals(listOf(pendingAppKey("a", "10")), pendingAppKeys(listOf(pendingAppKey("a", "10")), base))
    }

    @Test
    fun placeholderAppearsLikeANewInstallAndGoesWithItsSession() {
        val downloading = settled.sync(base, listOf(pending))
        assertEquals(AppItem(pending), downloading.pages.last().last())
        val cancelled = downloading.sync(base)
        assertFalse(pending in cancelled.allAppKeys())
        assertFalse(pending in cancelled.known.orEmpty())
    }

    @Test
    fun installedAppTakesThePlaceholderSlot() {
        val downloading = settled.sync(base, listOf(pending))
        // The user moved it into the dock while it was loading.
        val moved = downloading.move(AppItem(pending), DropPosition.Dock(0)) { "Folder" }
        assertEquals(AppItem(pending), moved.dock.first())
        // The app arrives while the finished session still lingers.
        val installed = moved.sync(base + real, listOf(pending))
        assertEquals(AppItem(real), installed.dock.first())
        assertEquals(1, installed.allAppKeys().count { installKeyOf(it) == installKeyOf(real) })
        assertTrue(installed.allAppKeys().none(::isPendingAppKey))
    }

    @Test
    fun placeholderKeepsItsCell() {
        val downloading = settled.sync(base, listOf(pending)).let { it.copy(cells = it.cells + (pending to 7)) }
        val installed = downloading.sync(base + real)
        assertEquals(7, installed.cells[real])
        assertFalse(pending in installed.cells)
    }

    @Test
    fun libraryOnlyKeepsPlaceholderAndAppOffTheHomeScreen() {
        val downloading = settled.sync(base, listOf(pending), NewAppPlacement.LibraryOnly)
        assertFalse(pending in downloading.allAppKeys())
        val installed = downloading.sync(base + real, newApps = NewAppPlacement.LibraryOnly)
        assertFalse(real in installed.allAppKeys())
        assertTrue(real in installed.removed)
    }

    @Test
    fun onlyOneActivityTakesTheSlot() {
        val second = "com.new/com.new.Second#0"
        val downloading = settled.sync(base, listOf(pending))
        val installed = downloading.sync(base + real + second)
        assertEquals(AppItem(real), downloading.promotePendingApps(base + real + second).pages.last().last())
        assertTrue(real in installed.allAppKeys() && second in installed.allAppKeys())
    }
}
