package com.launcher.app

import com.launcher.app.data.backup.BackupData
import com.launcher.app.data.backup.BackupManager
import com.launcher.app.data.local.CustomCommandEntity
import com.launcher.app.data.local.NotificationFilterRuleEntity
import com.launcher.app.data.local.VipAppEntity
import com.launcher.app.data.prefs.FontScalePreset
import com.launcher.app.data.prefs.LauncherUserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupManagerTest {

    @Test
    fun roundTripSerialization_preservesAllFields() {
        val original = BackupData(
            schemaVersion = BackupManager.SCHEMA_VERSION,
            vipApps = listOf(
                VipAppEntity("com.whatsapp", "com.whatsapp.Main", 0),
                VipAppEntity("com.spotify.music", "com.spotify.Main", 1)
            ),
            customCommands = listOf(
                CustomCommandEntity(0, "gh", "GitHub", "https://github.com/search?q={query}", true),
                CustomCommandEntity(0, "g", "Google", "https://www.google.com/search?q={query}", true)
            ),
            notificationFilterRules = listOf(
                NotificationFilterRuleEntity(0, "com.shopee.id", "Promo", autoDismiss = true, isEnabled = true),
                NotificationFilterRuleEntity(0, null, "berjalan di latar belakang", autoDismiss = false, isEnabled = true)
            ),
            preferences = LauncherUserPreferences(
                autoFocusTerminalKeyboard = false,
                glassOpacity = 0.75f,
                showAppIconsOnHome = false,
                fontScalePreset = FontScalePreset.LARGE
            )
        )

        val json = BackupManager.serialize(original)
        val restored = BackupManager.deserialize(json).getOrThrow()

        assertEquals(BackupManager.SCHEMA_VERSION, restored.schemaVersion)
        assertEquals(2, restored.vipApps.size)
        assertEquals("com.whatsapp", restored.vipApps[0].packageName)
        assertEquals("com.spotify.music", restored.vipApps[1].packageName)
        assertEquals(2, restored.customCommands.size)
        assertEquals("gh", restored.customCommands[0].prefix)
        assertEquals(2, restored.notificationFilterRules.size)
        assertNull(restored.notificationFilterRules[1].packageName)
        assertEquals("berjalan di latar belakang", restored.notificationFilterRules[1].keyword)
        assertEquals(false, restored.preferences.autoFocusTerminalKeyboard)
        assertEquals(0.75f, restored.preferences.glassOpacity, 0.01f)
        assertEquals(false, restored.preferences.showAppIconsOnHome)
        assertEquals(FontScalePreset.LARGE, restored.preferences.fontScalePreset)
    }

    @Test
    fun defensiveImport_rejectsMalformedAndUnsupportedSchemas() {
        assertTrue(BackupManager.deserialize("").isFailure)
        assertTrue(BackupManager.deserialize("{not valid json").isFailure)
        assertTrue(BackupManager.deserialize("""{"vipApps": []}""").isFailure)
        assertTrue(BackupManager.deserialize("""{"schemaVersion": 99}""").isFailure)
    }
}
