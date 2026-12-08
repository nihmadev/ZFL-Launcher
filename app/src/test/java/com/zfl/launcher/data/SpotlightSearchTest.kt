package com.zfl.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Collator
import java.util.Locale

class SpotlightSearchTest {

    private data class FakeApp(
        override val key: String,
        override val label: String,
    ) : SearchableApp

    private data class FakeShortcut(
        override val id: String,
        override val app: FakeApp,
        override val label: String,
        override val rank: Int = 0,
    ) : SearchableShortcut<FakeApp>

    private data class FakeSetting(
        override val id: String,
        override val title: String,
        override val keywords: List<String>,
        override val subtitle: String = "ZFL Settings",
    ) : SearchableSetting

    private val collator = Collator.getInstance(Locale.ENGLISH)

    private val browser = FakeApp("browser#0", "Browser")
    private val calculator = FakeApp("calc#0", "Calculator")
    private val phone = FakeApp("phone#0", "Телефон")
    private val hiddenNotes = FakeApp("notes#0", "Secret Notes")
    private val mathNamedApp = FakeApp("math#0", "2+2")
    private val substringMathApp = FakeApp("sub#0", "Game2+2Pro")

    private val shortcuts = listOf(
        FakeShortcut("s1", browser, "New Tab", rank = 0),
        FakeShortcut("s2", browser, "New Incognito Tab", rank = 1),
        FakeShortcut("s3", browser, "New Private Window", rank = 2),
        FakeShortcut("s4", browser, "New Bookmark", rank = 3),
        FakeShortcut("s5", browser, "New Download", rank = 4),
        FakeShortcut("s6", hiddenNotes, "New Secret Note", rank = 0),
    )

    private val settings = listOf(
        FakeSetting("Grid", "Screen Grid", listOf("сетка", "grid", "columns", "rows")),
        FakeSetting("Glass", "Glass & Blur", listOf("стекло", "размытие", "blur", "frosted")),
        FakeSetting("Icons", "Icons", listOf("иконки", "значки", "шрифт", "font", "size")),
        FakeSetting("Island", "Island", listOf("остров", "island", "music")),
        FakeSetting("Backup", "Backup & Restore", listOf("бэкап", "backup", "restore")),
    )

    @Test
    fun priorityOrderPlacesExactPrefixAppBeforeMathBeforeShortcutsAndSettings() {
        val results = rankSpotlight(
            query = "2+2",
            apps = listOf(mathNamedApp, substringMathApp, calculator),
            shortcuts = listOf(FakeShortcut("sc", calculator, "2+2 History")),
            settings = listOf(FakeSetting("S", "2+2 Setting", listOf("2+2"))),
            collator = collator,
        )

        assertEquals(
            listOf(
                SpotlightItem.App(mathNamedApp),
                SpotlightItem.Math("2+2", "4"),
                SpotlightItem.App(substringMathApp),
                SpotlightItem.Shortcut(FakeShortcut("sc", calculator, "2+2 History")),
                SpotlightItem.Setting(FakeSetting("S", "2+2 Setting", listOf("2+2"))),
            ),
            results,
        )
    }

    @Test
    fun hiddenAppsAndTheirShortcutsAreExcluded() {
        val results = rankSpotlight(
            query = "New",
            apps = listOf(browser, hiddenNotes),
            shortcuts = shortcuts,
            settings = settings,
            hiddenAppKeys = setOf(hiddenNotes.key),
            collator = collator,
        )

        val resultShortcuts = results.filterIsInstance<SpotlightItem.Shortcut<FakeApp, FakeShortcut>>()
        assertEquals(MAX_SPOTLIGHT_SHORTCUTS, resultShortcuts.size)
        assertTrue(resultShortcuts.none { it.shortcut.app.key == hiddenNotes.key })
        assertTrue(results.filterIsInstance<SpotlightItem.App<FakeApp>>().none { it.app.key == hiddenNotes.key })
    }

    @Test
    fun settingsMatchByLocalizedKeywordsAndEnglishTerms() {
        val blur = rankSpotlight("blur", listOf(browser), emptyList(), settings, collator = collator)
        assertEquals(listOf(SpotlightItem.Setting(settings[1])), blur)

        val grid = rankSpotlight("сетка", listOf(browser), emptyList(), settings, collator = collator)
        assertEquals(listOf(SpotlightItem.Setting(settings[0])), grid)

        val font = rankSpotlight("шрифт", listOf(browser), emptyList(), settings, collator = collator)
        assertEquals(listOf(SpotlightItem.Setting(settings[2])), font)

        val island = rankSpotlight("island", listOf(browser), emptyList(), settings, collator = collator)
        assertEquals(listOf(SpotlightItem.Setting(settings[3])), island)

        val backup = rankSpotlight("бэкап", listOf(browser), emptyList(), settings, collator = collator)
        assertEquals(listOf(SpotlightItem.Setting(settings[4])), backup)
    }

    @Test
    fun submitPrefersMathCopyWhenNoAppMatchesAndFallsBackCleanly() {
        val mathOnly = rankSpotlight("1450 * 0.85", listOf(browser, calculator), shortcuts, settings, collator = collator)
        assertEquals(SpotlightItem.Math("1450 * 0.85", "1232.5"), resolveSpotlightSubmit(mathOnly))

        val appAndShortcut = rankSpotlight("br", listOf(browser), shortcuts, settings, collator = collator)
        assertEquals(SpotlightItem.App(browser), resolveSpotlightSubmit(appAndShortcut))

        val shortcutOnly = rankSpotlight("incognito", listOf(browser), shortcuts, settings, collator = collator)
        assertEquals(SpotlightItem.Shortcut(shortcuts[1]), resolveSpotlightSubmit(shortcutOnly))

        val settingOnly = rankSpotlight("blur", listOf(browser), shortcuts, settings, collator = collator)
        assertEquals(SpotlightItem.Setting(settings[1]), resolveSpotlightSubmit(settingOnly))

        val empty = rankSpotlight("zzzzunknown", listOf(browser), shortcuts, settings, collator = collator)
        assertNull(resolveSpotlightSubmit(empty))
    }

    @Test
    fun librarySearchAppsKeepsAlphabeticalOrderAndTransliteration() {
        val all = searchApps(listOf(phone, calculator, browser), "", collator)
        assertEquals(listOf(browser, calculator, phone), all)

        val translit = searchApps(listOf(browser, phone), "tel", collator)
        assertEquals(listOf(phone), translit)
    }
}
