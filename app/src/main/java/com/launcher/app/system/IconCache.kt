package com.launcher.app.system

import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Zero-IPC-storm Bitmap LruCache for Poco C71.
 * Uses direct PackageManager.getActivityIcon() on a bounded 2-thread IO dispatcher
 * to avoid Binder contention and GC pauses during fast A-Z flinging.
 */
class IconCache(context: Context) {

    private val appContext = context.applicationContext
    private val pm = appContext.packageManager
    private val targetSizePx: Int = (40f * appContext.resources.displayMetrics.density)
        .roundToInt()
        .coerceIn(64, 112)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val iconDispatcher = Dispatchers.IO.limitedParallelism(2)

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHED_ICONS) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    fun getCached(packageName: String, activityName: String): Bitmap? {
        return cache.get("$packageName/$activityName")
    }

    suspend fun loadIcon(packageName: String, activityName: String): Bitmap? {
        val key = "$packageName/$activityName"
        cache.get(key)?.let { return it }

        return withContext(iconDispatcher) {
            cache.get(key)?.let { return@withContext it }
            val drawable = resolveDrawableFast(packageName, activityName) ?: return@withContext null
            val bitmap = drawableToDownscaledBitmap(drawable, targetSizePx)
            cache.put(key, bitmap)
            bitmap
        }
    }

    fun evictPackage(packageName: String) {
        val snapshot = cache.snapshot()
        snapshot.keys
            .filter { it.startsWith("$packageName/") }
            .forEach { cache.remove(it) }
    }

    @Suppress("DEPRECATION")
    fun onTrimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                cache.evictAll()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                cache.trimToSize(MAX_CACHED_ICONS / 2)
            }
        }
    }

    fun clear() {
        cache.evictAll()
    }

    private fun resolveDrawableFast(packageName: String, activityName: String): Drawable? {
        return try {
            pm.getActivityIcon(ComponentName(packageName, activityName))
        } catch (_: Exception) {
            try {
                pm.getApplicationIcon(packageName)
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun drawableToDownscaledBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    companion object {
        private const val MAX_CACHED_ICONS = 160
    }
}
