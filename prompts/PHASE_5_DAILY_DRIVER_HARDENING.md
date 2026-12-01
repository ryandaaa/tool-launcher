# Phase 5 — Daily Driver Hardening, Backup/Restore JSON & Release Optimization

Read `AGENTS.md` and `PROJECT_SPEC.md` carefully. Phases 0–4 are complete. We are now executing **Phase 5: Daily Driver Hardening** to make this launcher rock-solid for long-term daily use on the Poco C71.

Execute ONLY Phase 5 with the following requirements:

## 1. JSON Backup & Restore (`data/backup/BackupManager.kt`)
- Use `org.json` (built into Android — zero extra dependencies) to export and import a versioned JSON schema (`schemaVersion = 1`) containing:
  - `vipApps` (ordered list)
  - `customCommands`
  - `notificationFilterRules`
  - Key user preferences (font scale, glass opacity, auto-focus terminal keyboard)
- Integrate Android Storage Access Framework (`ActivityResultContracts.CreateDocument("application/json")` and `OpenDocument`) in Settings so the user can save/restore backups anywhere on their phone without storage permissions.
- Validate JSON defensively on import (never crash on malformed files; report clear feedback via Snackbar).
- Add unit tests for Backup JSON serialization/deserialization round-trip.

## 2. Unified Settings Screen (`ui/settings/`)
- Accessible cleanly from a subtle icon in Pane 0 or Pane 2 (keeping Pane 1 Home ultra-clean).
- Sections:
  - **Home & Appearance:** VIP app manager, icon visibility toggle, font scale preset, Faux-Glass opacity slider.
  - **Terminal:** Auto-focus keyboard toggle, manage custom commands.
  - **Notifications:** Notification Access connection status + shortcut, manage filter rules.
  - **Backup & System:** Export JSON, Import JSON, Set Default Home Launcher shortcut (`Settings.ACTION_HOME_SETTINGS`), and App Version info.

## 3. Memory & Lifecycle Hardening (Poco C71 4 GB RAM Target)
- Audit and verify:
  - `IconCache` responds to `ComponentCallbacks2.onTrimMemory` by trimming/evicting cached icons under memory pressure.
  - No `Activity` or `Context` leaks in `NotificationBridge`, `WallpaperEngine`, or `AppMonitor`.
  - When a pinned VIP app is uninstalled by the user, `AppRepository` gracefully removes or hides the stale entry without crashing.
  - `HorizontalPager` uses `beyondViewportPageCount = 1` smoothly without triggering heavy recompositions during scroll.

## 4. Release Build & R8 Optimization
- Configure `release` buildType in `app/build.gradle.kts` with `isMinifyEnabled = true` and `isShrinkResources = true`.
- Add proper ProGuard / R8 keep rules in `app/proguard-rules.pro` for Room entities/DAOs and `LauncherNotificationService`.
- Keep `CATEGORY_LAUNCHER` removable via a build flag or document cleanly how to hide the launcher icon from other launchers once set as default.

## 5. Verification Gate
- Run `./gradlew testDebugUnitTest` (all tests must pass).
- Run `./gradlew assembleDebug` and `./gradlew assembleRelease` (unsigned release build check to verify R8 rules compile cleanly).
- Report exact command output, APK sizes, and modified files.
