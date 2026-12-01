package com.launcher.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VipAppDao {
    @Query("SELECT * FROM vip_apps ORDER BY sortOrder ASC")
    fun observeVipApps(): Flow<List<VipAppEntity>>

    @Query("SELECT * FROM vip_apps ORDER BY sortOrder ASC")
    suspend fun getAllVipApps(): List<VipAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(vipApp: VipAppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(vipApps: List<VipAppEntity>)

    @Query("DELETE FROM vip_apps WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)

    @Query("DELETE FROM vip_apps")
    suspend fun deleteAll()
}

@Dao
interface AppUsageDao {
    @Query("SELECT * FROM app_usage")
    fun observeAllUsage(): Flow<List<AppUsageEntity>>

    @Query("SELECT * FROM app_usage WHERE packageName = :packageName LIMIT 1")
    suspend fun getUsage(packageName: String): AppUsageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(usage: AppUsageEntity)

    @Query("DELETE FROM app_usage WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)
}

@Dao
interface CustomCommandDao {
    @Query("SELECT * FROM custom_commands ORDER BY isPinnedChip DESC, prefix ASC")
    fun observeAll(): Flow<List<CustomCommandEntity>>

    @Query("SELECT * FROM custom_commands ORDER BY isPinnedChip DESC, prefix ASC")
    suspend fun getAll(): List<CustomCommandEntity>

    @Query("SELECT COUNT(*) FROM custom_commands")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(command: CustomCommandEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(commands: List<CustomCommandEntity>)

    @Update
    suspend fun update(command: CustomCommandEntity)

    @Delete
    suspend fun delete(command: CustomCommandEntity)

    @Query("DELETE FROM custom_commands")
    suspend fun deleteAll()
}

@Dao
interface NotificationFilterRuleDao {
    @Query("SELECT * FROM notification_filter_rules ORDER BY id DESC")
    fun observeAll(): Flow<List<NotificationFilterRuleEntity>>

    @Query("SELECT * FROM notification_filter_rules ORDER BY id DESC")
    suspend fun getAll(): List<NotificationFilterRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: NotificationFilterRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rules: List<NotificationFilterRuleEntity>)

    @Update
    suspend fun update(rule: NotificationFilterRuleEntity)

    @Delete
    suspend fun delete(rule: NotificationFilterRuleEntity)

    @Query("DELETE FROM notification_filter_rules")
    suspend fun deleteAll()
}

@Dao
interface AppOverrideDao {
    @Query("SELECT * FROM app_overrides")
    fun observeAll(): Flow<List<AppOverrideEntity>>

    @Query("SELECT * FROM app_overrides")
    suspend fun getAll(): List<AppOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(override: AppOverrideEntity)

    @Query("DELETE FROM app_overrides WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)
}
