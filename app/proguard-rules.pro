# 3-Pane Minimalist Android Launcher — R8 / ProGuard Rules

# Room database, entities, and DAOs
-keep class com.launcher.app.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# NotificationListenerService & system entrypoints
-keep public class com.launcher.app.system.LauncherNotificationService { *; }
-keep public class com.launcher.app.MainActivity { *; }
-keep public class com.launcher.app.LauncherApp { *; }

# BackupManager data models
-keep class com.launcher.app.data.backup.** { *; }

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
