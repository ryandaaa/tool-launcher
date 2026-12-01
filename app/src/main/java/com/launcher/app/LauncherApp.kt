package com.launcher.app

import android.app.Application
import android.content.Context
import com.launcher.app.data.backup.BackupData
import com.launcher.app.data.backup.BackupManager
import com.launcher.app.data.local.LauncherDatabase
import com.launcher.app.data.prefs.LauncherPreferences
import com.launcher.app.data.repository.AppRepository
import com.launcher.app.data.repository.CommandRepository
import com.launcher.app.data.repository.NotificationRepository
import com.launcher.app.system.AppMonitor
import com.launcher.app.system.IconCache
import com.launcher.app.system.WallpaperEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: LauncherDatabase = LauncherDatabase.create(appContext)
    val preferences: LauncherPreferences = LauncherPreferences(appContext)
    val iconCache: IconCache = IconCache(appContext)
    val wallpaperEngine: WallpaperEngine = WallpaperEngine(appContext)

    lateinit var appRepository: AppRepository
        private set

    val appMonitor: AppMonitor = AppMonitor(
        context = appContext,
        onPackageRemovedHook = { removedPkg ->
            appScope.launch {
                if (::appRepository.isInitialized) {
                    appRepository.handlePackageRemoved(removedPkg)
                }
            }
        }
    )

    val commandRepository: CommandRepository = CommandRepository(database.customCommandDao())
    val notificationRepository: NotificationRepository = NotificationRepository(database.notificationFilterRuleDao())

    init {
        appRepository = AppRepository(
            appMonitor = appMonitor,
            vipAppDao = database.vipAppDao(),
            appUsageDao = database.appUsageDao(),
            appOverrideDao = database.appOverrideDao(),
            iconCache = iconCache
        )
        appScope.launch {
            commandRepository.ensureDefaultCommandsSeeded()
        }
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val data = BackupData(
            vipApps = appRepository.getAllVipEntities(),
            customCommands = commandRepository.getAllEntities(),
            notificationFilterRules = notificationRepository.getAllRuleEntities(),
            preferences = preferences.getSnapshot()
        )
        BackupManager.serialize(data)
    }

    suspend fun importBackupJson(json: String): Result<Unit> = withContext(Dispatchers.IO) {
        val parsed = BackupManager.deserialize(json)
        val data = parsed.getOrElse { return@withContext Result.failure(it) }
        appRepository.replaceVipApps(data.vipApps)
        commandRepository.replaceAll(data.customCommands)
        notificationRepository.replaceAllRules(data.notificationFilterRules)
        preferences.applyAll(data.preferences)
        Result.success(Unit)
    }
}

class LauncherApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized) {
            container.iconCache.onTrimMemory(level)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::container.isInitialized) {
            container.iconCache.clear()
        }
    }
}
