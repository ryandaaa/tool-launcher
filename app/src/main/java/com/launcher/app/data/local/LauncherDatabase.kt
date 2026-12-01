package com.launcher.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        VipAppEntity::class,
        AppUsageEntity::class,
        CustomCommandEntity::class,
        NotificationFilterRuleEntity::class,
        AppOverrideEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class LauncherDatabase : RoomDatabase() {
    abstract fun vipAppDao(): VipAppDao
    abstract fun appUsageDao(): AppUsageDao
    abstract fun customCommandDao(): CustomCommandDao
    abstract fun notificationFilterRuleDao(): NotificationFilterRuleDao
    abstract fun appOverrideDao(): AppOverrideDao

    companion object {
        private const val DB_NAME = "launcher_3pane.db"

        const val MIGRATION_1_2_SQL =
            "CREATE TABLE IF NOT EXISTS `app_overrides` (`packageName` TEXT NOT NULL, `customLabel` TEXT NOT NULL, PRIMARY KEY(`packageName`))"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(MIGRATION_1_2_SQL)
            }
        }

        fun create(context: Context): LauncherDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                LauncherDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2)
                .build()
        }
    }
}
