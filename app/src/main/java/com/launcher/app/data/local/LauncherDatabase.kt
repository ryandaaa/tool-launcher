package com.launcher.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VipAppEntity::class,
        AppUsageEntity::class,
        CustomCommandEntity::class,
        NotificationFilterRuleEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LauncherDatabase : RoomDatabase() {
    abstract fun vipAppDao(): VipAppDao
    abstract fun appUsageDao(): AppUsageDao
    abstract fun customCommandDao(): CustomCommandDao
    abstract fun notificationFilterRuleDao(): NotificationFilterRuleDao

    companion object {
        private const val DB_NAME = "launcher_3pane.db"

        fun create(context: Context): LauncherDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                LauncherDatabase::class.java,
                DB_NAME
            )
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}
