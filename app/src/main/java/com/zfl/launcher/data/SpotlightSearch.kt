package com.zfl.launcher.data

import java.text.Collator
import java.util.Locale

/** Minimal app contract required by Spotlight search and ranking. */
interface SearchableApp {
    val key: String
    val label: String
}

/** Minimal app-shortcut contract required by Spotlight search and ranking. */
interface SearchableShortcut<out A : SearchableApp> {
    val id: String
    val app: A
    val label: String
    val rank: Int
}

/** Minimal ZFL settings contract required by Spotlight search and ranking. */
interface SearchableSetting {
    val id: String
    val title: String
    val subtitle: String
    val keywords: List<String>
}

/** Unified result model for [com.zfl.launcher.SearchMode.Spotlight]. */
sealed interface SpotlightItem<out A : SearchableApp, out S : SearchableShortcut<A>, out T : SearchableSetting> {
    val stableKey: String

    data class App<out A : SearchableApp>(val app: A) : SpotlightItem<A, Nothing, Nothing> {
        override val stableKey: String = "app:${app.key}"
    }

    data class Math(val expression: String, val result: String) : SpotlightItem<Nothing, Nothing, Nothing> {
        override val stableKey: String = "math:$expression"
    }

    data class Shortcut<out A : SearchableApp, out S : SearchableShortcut<A>>(
        val shortcut: S,
    ) : SpotlightItem<A, S, Nothing> {
        override val stableKey: String = "shortcut:${shortcut.id}"
    }

    data class Setting<out T : SearchableSetting>(val setting: T) : SpotlightItem<Nothing, Nothing, T> {
        override val stableKey: String = "setting:${setting.id}"
    }
}

/**
 * Apps matching [query], best first: exact match, label prefix, word prefix, then substring.
 * An empty query returns every app A–Z. Used directly by App Library search.
 */
fun <A : SearchableApp> searchApps(
    apps: List<A>,
    query: String,
    collator: Collator = Collator.getInstance(),
): List<A> {
    val sorted = apps.sortedWith(compareBy<A, String>(collator) { it.label }.thenBy { it.key })
    val q = query.trim().lowercase(Locale.getDefault())
    if (q.isEmpty()) return sorted
    return sorted
        .mapNotNull { app ->
            val rank = matchRank(app.label, q)
            if (rank == Int.MAX_VALUE) null else rank to app
        }
        .sortedBy { it.first }
        .map { it.second }
}

/**
 * Pure Spotlight ranking and merging across apps, calculator, app shortcuts, and ZFL settings.
 *
 * Priority order:
 * 1. Exact / prefix / word-prefix app matches
 * 2. Calculator evaluation result (when [query] is a valid arithmetic expression)
 * 3. Substring app matches
 * 4. App shortcuts (excluding [hiddenAppKeys], capped at [maxShortcuts])
 * 5. ZFL settings sections (capped at [maxSettings])
 */
