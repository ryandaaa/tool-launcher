# Phase 1 — App Engine, Room VIP Persistence, Minimalist Home & Swipe-Up All Apps

Read `AGENTS.md` and `PROJECT_SPEC.md` carefully. Phase 0 is complete and verified on the Poco C71. We are now executing **Phase 1**.

Execute ONLY Phase 1 with the following requirements:

## 1. Room Database & Manual DI Setup (`data/local/`)
- Add Room dependencies (`room-runtime`, `room-ktx`, and `room-compiler` via KSP) to Gradle. Do NOT add Hilt or Dagger.
- Create `LauncherDatabase` with initial entities and DAOs:
  - `VipAppEntity(packageName: String, activityName: String, sortOrder: Int)`
  - `AppUsageEntity(packageName: String, launchCount: Int, lastLaunchedAt: Long)`
- Wire `LauncherDatabase` and `AppRepository` into `AppContainer` inside `LauncherApp.kt`.

## 2. System App Engine & Memory-Safe Icon Cache (`system/`)
- **`AppMonitor.kt`:**
  - Use `LauncherApps` (`getActivityList(null, Process.myUserHandle())`) on `Dispatchers.IO` to load all launchable apps (exclude this launcher's own package).
  - Register `LauncherApps.Callback` (`onPackageAdded`, `onPackageRemoved`, `onPackageChanged`, `onPackagesAvailable`, `onPackagesUnavailable`) so the installed app list updates automatically in real time.
  - Provide a safe `launchApp(packageName, activityName)` function and `openAppInfo(packageName)` helper.
- **`IconCache.kt`:**
  - Implement an `LruCache<String, ImageBitmap>` bounded for low RAM (e.g., max 150 icons, each downscaled off-thread to `48dp`–`56dp` pixel equivalent).
  - Expose a suspending `loadIcon(appInfo): ImageBitmap?` running on `Dispatchers.IO`. Never load or decode drawables on the Main Thread.

## 3. Home Screen (Pane 1 — `ui/home/`)
- Create `@Immutable` UI state `HomeUiState` containing current time/date strings and the ordered list of VIP apps (max 8).
- Layout for 6.88" one-handed ergonomics:
  - Top third: Clean clock & date (tapping clock launches system clock/alarm; tapping date launches calendar safely with try/catch).
  - Bottom half (thumb zone): Non-scrollable vertical list of up to 8 VIP apps with cached icon + clean app label.
  - If VIP list is empty on first run, display a clean, understated hint ("Swipe up to add favorite apps" + a quick button to open All Apps).
  - Long-press on a VIP app opens a minimal action menu: `Move Up`, `Move Down`, `Remove from VIP`, `App Info`.
- Keep the **Swipe Up from anywhere on Pane 1** gesture super responsive to open `AllAppsOverlay`.

## 4. All Apps Overlay (`ui/drawer/`)
- Replace the Phase 0 placeholder with a fast, full-height overlay (`AllAppsOverlay`) featuring:
  - Compact search bar at the top for instant filtering by app name.
  - Alphabetical `LazyColumn` with stable `key = { "${it.packageName}/${it.activityName}" }`, displaying cached icons lazily.
  - Lightweight right-edge `FastAlphabetIndex` bar (`A`–`Z`) that jumps smoothly to the corresponding letter section on tap/drag.
  - Long-press on any app opens a clean menu: `Pin to VIP` (or `Unpin from VIP`, enforcing max 8 VIP apps with friendly feedback), `App Info`, and `Uninstall`.
- Launching an app increments `launchCount` in `AppUsageEntity` asynchronously on `Dispatchers.IO` and dismisses the overlay.

## 5. Verification Gate
- Run `./gradlew assembleDebug` and `./gradlew testDebugUnitTest`.
- Ensure zero Main-Thread disk/PackageManager access and confirm `@Immutable` annotations on all UI state models.
- Report exact command output and modified files.
