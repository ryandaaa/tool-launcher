package com.launcher.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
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

enum class BentoThemeStyle(val label: String) {
    SOLID_PASTEL("Pastel"),
    MONOCHROME("Monokrom"),
    TRANSLUCENT("Bening 15%");

    companion object {
        fun fromName(name: String?): BentoThemeStyle {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SOLID_PASTEL
        }
    }
}

enum class HomeClockAlignment(val label: String) {
    LEFT("Kiri"),
    CENTER("Tengah");

    companion object {
        fun fromName(name: String?): HomeClockAlignment {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: LEFT
        }
    }
}

object BentoTileIds {
    const val BATTERY = "battery"
    const val MEMORY = "memory"
    const val TOP_APPS = "top_apps"
    const val NOTE = "note"
    const val DAY_PROGRESS = "day_progress"
    const val LAST_CALC = "last_calc"
    const val ANDROID_WIDGET = "android_widget"

    val DEFAULT_ORDER = listOf(BATTERY, MEMORY, TOP_APPS, NOTE, DAY_PROGRESS, LAST_CALC, ANDROID_WIDGET)

    fun labelFor(id: String): String = when (id) {
        BATTERY -> "Baterai & Suhu"
        MEMORY -> "RAM & Penyimpanan"
        TOP_APPS -> "Top 4 Aplikasi"
        NOTE -> "Catatan Kilat"
        DAY_PROGRESS -> "Progress Hari"
        LAST_CALC -> "Hasil Kalkulator"
        ANDROID_WIDGET -> "Widget Android Asli"
        else -> id
    }
}

data class LauncherUserPreferences(
    val autoFocusTerminalKeyboard: Boolean = true,
    val glassOpacity: Float = 0.62f,
    val showAppIconsOnHome: Boolean = true,
    val fontScalePreset: FontScalePreset = FontScalePreset.COMFORTABLE,
    val bentoThemeStyle: BentoThemeStyle = BentoThemeStyle.SOLID_PASTEL,
    val homeClockAlignment: HomeClockAlignment = HomeClockAlignment.LEFT,
    val hiddenPackages: Set<String> = emptySet(),
    val quickNote: String = "",
    val lastCalcResult: String = "",
    val bentoOrder: List<String> = BentoTileIds.DEFAULT_ORDER,
    val disabledBentoTiles: Set<String> = emptySet(),
    val appWidgetId: Int = -1,
    val terminalHistory: List<String> = emptyList()
)

class LauncherPreferences(context: Context) {

    private val dataStore = context.applicationContext.launcherDataStore

    private object Keys {
        val AUTO_FOCUS_TERMINAL = booleanPreferencesKey("auto_focus_terminal_keyboard")
        val GLASS_OPACITY = floatPreferencesKey("glass_opacity")
        val SHOW_APP_ICONS_ON_HOME = booleanPreferencesKey("show_app_icons_on_home")
        val FONT_SCALE_PRESET = stringPreferencesKey("font_scale_preset")
        val BENTO_THEME_STYLE = stringPreferencesKey("bento_theme_style")
        val HOME_CLOCK_ALIGNMENT = stringPreferencesKey("home_clock_alignment")
        val HIDDEN_PACKAGES = stringSetPreferencesKey("hidden_packages")
        val QUICK_NOTE = stringPreferencesKey("quick_note")
        val LAST_CALC_RESULT = stringPreferencesKey("last_calc_result")
        val BENTO_ORDER = stringPreferencesKey("bento_order")
        val DISABLED_BENTO_TILES = stringSetPreferencesKey("disabled_bento_tiles")
        val APP_WIDGET_ID = intPreferencesKey("app_widget_id")
        val TERMINAL_HISTORY = stringPreferencesKey("terminal_history")
    }

    val preferencesFlow: Flow<LauncherUserPreferences> = dataStore.data.map { prefs ->
        val savedOrder = prefs[Keys.BENTO_ORDER]
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it in BentoTileIds.DEFAULT_ORDER }
            .orEmpty()
        val normalizedOrder = (savedOrder + BentoTileIds.DEFAULT_ORDER).distinct()

