package com.zfl.launcher.settings

import android.content.SharedPreferences
import com.zfl.launcher.update.AppVersion

/** Software Update options. Check times, ETags and the last notified version live in the updater's own store. */
data class UpdatePreferences(
    /** A background check about once a day. */
    val autoCheck: Boolean = true,
    /** One notification when a new version is found. */
    val notify: Boolean = true,
    /** Download only on unmetered networks (Wi-Fi); background checks wait for one too. */
    val wifiOnly: Boolean = true,
    /** A version the user chose to skip: no notification and no badge for it. */
    val skippedVersion: String? = null,
) {
    /** Drops a skipped version that is not a version (old or hand-edited data). */
    fun sanitized(): UpdatePreferences =
        if (skippedVersion != null && AppVersion.parse(skippedVersion) == null) copy(skippedVersion = null) else this

    companion object {
        internal const val AUTO_CHECK = "update_auto_check"
        internal const val NOTIFY = "update_notify"
        internal const val WIFI_ONLY = "update_wifi_only"
        internal const val SKIPPED = "update_skipped_version"

        /** Missing keys (installs from before updates existed) take the defaults. */
        fun fromStored(values: Map<String, *>): UpdatePreferences {
            val d = UpdatePreferences()
            return UpdatePreferences(
                autoCheck = values[AUTO_CHECK] as? Boolean ?: d.autoCheck,
                notify = values[NOTIFY] as? Boolean ?: d.notify,
                wifiOnly = values[WIFI_ONLY] as? Boolean ?: d.wifiOnly,
                skippedVersion = values[SKIPPED] as? String,
            ).sanitized()
        }
    }
}

internal fun SharedPreferences.Editor.putUpdates(value: UpdatePreferences) {
    putBoolean(UpdatePreferences.AUTO_CHECK, value.autoCheck)
    putBoolean(UpdatePreferences.NOTIFY, value.notify)
    putBoolean(UpdatePreferences.WIFI_ONLY, value.wifiOnly)
    value.skippedVersion?.let { putString(UpdatePreferences.SKIPPED, it) } ?: remove(UpdatePreferences.SKIPPED)
}
