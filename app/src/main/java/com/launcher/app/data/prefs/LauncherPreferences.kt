package com.launcher.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.launcherDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "launcher_settings"
)

enum class FontScalePreset(val label: String, val scale: Float) {
    COMPACT("Ringkas", 0.92f),
    COMFORTABLE("Nyaman", 1.0f),
    LARGE("Besar", 1.12f);

    companion object {
        fun fromName(name: String?): FontScalePreset {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: COMFORTABLE
        }
    }
}

data class LauncherUserPreferences(
    val autoFocusTerminalKeyboard: Boolean = true,
    val glassOpacity: Float = 0.62f,
    val showAppIconsOnHome: Boolean = true,
    val fontScalePreset: FontScalePreset = FontScalePreset.COMFORTABLE,
    val hiddenPackages: Set<String> = emptySet(),
    val quickNote: String = "",
    val lastCalcResult: String = ""
)

class LauncherPreferences(context: Context) {

    private val dataStore = context.applicationContext.launcherDataStore

    private object Keys {
        val AUTO_FOCUS_TERMINAL = booleanPreferencesKey("auto_focus_terminal_keyboard")
        val GLASS_OPACITY = floatPreferencesKey("glass_opacity")
        val SHOW_APP_ICONS_ON_HOME = booleanPreferencesKey("show_app_icons_on_home")
        val FONT_SCALE_PRESET = stringPreferencesKey("font_scale_preset")
        val HIDDEN_PACKAGES = stringSetPreferencesKey("hidden_packages")
        val QUICK_NOTE = stringPreferencesKey("quick_note")
        val LAST_CALC_RESULT = stringPreferencesKey("last_calc_result")
    }

    val preferencesFlow: Flow<LauncherUserPreferences> = dataStore.data.map { prefs ->
        LauncherUserPreferences(
            autoFocusTerminalKeyboard = prefs[Keys.AUTO_FOCUS_TERMINAL] ?: true,
            glassOpacity = (prefs[Keys.GLASS_OPACITY] ?: 0.62f).coerceIn(0.35f, 0.88f),
            showAppIconsOnHome = prefs[Keys.SHOW_APP_ICONS_ON_HOME] ?: true,
            fontScalePreset = FontScalePreset.fromName(prefs[Keys.FONT_SCALE_PRESET]),
            hiddenPackages = prefs[Keys.HIDDEN_PACKAGES] ?: emptySet(),
            quickNote = prefs[Keys.QUICK_NOTE] ?: "",
            lastCalcResult = prefs[Keys.LAST_CALC_RESULT] ?: ""
        )
    }

    suspend fun getSnapshot(): LauncherUserPreferences = preferencesFlow.first()

    suspend fun setAutoFocusTerminalKeyboard(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_FOCUS_TERMINAL] = enabled }
    }

    suspend fun setGlassOpacity(opacity: Float) {
        dataStore.edit { it[Keys.GLASS_OPACITY] = opacity.coerceIn(0.35f, 0.88f) }
    }

    suspend fun setShowAppIconsOnHome(show: Boolean) {
        dataStore.edit { it[Keys.SHOW_APP_ICONS_ON_HOME] = show }
    }

    suspend fun setFontScalePreset(preset: FontScalePreset) {
        dataStore.edit { it[Keys.FONT_SCALE_PRESET] = preset.name }
    }

    suspend fun hidePackage(packageName: String) {
        dataStore.edit { prefs ->
            val next = (prefs[Keys.HIDDEN_PACKAGES] ?: emptySet()) + packageName
            prefs[Keys.HIDDEN_PACKAGES] = next
        }
    }

    suspend fun unhidePackage(packageName: String) {
        dataStore.edit { prefs ->
            val next = (prefs[Keys.HIDDEN_PACKAGES] ?: emptySet()) - packageName
            prefs[Keys.HIDDEN_PACKAGES] = next
        }
    }

    suspend fun setQuickNote(note: String) {
        dataStore.edit { it[Keys.QUICK_NOTE] = note }
    }

    suspend fun setLastCalcResult(result: String) {
        dataStore.edit { it[Keys.LAST_CALC_RESULT] = result }
    }

    suspend fun applyAll(prefs: LauncherUserPreferences) {
        dataStore.edit {
            it[Keys.AUTO_FOCUS_TERMINAL] = prefs.autoFocusTerminalKeyboard
            it[Keys.GLASS_OPACITY] = prefs.glassOpacity.coerceIn(0.35f, 0.88f)
            it[Keys.SHOW_APP_ICONS_ON_HOME] = prefs.showAppIconsOnHome
            it[Keys.FONT_SCALE_PRESET] = prefs.fontScalePreset.name
            if (prefs.hiddenPackages.isNotEmpty()) {
                it[Keys.HIDDEN_PACKAGES] = prefs.hiddenPackages
            }
        }
    }
}
