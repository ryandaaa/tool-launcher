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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Zero-IPC-storm Bitmap LruCache for Poco C71 (Mali-G57 MP1 1-core GPU).
 * - Uses direct PackageManager.getActivityIcon() on a bounded 2-thread IO dispatcher.
 * - Calls Bitmap.prepareToDraw() off the main thread so GPU texture upload finishes before frame 1.
 * - Supports parallel batch warm-up for VIP and top-used apps.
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
            // Pre-upload texture to GPU off the UI thread to eliminate first-frame stutter
            bitmap.prepareToDraw()
            cache.put(key, bitmap)
            bitmap
        }
    }

    suspend fun preloadBatch(items: List<Pair<String, String>>) {
        if (items.isEmpty()) return
        withContext(iconDispatcher) {
            coroutineScope {
                for (i in items.indices) {
                    val (pkg, act) = items[i]
                    if (cache.get("$pkg/$act") == null) {
                        launch { loadIcon(pkg, act) }
                    }
                }
            }
        }
    }

    fun evictPackage(packageName: String) {
        val prefix = "$packageName/"
        val snapshot = cache.snapshot()
        for (key in snapshot.keys) {
            if (key.startsWith(prefix)) cache.remove(key)
        }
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
