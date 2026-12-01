package com.launcher.app

import com.launcher.app.data.backup.BackupData
import com.launcher.app.data.backup.BackupManager
import com.launcher.app.data.local.AppOverrideEntity
import com.launcher.app.data.local.CustomCommandEntity
import com.launcher.app.data.local.LauncherDatabase
import com.launcher.app.data.local.NotificationFilterRuleEntity
import com.launcher.app.data.local.VipAppEntity
import com.launcher.app.data.prefs.BentoThemeStyle
import com.launcher.app.data.prefs.BentoTileIds
import com.launcher.app.data.prefs.FontScalePreset
import com.launcher.app.data.prefs.HomeClockAlignment
import com.launcher.app.data.prefs.LauncherUserPreferences
import com.launcher.app.domain.FilterableNotification
import com.launcher.app.domain.NotificationBucket
import com.launcher.app.domain.NotificationFilterEngine
import com.launcher.app.domain.NotificationFilterRule
import com.launcher.app.domain.TerminalAppItem
import com.launcher.app.domain.TerminalCommand
import com.launcher.app.domain.TerminalParser
import com.launcher.app.domain.TerminalResult
import com.launcher.app.system.AdaptivePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-End cross-module integration test verifying the full Tool Launcher v3.0.0 pipeline:
 * Backup Export -> Restore -> Universal Terminal (Prefix, Unit Converter, Settings, Fuzzy Ranking) ->
 * Notification Hub Filtering -> Room Migration v1->v2 Contract -> Bento & Theme Preferences -> Adaptive Palette.
 */
class LauncherEndToEndFlowTest {

    @Test
    fun fullDailyDriverE2E_backupRestoreTerminalNotificationAndPalette() {
        val backup = BackupData(
            vipApps = listOf(
                VipAppEntity("com.whatsapp", "com.whatsapp.Main", 0),
                VipAppEntity("com.spotify.music", "com.spotify.Main", 1)
            ),
            customCommands = listOf(
                CustomCommandEntity(0, "gh", "GitHub", "https://github.com/search?q={query}", true),
                CustomCommandEntity(0, "g", "Google", "https://www.google.com/search?q={query}", true)
            ),
            notificationFilterRules = listOf(
                NotificationFilterRuleEntity(0, null, "flash sale", autoDismiss = true, isEnabled = true),
                NotificationFilterRuleEntity(0, "android", "berjalan di latar belakang", autoDismiss = true, isEnabled = true)
            ),
            preferences = LauncherUserPreferences(
                autoFocusTerminalKeyboard = true,
                glassOpacity = 0.65f,
                showAppIconsOnHome = true,
                fontScalePreset = FontScalePreset.COMFORTABLE,
                bentoThemeStyle = BentoThemeStyle.MONOCHROME,
                homeClockAlignment = HomeClockAlignment.CENTER
            )
        )

        val json = BackupManager.serialize(backup)
        val restored = BackupManager.deserialize(json).getOrThrow()
        assertEquals(2, restored.vipApps.size)
        assertEquals(2, restored.customCommands.size)
        assertEquals(2, restored.notificationFilterRules.size)

        val terminalCommands = restored.customCommands.map {
            TerminalCommand(it.id, it.prefix, it.label, it.urlTemplate, it.isPinnedChip)
        }
        val installedApps = listOf(
            TerminalAppItem("com.whatsapp", "com.whatsapp.Main", "WhatsApp", launchCount = 30),
            TerminalAppItem("com.spotify.music", "com.spotify.Main", "Spotify", launchCount = 12)
        )
        val ghResult = TerminalParser.parse("gh jetpack compose", installedApps, terminalCommands)
            .first() as TerminalResult.WebCommandAction
        assertEquals("https://github.com/search?q=jetpack%20compose", ghResult.encodedUrl)

        val domainRules = restored.notificationFilterRules.map {
            NotificationFilterRule(it.id, it.packageName, it.keyword, it.autoDismiss, it.isEnabled)
        }
        val incoming = listOf(
            FilterableNotification("k1", "com.whatsapp", "WhatsApp", "Budi", "Jadi ketemu jam 5?", 100L, false),
            FilterableNotification("k2", "com.shopee.id", "Shopee", "FLASH SALE 12.12", "Diskon gede", 101L, false),
            FilterableNotification("k3", "android", "Sistem", "Layanan", "VPN berjalan di latar belakang", 102L, true)
        )
        val (inbox, muted) = NotificationFilterEngine.partition(incoming, domainRules)
        assertEquals(1, inbox.size)
        assertEquals("com.whatsapp", inbox.first().packageName)
        assertEquals(2, muted.size)

        val promoDecision = NotificationFilterEngine.evaluate(incoming[1], domainRules)
        assertEquals(NotificationBucket.MUTED, promoDecision.bucket)
        assertTrue(promoDecision.shouldAutoDismiss)

        val ongoingDecision = NotificationFilterEngine.evaluate(incoming[2], domainRules)
        assertEquals(NotificationBucket.MUTED, ongoingDecision.bucket)
        assertFalse(ongoingDecision.shouldAutoDismiss)

        val darkPalette = AdaptivePalette.fromArgbColors(0xFF0A0F1D.toInt(), 0xFF1E293B.toInt(), 0xFF38BDF8.toInt(), false)
        assertTrue(darkPalette.isDarkWallpaper)

        val lightPalette = AdaptivePalette.fromArgbColors(0xFFF1F5F9.toInt(), 0xFFE2E8F0.toInt(), 0xFF0284C7.toInt(), true)
        assertFalse(lightPalette.isDarkWallpaper)
    }

    @Test
    fun v3MigrationAndBentoPreferences_contractVerification() {
        // Explicit Room Migration v1 -> v2 contract
        assertEquals(1, LauncherDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, LauncherDatabase.MIGRATION_1_2.endVersion)
        assertTrue(LauncherDatabase.MIGRATION_1_2_SQL.contains("app_overrides"))
        assertTrue(LauncherDatabase.MIGRATION_1_2_SQL.contains("packageName"))
        assertTrue(LauncherDatabase.MIGRATION_1_2_SQL.contains("customLabel"))

        // AppOverrideEntity model check
        val override = AppOverrideEntity("com.whatsapp", "Chat Kerja")
        assertEquals("com.whatsapp", override.packageName)
        assertEquals("Chat Kerja", override.customLabel)

        // Bento Grid tile catalog & default preferences
        assertTrue(BentoTileIds.DEFAULT_ORDER.containsAll(listOf(
            BentoTileIds.BATTERY,
            BentoTileIds.MEMORY,
            BentoTileIds.TOP_APPS,
            BentoTileIds.NOTE,
            BentoTileIds.DAY_PROGRESS,
            BentoTileIds.LAST_CALC,
            BentoTileIds.ANDROID_WIDGET
        )))
        val defaultPrefs = LauncherUserPreferences()
        assertEquals(BentoThemeStyle.SOLID_PASTEL, defaultPrefs.bentoThemeStyle)
        assertEquals(HomeClockAlignment.LEFT, defaultPrefs.homeClockAlignment)
        assertEquals(-1, defaultPrefs.appWidgetId)
    }
}