fun <A : SearchableApp, S : SearchableShortcut<A>, T : SearchableSetting> rankSpotlight(
    query: String,
    apps: List<A>,
    shortcuts: List<S>,
    settings: List<T>,
    hiddenAppKeys: Set<String> = emptySet(),
    mathResult: String? = MathEvaluator.evaluate(query),
    maxApps: Int = MAX_SPOTLIGHT_APPS,
    maxShortcuts: Int = MAX_SPOTLIGHT_SHORTCUTS,
    maxSettings: Int = MAX_SPOTLIGHT_SETTINGS,
    collator: Collator = Collator.getInstance(),
): List<SpotlightItem<A, S, T>> {
    val trimmed = query.trim()
    val q = trimmed.lowercase(Locale.getDefault())
    if (q.isEmpty()) return emptyList()

    val visible = apps.filter { it.key !in hiddenAppKeys }
        .sortedWith(compareBy<A, String>(collator) { it.label }.thenBy { it.key })

    val rankedApps = visible.mapNotNull { app ->
        val rank = matchRank(app.label, q)
        if (rank == Int.MAX_VALUE) null else rank to app
    }.sortedBy { it.first }

    val primaryApps = rankedApps.filter { it.first <= WORD_PREFIX_RANK }.take(maxApps)
    val remainingAppBudget = (maxApps - primaryApps.size).coerceAtLeast(0)
    val secondaryApps = rankedApps.filter { it.first > WORD_PREFIX_RANK }.take(remainingAppBudget)

    val rankedShortcuts = shortcuts
        .asSequence()
        .filter { it.app.key !in hiddenAppKeys }
        .mapNotNull { entry ->
            val labelRank = matchRank(entry.label, q)
            val combinedRank = if (labelRank == Int.MAX_VALUE) {
                val appAndShortcutRank = matchRank("${entry.app.label} ${entry.label}", q)
                if (appAndShortcutRank == Int.MAX_VALUE) Int.MAX_VALUE else appAndShortcutRank + COMBINED_PENALTY
            } else {
                labelRank
            }
            if (combinedRank == Int.MAX_VALUE) null else combinedRank to entry
        }
        .sortedWith(
            compareBy<Pair<Int, S>> { it.first }
                .thenBy { it.second.rank }
                .thenBy(collator) { it.second.label }
                .thenBy { it.second.id }
        )
        .take(maxShortcuts)
        .map { it.second }
        .toList()

    val rankedSettings = settings
        .asSequence()
        .mapNotNull { entry ->
            val titleRank = matchRank(entry.title, q)
            val keywordRank = entry.keywords.minOfOrNull { kw ->
                val r = matchRank(kw, q)
                if (r == Int.MAX_VALUE) Int.MAX_VALUE else r + KEYWORD_PENALTY
            } ?: Int.MAX_VALUE
            val best = minOf(titleRank, keywordRank)
            if (best == Int.MAX_VALUE) null else best to entry
        }
        .sortedWith(
            compareBy<Pair<Int, T>> { it.first }
                .thenBy(collator) { it.second.title }
                .thenBy { it.second.id }
        )
        .take(maxSettings)
        .map { it.second }
        .toList()

    return buildList {
        primaryApps.forEach { add(SpotlightItem.App(it.second)) }
        if (mathResult != null) add(SpotlightItem.Math(trimmed, mathResult))
        secondaryApps.forEach { add(SpotlightItem.App(it.second)) }
        rankedShortcuts.forEach { add(SpotlightItem.Shortcut(it)) }
        rankedSettings.forEach { add(SpotlightItem.Setting(it)) }
    }
}

/**
 * Selects the action to execute when the user submits the Spotlight query (IME Search / Enter).
 * Returns `null` when nothing matched locally and Spotlight should fall back to web search.
 */
fun <A : SearchableApp, S : SearchableShortcut<A>, T : SearchableSetting> resolveSpotlightSubmit(
    items: List<SpotlightItem<A, S, T>>,
): SpotlightItem<A, S, T>? = items.firstOrNull()

private fun matchRank(candidate: String, lowerQuery: String): Int {
    val normalized = candidate.trim().lowercase(Locale.getDefault())
    if (normalized.isEmpty()) return Int.MAX_VALUE
    return minOf(rankSingle(normalized, lowerQuery), rankSingle(transliterate(normalized), lowerQuery))
}

private fun rankSingle(text: String, query: String): Int = when {
    text == query -> EXACT_RANK
    text.startsWith(query) -> PREFIX_RANK
    text.split(' ', '-', '.', '_', '&', '/').any { it.startsWith(query) } -> WORD_PREFIX_RANK
    query in text -> SUBSTRING_RANK
    else -> Int.MAX_VALUE
}

private val CyrillicToLatin: Map<Char, String> = mapOf(
    'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e", 'ж' to "zh",
    'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o",
    'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts",
    'ч' to "ch", 'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
)

/** Lower-case Cyrillic -> Latin, other characters unchanged. */
internal fun transliterate(text: String): String = buildString(text.length) {
    text.forEach { c -> append(CyrillicToLatin[c] ?: c.toString()) }
}

private const val EXACT_RANK = 0
private const val PREFIX_RANK = 1
private const val WORD_PREFIX_RANK = 2
private const val SUBSTRING_RANK = 3
private const val KEYWORD_PENALTY = 1
private const val COMBINED_PENALTY = 4

const val MAX_SPOTLIGHT_APPS = 6
const val MAX_SPOTLIGHT_SHORTCUTS = 4
const val MAX_SPOTLIGHT_SETTINGS = 4
