package com.zfl.launcher.settings

/**
 * Purpose: persist the interface appearance separately from app-icon artwork.
 * Invocation: Settings appearance selector and both Activity theme providers.
 * Contract: missing/unknown stored values follow the system; explicit modes ignore it.
 * Verification: pure host policy checks; device recreation/persistence acceptance is separate.
 */
enum class AppThemeMode {
    System, Light, Dark;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }

    companion object {
        fun fromStored(value: String?): AppThemeMode = entries.firstOrNull { it.name == value } ?: System
    }
}
