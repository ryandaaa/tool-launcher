# Phase 0 — Launcher Skeleton, Gesture Contract & Live Notification Access Verification

Read `AGENTS.md` and `PROJECT_SPEC.md` carefully before writing any code. We are starting **Phase 0**.

Execute ONLY Phase 0 with the following requirements:

## 1. Gradle & Manifest Setup
- Ensure `minSdk = 29`, `compileSdk = 35`, `targetSdk = 35`.
- Configure `MainActivity` in `AndroidManifest.xml` as a valid Android home launcher:
  - `android:launchMode="singleTask"`
  - `android:clearTaskOnLaunch="true"`
  - `android:stateNotNeeded="true"`
  - `android:excludeFromRecents="true"`
  - `android:windowSoftInputMode="adjustResize"`
  - Intent filter with `ACTION_MAIN`, `CATEGORY_HOME`, `CATEGORY_DEFAULT`, and `CATEGORY_LAUNCHER` (keep `CATEGORY_LAUNCHER` during development so it can be launched easily from Android Studio).
- Configure a transparent wallpaper theme (`android:windowShowWallpaper="true"`, `android:windowBackground="@android:color/transparent"`, translucent status/navigation bars) and call `enableEdgeToEdge()` in `MainActivity` so the live system wallpaper renders cleanly behind all 3 panes.
- Register `LauncherNotificationService` extending `NotificationListenerService` with `android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"` and the `android.service.notification.NotificationListenerService` intent filter.

## 2. Live Notification Access Bridge (`system/LauncherNotificationService.kt`)
- Create a lightweight singleton state holder (`NotificationBridge`) exposing:
  - `isConnected: StateFlow<Boolean>`
  - `activeNotificationCount: StateFlow<Int>`
- Implement `LauncherNotificationService` updating `NotificationBridge` safely in `onListenerConnected()`, `onListenerDisconnected()`, `onNotificationPosted()`, and `onNotificationRemoved()`.
- Provide a helper function `openNotificationAccessSettings(context: Context)` launching `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`.

## 3. Manual DI Application Skeleton (`LauncherApp.kt`)
- Create `LauncherApp : Application()` and register it in `AndroidManifest.xml`.
- Initialize a minimal `AppContainer(applicationContext)` prepared for future repositories.

## 4. 3-Pane `HorizontalPager` & Gesture Contract
- Implement a root `LauncherRootScreen` using Compose Material 3 with a 3-page `HorizontalPager` (`pageCount = 3`, initial page = `1`).
- Handle `onNewIntent` (system Home button press) and `BackHandler` so pressing Home or Back from Page 0, Page 2, or the All Apps overlay smoothly animates back to Page 1 (and dismisses the overlay if open).
- **Page 0 (Notification Hub Placeholder):**
  - Displays a clean card showing live `NotificationBridge.isConnected` status (`Connected` / `Permission Needed`), live `activeNotificationCount`, and a button to open Notification Access Settings.
- **Page 1 (Home Placeholder):**
  - Displays a clean real-time clock & date at the top, a bottom placeholder zone for VIP apps, and a vertical swipe-up gesture detector (`detectVerticalDragGestures` with a sensible threshold) that opens a lightweight `AllAppsOverlay` placeholder.
  - Ensure horizontal pager swipes are NOT blocked by the vertical swipe-up detector.
- **Page 2 (Terminal Placeholder):**
  - Displays a clean placeholder text field (`> _`) and automatically hides the soft keyboard (`LocalSoftwareKeyboardController.hide()`) as soon as the pager settles away from Page 2.

## 5. Verification Gate
- Run `./gradlew assembleDebug` and verify zero errors.
- Report the exact build output and list every file created or modified.
