# Tool Launcher v3.1.0 — Aggressive R8 Full-Mode Rules (C/Rust-grade release stripping)

-allowaccessmodification
-repackageclasses 'o'
-optimizationpasses 5

# Strip all android.util.Log calls in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

# Strip Kotlin runtime null-check parameter strings on hot paths in release
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
}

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
