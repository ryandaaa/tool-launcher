# AGENTS.md — 3-Pane Minimalist Android Launcher

## 1. Project Vision
A fast, typography-first, one-handed Android launcher inspired by Niagara Launcher's calm layout, redesigned around a 3-pane horizontal workflow with zero edge-swipe dependency:
- **Pane 0 (Left): Notification Hub** — Full inbox, inline quick reply (`RemoteInput`), and a user-defined noise filter ("Muted" tab) that catches/hides noisy or persistent notifications.
- **Pane 1 (Center / Default): Minimalist Home** — Clean clock/date at top, active Media Control Pill, and 7–8 VIP favorite apps anchored in the lower thumb zone with subtle 1-line inline notification previews. Swipe UP anywhere opens the All Apps overlay.
- **Pane 2 (Right): Quick Prefix Terminal** — Instant app fuzzy launcher + quoteless prefix commands (e.g., `g wikipedia`, `yt lofi`, `= 150000 * 0.12`) with quick prefix chips above the keyboard.

## 2. Target Hardware & Strict Performance Constraints
Primary daily driver: **Poco C71** (Android 15 / API 35, Unisoc T7250, Mali-G57 MP1 1-core GPU, 4 GB RAM, 6.88" display). Notification Access (`NotificationListenerService`) has been verified as **AVAILABLE** on the target device.

**NON-NEGOTIABLE RULES:**
1. **NO Real-Time Backdrop Blur on Scrollable or Animated Surfaces:** Never apply `Modifier.blur()` or heavy RenderEffect shaders directly over live scrollable lists or active pager transitions. Use **Faux-Glass** (a single pre-blurred static wallpaper bitmap cached off-thread whenever the wallpaper changes, combined with translucent surface tint + `1.dp` subtle light border).
2. **Low RAM Footprint (Target < 70 MB):** Downscale and cache all app icons inside an `LruCache<String, ImageBitmap>` at `48dp`–`56dp` max. Never hold raw full-resolution `Drawable` lists in Compose state.
3. **Zero Main-Thread Blocking:** All `PackageManager` / `LauncherApps` queries, bitmap decoding, wallpaper blurring, and Room DB operations MUST run on `Dispatchers.IO` or `Dispatchers.Default`.
4. **Compose Stability:** Annotate all UI state data classes with `@Immutable`. Always provide stable `key` lambdas in `LazyColumn` / `LazyRow`. Avoid unnecessary recompositions during pager swipe.

## 3. Locked Tech Stack
- **Language & UI:** Kotlin + Jetpack Compose (Material 3)
- **SDK:** `minSdk = 29`, `compileSdk = 35`, `targetSdk = 35`
- **Architecture:** Clean flat MVVM + Manual Dependency Injection via `AppContainer` in `LauncherApp`.
- **No Hilt / Dagger:** Do NOT introduce Hilt or Dagger. KSP is allowed strictly for Room persistence.
- **Persistence:** Room (VIP apps, custom terminal commands, notification filter rules) + Jetpack DataStore Preferences (theme/behavior settings).
- **System APIs:** `LauncherApps`, `WallpaperManager` (`WallpaperColors`), `NotificationListenerService`, `MediaSessionManager` / `MediaController`.
- **Dependencies:** Do NOT add third-party libraries without explicit user approval.

## 4. Navigation & Gesture Contract
- Root container is a 3-page `HorizontalPager` (`pageCount = 3`, initial page = `1`).
- Pressing the system Home button or Back button from Pane 0, Pane 2, or All Apps MUST smoothly return to Pane 1 (Home).
- Pane 1 holds at most 7–8 VIP apps and does NOT scroll vertically, ensuring a **Swipe Up from anywhere on Pane 1** reliably opens the All Apps overlay with zero gesture conflict.
- Swiping away from Pane 2 MUST immediately hide the soft keyboard (`LocalSoftwareKeyboardController.hide()`).

## 5. Directory Structure
```text
app/src/main/java/com/launcher/app/
├── MainActivity.kt                  # CATEGORY_HOME host, edge-to-edge transparent window
├── LauncherApp.kt                   # Application class hosting Manual DI AppContainer
├── data/
│   ├── local/                       # Room Database, DAOs, Entities (VipApp, CustomCommand, FilterRule)
│   ├── prefs/                       # DataStore preferences (theme, auto-keyboard, font scale)
│   └── repository/                  # AppRepository, CommandRepository, NotificationRepository
├── system/
│   ├── AppMonitor.kt                # LauncherApps wrapper + install/uninstall callbacks
│   ├── IconCache.kt                 # Memory-bounded LruCache for downscaled ImageBitmaps
│   ├── WallpaperEngine.kt           # WallpaperColors extraction + pre-blurred bitmap cache
│   └── LauncherNotificationService.kt # NotificationListenerService + active Media bridge
├── domain/
│   ├── TerminalParser.kt            # Pure Kotlin unit-testable parser (prefix, fuzzy, math)
│   └── NotificationFilterEngine.kt  # Pure Kotlin unit-testable rule matcher
└── ui/
    ├── theme/                       # Typography, Adaptive ColorScheme, FauxGlassSurface
    ├── home/                        # Pane 1: HomeScreen, VipAppRow, MediaPill
    ├── drawer/                      # AllAppsOverlay + FastAlphabetIndex
    ├── terminal/                    # Pane 2: TerminalScreen, PrefixChipBar, ResultList
    ├── notifications/               # Pane 0: NotificationHubScreen, FilterRuleDialog
    └── settings/                    # VIP picker, Custom Commands CRUD, Backup/Restore JSON
```
*(Note: Keep the existing project package name if different from `com.launcher.app`, but strictly preserve the subpackage layout.)*

## 6. Agent Workflow & Verification Gates
1. **Strict Phase Scope:** Implement ONLY the currently requested phase or sub-task. Do not refactor unrelated working modules.
2. **Unit Tests Required for Pure Logic:** Any parsing, math evaluation, fuzzy scoring, or notification rule matching logic MUST include JUnit tests.
3. **Mandatory Build Gate:** Before declaring any task complete, you MUST run:
   - `./gradlew assembleDebug`
   - `./gradlew testDebugUnitTest` (when unit tests exist)
   Report the exact command output. If compilation or tests fail, fix them before handing back control.
