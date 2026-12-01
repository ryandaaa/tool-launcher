package com.launcher.app.data.repository

import com.launcher.app.data.local.NotificationFilterRuleDao
import com.launcher.app.data.local.NotificationFilterRuleEntity
import com.launcher.app.domain.NotificationBucket
import com.launcher.app.domain.NotificationFilterEngine
import com.launcher.app.domain.NotificationFilterRule
import com.launcher.app.system.ActiveMediaState
import com.launcher.app.system.LauncherNotification
import com.launcher.app.system.NotificationBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

data class PartitionedNotifications(
    val inbox: List<LauncherNotification> = emptyList(),
    val muted: List<LauncherNotification> = emptyList()
)

class NotificationRepository(
    private val filterRuleDao: NotificationFilterRuleDao
) {
    val isConnected: StateFlow<Boolean> = NotificationBridge.isConnected
    val activeNotificationCount: StateFlow<Int> = NotificationBridge.activeNotificationCount
    val activeMedia: StateFlow<ActiveMediaState?> = NotificationBridge.activeMedia

    val filterRules: Flow<List<NotificationFilterRule>> = filterRuleDao.observeAll()
        .map { list -> list.map { it.toDomain() } }
        .onEach { rules -> NotificationBridge.currentRules = rules }

    val partitionedNotifications: Flow<PartitionedNotifications> = combine(
        NotificationBridge.notifications,
        filterRules
    ) { notifications, rules ->
        val inbox = mutableListOf<LauncherNotification>()
        val muted = mutableListOf<LauncherNotification>()
        for (notif in notifications) {
            val decision = NotificationFilterEngine.evaluate(notif.toFilterable(), rules)
            if (decision.bucket == NotificationBucket.INBOX) {
                inbox.add(notif)
            } else {
                muted.add(notif)
            }
        }
        PartitionedNotifications(inbox = inbox, muted = muted)
    }

    suspend fun getAllRuleEntities(): List<NotificationFilterRuleEntity> = withContext(Dispatchers.IO) {
        filterRuleDao.getAll()
    }

    suspend fun addRule(
        packageName: String?,
        keyword: String?,
        autoDismiss: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanPkg = packageName?.trim()?.takeIf { it.isNotEmpty() }
        val cleanKw = keyword?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanPkg == null && cleanKw == null) {
            return@withContext Result.failure(
                IllegalArgumentException("Pilih minimal aplikasi atau kata kunci")
            )
        }
        filterRuleDao.insert(
            NotificationFilterRuleEntity(
                packageName = cleanPkg,
                keyword = cleanKw,
                autoDismiss = autoDismiss,
                isEnabled = true
            )
        )
        Result.success(Unit)
    }

    suspend fun toggleRule(rule: NotificationFilterRule) = withContext(Dispatchers.IO) {
        filterRuleDao.update(
            NotificationFilterRuleEntity(
                id = rule.id,
                packageName = rule.packageName,
                keyword = rule.keyword,
                autoDismiss = rule.autoDismiss,
                isEnabled = !rule.isEnabled
            )
        )
    }

    suspend fun deleteRule(rule: NotificationFilterRule) = withContext(Dispatchers.IO) {
        filterRuleDao.delete(
            NotificationFilterRuleEntity(
                id = rule.id,
                packageName = rule.packageName,
                keyword = rule.keyword,
                autoDismiss = rule.autoDismiss,
                isEnabled = rule.isEnabled
            )
        )
    }

    suspend fun replaceAllRules(entities: List<NotificationFilterRuleEntity>) = withContext(Dispatchers.IO) {
        filterRuleDao.deleteAll()
        if (entities.isNotEmpty()) {
            filterRuleDao.insertAll(entities.map { it.copy(id = 0L) })
        }
    }

    private fun NotificationFilterRuleEntity.toDomain() = NotificationFilterRule(
        id = id,
        packageName = packageName,
        keyword = keyword,
        autoDismiss = autoDismiss,
        isEnabled = isEnabled
    )
}
