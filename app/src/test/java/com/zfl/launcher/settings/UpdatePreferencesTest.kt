package com.zfl.launcher.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdatePreferencesTest {
    @Test
    fun defaultsForInstallsAndBackupsFromBeforeUpdates() {
        assertEquals(UpdatePreferences(), UpdatePreferences.fromStored(emptyMap<String, Any>()))
        val old = settingsFromJson("""{"version":1,"showDock":false}""")!!
        assertEquals(UpdatePreferences(autoCheck = true, notify = true, wifiOnly = true, skippedVersion = null), old.updates)
    }

    @Test
    fun roundTripsThroughBackupJson() {
        val prefs = UpdatePreferences(autoCheck = false, notify = false, wifiOnly = false, skippedVersion = "0.5.0")
        val restored = settingsFromJson(SettingsState(updates = prefs).toJson())!!
        assertEquals(prefs, restored.updates)
        val none = settingsFromJson(SettingsState(updates = UpdatePreferences()).toJson())!!
        assertNull(none.updates.skippedVersion)
    }

    @Test
    fun invalidStoredValuesAreSanitized() {
        val json = """{"updates":{"autoCheck":"yes","notify":0,"wifiOnly":false,"skippedVersion":"not a version"}}"""
        val parsed = settingsFromJson(json)!!.updates
        assertEquals(UpdatePreferences(autoCheck = true, notify = true, wifiOnly = false, skippedVersion = null), parsed)
        val stored = UpdatePreferences.fromStored(mapOf(UpdatePreferences.SKIPPED to "v0.4.0", UpdatePreferences.WIFI_ONLY to "x"))
        assertEquals(UpdatePreferences(skippedVersion = "v0.4.0"), stored)
    }
}
