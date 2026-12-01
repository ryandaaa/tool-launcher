package com.launcher.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "vip_apps")
data class VipAppEntity(
    @PrimaryKey
    val packageName: String,
    val activityName: String,
    val sortOrder: Int
)

@Entity(tableName = "app_usage")
data class AppUsageEntity(
    @PrimaryKey
    val packageName: String,
    val launchCount: Int,
    val lastLaunchedAt: Long
)

@Entity(
    tableName = "custom_commands",
    indices = [Index(value = ["prefix"], unique = true)]
)
data class CustomCommandEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val prefix: String,
    val label: String,
    val urlTemplate: String,
    val isPinnedChip: Boolean = true
)

@Entity(tableName = "notification_filter_rules")
data class NotificationFilterRuleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val packageName: String?,
    val keyword: String?,
    val autoDismiss: Boolean,
    val isEnabled: Boolean = true
)

@Entity(tableName = "app_overrides")
data class AppOverrideEntity(
    @PrimaryKey
    val packageName: String,
    val customLabel: String
)
