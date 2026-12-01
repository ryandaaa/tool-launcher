package com.launcher.app.data.repository

import com.launcher.app.data.local.AppOverrideDao
import com.launcher.app.data.local.AppOverrideEntity
import com.launcher.app.data.local.AppUsageDao
import com.launcher.app.data.local.AppUsageEntity
import com.launcher.app.data.local.VipAppDao
import com.launcher.app.data.local.VipAppEntity
import com.launcher.app.domain.TerminalAppItem
import com.launcher.app.system.AppMonitor
import com.launcher.app.system.IconCache
import com.launcher.app.system.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

data class VipAppDisplay(
    val packageName: String,
    val activityName: String,
    val label: String,
    val sortOrder: Int
)

class AppRepository(
    private val appMonitor: AppMonitor,
    private val vipAppDao: VipAppDao,
    private val appUsageDao: AppUsageDao,
    private val appOverrideDao: AppOverrideDao,
    private val iconCache: IconCache
) {
    companion object {
        const val MAX_VIP_APPS = 8
    }

    val installedApps: Flow<List<InstalledApp>> = combine(
        appMonitor.installedApps,
        appOverrideDao.observeAll()
    ) { installed, overrides ->
        val overrideMap = overrides.associate { it.packageName to it.customLabel }
        installed
            .map { app ->
                val custom = overrideMap[app.packageName]?.trim()?.takeIf { it.isNotEmpty() }
                if (custom != null) {
                    val ch = custom.firstOrNull()?.uppercaseChar()?.let { if (it in 'A'..'Z') it else '#' } ?: '#'
                    app.copy(label = custom, firstLetter = ch)
                } else {
                    app
                }
            }
            .sortedBy { it.label.lowercase() }
    }

    val vipApps: Flow<List<VipAppDisplay>> = combine(
        vipAppDao.observeVipApps(),
        installedApps
    ) { vipEntities, installed ->
        val installedByPkg = installed.associateBy { it.packageName }
        vipEntities
            .sortedBy { it.sortOrder }
            .mapNotNull { entity ->
                val app = installedByPkg[entity.packageName] ?: return@mapNotNull null
                VipAppDisplay(
                    packageName = app.packageName,
                    activityName = app.activityName,
                    label = app.label,
                    sortOrder = entity.sortOrder
                )
            }
            .take(MAX_VIP_APPS)
    }

    val terminalApps: Flow<List<TerminalAppItem>> = combine(
        installedApps,
        appUsageDao.observeAllUsage()
    ) { installed, usages ->
        val usageMap = usages.associateBy { it.packageName }
        installed.map { app ->
            TerminalAppItem(
                packageName = app.packageName,
                activityName = app.activityName,
                label = app.label,
                launchCount = usageMap[app.packageName]?.launchCount ?: 0
            )
        }
    }

    suspend fun renameApp(packageName: String, newLabel: String) = withContext(Dispatchers.IO) {
        val clean = newLabel.trim()
        if (clean.isEmpty()) {
            appOverrideDao.deleteByPackage(packageName)
        } else {
            appOverrideDao.upsert(AppOverrideEntity(packageName = packageName, customLabel = clean))
        }
    }

    suspend fun resetAppName(packageName: String) = withContext(Dispatchers.IO) {
        appOverrideDao.deleteByPackage(packageName)
    }

    suspend fun getAllVipEntities(): List<VipAppEntity> = withContext(Dispatchers.IO) {
        vipAppDao.getAllVipApps()
    }

    suspend fun pinToVip(app: InstalledApp): Result<Unit> = withContext(Dispatchers.IO) {
        val current = vipAppDao.getAllVipApps()
        if (current.any { it.packageName == app.packageName }) {
            return@withContext Result.success(Unit)
        }
        if (current.size >= MAX_VIP_APPS) {
            return@withContext Result.failure(IllegalStateException("Maksimal $MAX_VIP_APPS aplikasi VIP di Home"))
        }
        val nextOrder = (current.maxOfOrNull { it.sortOrder } ?: -1) + 1
        vipAppDao.upsert(
            VipAppEntity(
                packageName = app.packageName,
                activityName = app.activityName,
                sortOrder = nextOrder
            )
        )
        Result.success(Unit)
    }

    suspend fun unpinFromVip(packageName: String) = withContext(Dispatchers.IO) {
        vipAppDao.deleteByPackage(packageName)
        normalizeSortOrder()
    }

    suspend fun moveVip(packageName: String, moveUp: Boolean) = withContext(Dispatchers.IO) {
        val list = vipAppDao.getAllVipApps().sortedBy { it.sortOrder }.toMutableList()
        val index = list.indexOfFirst { it.packageName == packageName }
        if (index == -1) return@withContext
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in list.indices) return@withContext
        val item = list.removeAt(index)
        list.add(targetIndex, item)
        val updated = list.mapIndexed { idx, entity -> entity.copy(sortOrder = idx) }
        vipAppDao.upsertAll(updated)
    }

    suspend fun replaceVipApps(entities: List<VipAppEntity>) = withContext(Dispatchers.IO) {
        vipAppDao.deleteAll()
        val normalized = entities
            .take(MAX_VIP_APPS)
            .mapIndexed { idx, entity -> entity.copy(sortOrder = idx) }
        vipAppDao.upsertAll(normalized)
    }

    suspend fun recordAppLaunch(packageName: String) = withContext(Dispatchers.IO) {
        val existing = appUsageDao.getUsage(packageName)
        val nextCount = (existing?.launchCount ?: 0) + 1
        appUsageDao.upsert(
            AppUsageEntity(
                packageName = packageName,
                launchCount = nextCount,
                lastLaunchedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun handlePackageRemoved(packageName: String) = withContext(Dispatchers.IO) {
        vipAppDao.deleteByPackage(packageName)
        appUsageDao.deleteByPackage(packageName)
        appOverrideDao.deleteByPackage(packageName)
        iconCache.evictPackage(packageName)
        normalizeSortOrder()
    }

    private suspend fun normalizeSortOrder() {
        val remaining = vipAppDao.getAllVipApps().sortedBy { it.sortOrder }
        val reindexed = remaining.mapIndexed { idx, entity -> entity.copy(sortOrder = idx) }
        vipAppDao.upsertAll(reindexed)
    }
}
