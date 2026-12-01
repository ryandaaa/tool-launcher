package com.launcher.app.system

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AdaptivePalette(
    val isDarkWallpaper: Boolean,
    @ColorInt val onSurfacePrimary: Int,
    @ColorInt val onSurfaceSecondary: Int,
    @ColorInt val accentColor: Int,
    @ColorInt val hairlineColor: Int,
    @ColorInt val solidSurfaceColor: Int
) {
    companion object {
        val DefaultDark = AdaptivePalette(
            isDarkWallpaper = true,
            onSurfacePrimary = Color.parseColor("#F8FAFC"),
            onSurfaceSecondary = Color.parseColor("#CBD5E1"),
            accentColor = Color.parseColor("#6EE7B7"),
            hairlineColor = Color.argb(36, 255, 255, 255),
            solidSurfaceColor = Color.parseColor("#0B0F17")
        )

        val DefaultLight = AdaptivePalette(
            isDarkWallpaper = false,
            onSurfacePrimary = Color.parseColor("#0F172A"),
            onSurfaceSecondary = Color.parseColor("#334155"),
            accentColor = Color.parseColor("#0284C7"),
            hairlineColor = Color.argb(32, 0, 0, 0),
            solidSurfaceColor = Color.parseColor("#F8FAFC")
        )

        fun fromArgbColors(
            @ColorInt primary: Int,
            @ColorInt secondary: Int?,
            @ColorInt tertiary: Int?,
            supportsDarkTextHint: Boolean
        ): AdaptivePalette {
            val isLightBg = supportsDarkTextHint || ColorUtils.calculateLuminance(primary) > 0.58
            val isDarkWallpaper = !isLightBg
            val rawAccent = tertiary ?: secondary ?: primary
            val accentLum = ColorUtils.calculateLuminance(rawAccent)

            val accent = if (isDarkWallpaper) {
                if (accentLum < 0.35) Color.parseColor("#6EE7B7") else rawAccent
            } else {
                if (accentLum > 0.65) Color.parseColor("#0284C7") else rawAccent
            }

            return if (isDarkWallpaper) {
                DefaultDark.copy(accentColor = accent)
            } else {
                DefaultLight.copy(accentColor = accent)
            }
        }
    }
}

class WallpaperEngine(context: Context) {

    private val appContext = context.applicationContext
    private val wallpaperManager = WallpaperManager.getInstance(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _palette = MutableStateFlow(AdaptivePalette.DefaultDark)
    val palette: StateFlow<AdaptivePalette> = _palette.asStateFlow()

    private val colorsChangedListener = WallpaperManager.OnColorsChangedListener { colors, which ->
        if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {
            updateFromWallpaperColors(colors)
        }
    }

    init {
        refresh()
        try {
            wallpaperManager.addOnColorsChangedListener(colorsChangedListener, mainHandler)
        } catch (_: Exception) {
            // Safe fallback
        }
    }

    fun refresh() {
        val current = try {
            wallpaperManager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        } catch (_: Exception) {
            null
        }
        updateFromWallpaperColors(current)
    }

    private fun updateFromWallpaperColors(colors: WallpaperColors?) {
        if (colors == null) {
            _palette.value = AdaptivePalette.DefaultDark
            return
        }
        val primary = colors.primaryColor.toArgb()
        val secondary = colors.secondaryColor?.toArgb()
        val tertiary = colors.tertiaryColor?.toArgb()
        val supportsDarkText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
        } else {
            ColorUtils.calculateLuminance(primary) > 0.58
        }
        _palette.value = AdaptivePalette.fromArgbColors(
            primary = primary,
            secondary = secondary,
            tertiary = tertiary,
            supportsDarkTextHint = supportsDarkText
        )
    }

    fun unregister() {
        try {
            wallpaperManager.removeOnColorsChangedListener(colorsChangedListener)
        } catch (_: Exception) {
            // Safe no-op
        }
    }
}