        val history = prefs[Keys.TERMINAL_HISTORY]
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        LauncherUserPreferences(
            autoFocusTerminalKeyboard = prefs[Keys.AUTO_FOCUS_TERMINAL] ?: true,
            glassOpacity = (prefs[Keys.GLASS_OPACITY] ?: 0.62f).coerceIn(0.35f, 0.88f),
            showAppIconsOnHome = prefs[Keys.SHOW_APP_ICONS_ON_HOME] ?: true,
            fontScalePreset = FontScalePreset.fromName(prefs[Keys.FONT_SCALE_PRESET]),
            bentoThemeStyle = BentoThemeStyle.fromName(prefs[Keys.BENTO_THEME_STYLE]),
            homeClockAlignment = HomeClockAlignment.fromName(prefs[Keys.HOME_CLOCK_ALIGNMENT]),
            hiddenPackages = prefs[Keys.HIDDEN_PACKAGES] ?: emptySet(),
            quickNote = prefs[Keys.QUICK_NOTE] ?: "",
            lastCalcResult = prefs[Keys.LAST_CALC_RESULT] ?: "",
            bentoOrder = normalizedOrder,
            disabledBentoTiles = prefs[Keys.DISABLED_BENTO_TILES] ?: emptySet(),
            appWidgetId = prefs[Keys.APP_WIDGET_ID] ?: -1,
            terminalHistory = history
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

    suspend fun setBentoThemeStyle(style: BentoThemeStyle) {
        dataStore.edit { it[Keys.BENTO_THEME_STYLE] = style.name }
    }

    suspend fun setHomeClockAlignment(alignment: HomeClockAlignment) {
        dataStore.edit { it[Keys.HOME_CLOCK_ALIGNMENT] = alignment.name }
    }

    suspend fun hidePackage(packageName: String) {
        dataStore.edit { prefs ->
            prefs[Keys.HIDDEN_PACKAGES] = (prefs[Keys.HIDDEN_PACKAGES] ?: emptySet()) + packageName
        }
    }

    suspend fun unhidePackage(packageName: String) {
        dataStore.edit { prefs ->
            prefs[Keys.HIDDEN_PACKAGES] = (prefs[Keys.HIDDEN_PACKAGES] ?: emptySet()) - packageName
        }
    }

    suspend fun setQuickNote(note: String) {
        dataStore.edit { it[Keys.QUICK_NOTE] = note }
    }

    suspend fun setLastCalcResult(result: String) {
        dataStore.edit { it[Keys.LAST_CALC_RESULT] = result }
    }

    suspend fun setBentoConfig(order: List<String>, disabled: Set<String>) {
        dataStore.edit {
            it[Keys.BENTO_ORDER] = (order + BentoTileIds.DEFAULT_ORDER).distinct().joinToString(",")
            it[Keys.DISABLED_BENTO_TILES] = disabled
        }
    }

    suspend fun setAppWidgetId(widgetId: Int) {
        dataStore.edit { it[Keys.APP_WIDGET_ID] = widgetId }
    }

    suspend fun pushTerminalHistory(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[Keys.TERMINAL_HISTORY]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && !it.equals(clean, ignoreCase = true) }
                .orEmpty()
            val updated = (listOf(clean) + current).take(6)
            prefs[Keys.TERMINAL_HISTORY] = updated.joinToString("\n")
        }
    }

    suspend fun applyAll(prefs: LauncherUserPreferences) {
        dataStore.edit {
            it[Keys.AUTO_FOCUS_TERMINAL] = prefs.autoFocusTerminalKeyboard
            it[Keys.GLASS_OPACITY] = prefs.glassOpacity.coerceIn(0.35f, 0.88f)
            it[Keys.SHOW_APP_ICONS_ON_HOME] = prefs.showAppIconsOnHome
            it[Keys.FONT_SCALE_PRESET] = prefs.fontScalePreset.name
            it[Keys.BENTO_THEME_STYLE] = prefs.bentoThemeStyle.name
            it[Keys.HOME_CLOCK_ALIGNMENT] = prefs.homeClockAlignment.name
            if (prefs.hiddenPackages.isNotEmpty()) {
                it[Keys.HIDDEN_PACKAGES] = prefs.hiddenPackages
            }
        }
    }
}
