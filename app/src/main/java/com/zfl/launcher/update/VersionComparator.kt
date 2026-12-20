package com.zfl.launcher.update

/**
 * A release version such as `0.10.0` or `1.2.0-beta.1`, compared like semver: numeric
 * components first (missing ones count as 0, so `1.2` == `1.2.0`), then a version with a
 * suffix is lower than the same version without one (`1.0.0-beta` < `1.0.0`).
 */
data class AppVersion(val numbers: List<Int>, val suffix: String?) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        val length = maxOf(numbers.size, other.numbers.size)
        for (i in 0 until length) {
            val diff = numbers.getOrElse(i) { 0 }.compareTo(other.numbers.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return when {
            suffix == other.suffix -> 0
            suffix == null -> 1
            other.suffix == null -> -1
            else -> compareSuffixes(suffix, other.suffix)
        }
    }

    override fun toString(): String = numbers.joinToString(".") + (suffix?.let { "-$it" } ?: "")

    companion object {
        private const val MAX_LENGTH = 64
        private const val MAX_COMPONENTS = 4
        private const val MAX_COMPONENT = 1_000_000
        private val PATTERN = Regex("^(\\d{1,7}(?:\\.\\d{1,7}){0,3})(?:-([0-9A-Za-z][0-9A-Za-z.-]{0,31}))?$")

        /** Parses `0.5.0`, `v0.5.0` or `0.5.0-beta`; null for anything else (empty, garbage, too long). */
        fun parse(raw: String?): AppVersion? {
            val text = raw?.trim()?.removePrefix("v")?.removePrefix("V") ?: return null
            if (text.length > MAX_LENGTH) return null
            val match = PATTERN.matchEntire(text) ?: return null
            val numbers = match.groupValues[1].split('.').map { it.toIntOrNull() ?: return null }
            if (numbers.size > MAX_COMPONENTS || numbers.any { it > MAX_COMPONENT }) return null
            return AppVersion(numbers, match.groupValues[2].ifEmpty { null })
        }

        /** Dot-separated identifiers: numeric ones numerically and below alphanumeric ones, like semver. */
        private fun compareSuffixes(a: String, b: String): Int {
            val left = a.split('.')
            val right = b.split('.')
            for (i in 0 until minOf(left.size, right.size)) {
                val x = left[i]
                val y = right[i]
                val xn = x.toIntOrNull()
                val yn = y.toIntOrNull()
                val diff = when {
                    xn != null && yn != null -> xn.compareTo(yn)
                    xn != null -> -1
                    yn != null -> 1
                    else -> x.compareTo(y)
                }
                if (diff != 0) return diff
            }
            return left.size.compareTo(right.size)
        }
    }
}

/** Version ordering used by the updater. */
object VersionComparator {
    /** Negative, zero or positive like [Comparator]; null when either side is not a version. */
    fun compare(a: String?, b: String?): Int? {
        val left = AppVersion.parse(a) ?: return null
        val right = AppVersion.parse(b) ?: return null
        return left.compareTo(right)
    }

    /** Whether [candidate] is a strictly newer version than [current]; false when either is unreadable. */
    fun isNewer(candidate: String?, current: String?): Boolean = (compare(candidate, current) ?: 0) > 0
}
