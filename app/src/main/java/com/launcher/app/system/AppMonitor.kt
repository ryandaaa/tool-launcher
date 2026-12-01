package com.launcher.app.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class InstalledApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val firstLetter: Char
)

class AppMonitor(
    context: Context,
    private val onPackageRemovedHook: ((String) -> Unit)? = null
) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _installedApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val installedApps: StateFlow<List<InstalledApp>> = _installedApps.asStateFlow()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            onPackageRemovedHook?.invoke(packageName)
            refreshApps()
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            refreshApps()
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            refreshApps()
        }

        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            refreshApps()
        }

        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            packageNames.forEach { onPackageRemovedHook?.invoke(it) }
            refreshApps()
        }
    }

    init {
        try {
            launcherApps.registerCallback(callback)
        } catch (_: Exception) {
            // Safeguard if callback registration fails in restricted environments
        }
        refreshApps()
    }

    fun refreshApps() {
        scope.launch {
            val loaded = queryAppsIo()
            _installedApps.value = loaded
        }
    }

    private suspend fun queryAppsIo(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val ownPackage = appContext.packageName
        val activities = try {
            launcherApps.getActivityList(null, Process.myUserHandle())
        } catch (_: Exception) {
            emptyList()
        }
        activities
            .asSequence()
            .filter { it.applicationInfo.packageName != ownPackage }
            .map { info ->
                val label = info.label?.toString()?.trim().orEmpty().ifEmpty { info.applicationInfo.packageName }
                val firstChar = label.firstOrNull()?.uppercaseChar()?.let { ch ->
                    if (ch in 'A'..'Z') ch else '#'
                } ?: '#'
                InstalledApp(
                    packageName = info.applicationInfo.packageName,
                    activityName = info.componentName.className,
                    label = label,
                    firstLetter = firstChar
                )
            }
            .distinctBy { "${it.packageName}/${it.activityName}" }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    fun launchApp(packageName: String, activityName: String): Boolean {
        return try {
            val component = ComponentName(packageName, activityName)
            launcherApps.startMainActivity(component, Process.myUserHandle(), null, null)
            true
        } catch (_: Exception) {
            try {
                val intent = appContext.packageManager.getLaunchIntentForPackage(packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent != null) {
                    appContext.startActivity(intent)
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
        }
    }

    fun launchPackage(packageName: String): Boolean {
        val match = _installedApps.value.firstOrNull { it.packageName == packageName }
        return if (match != null) {
            launchApp(match.packageName, match.activityName)
        } else {
            try {
                val intent = appContext.packageManager.getLaunchIntentForPackage(packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent != null) {
                    appContext.startActivity(intent)
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
        }
    }

    fun openAppInfo(packageName: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
            // Safe no-op
        }
    }

    fun requestUninstall(packageName: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
            openAppInfo(packageName)
        }
    }

    fun openUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
            // Safe no-op
        }
    }

    fun openClock() {
        try {
            val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
            // Fallback silently if no clock app handles ACTION_SHOW_ALARMS
        }
    }

    fun openCalendar() {
        try {
            val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
            // Fallback silently if no calendar app installed
        }
    }

    fun unregister() {
        try {
            launcherApps.unregisterCallback(callback)
        } catch (_: Exception) {
            // Safe no-op
        }
    }
}
