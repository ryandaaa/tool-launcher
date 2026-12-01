# Phase 4 — Notification Hub, Noise Filter Rules, Inline VIP Previews & Media Pill

Read `AGENTS.md` and `PROJECT_SPEC.md` carefully. Phases 0–3 are complete and Notification Access is confirmed active on the Poco C71. We are now executing **Phase 4**.

Execute ONLY Phase 4 with the following requirements:

## 1. Notification Filter Rule Persistence & Pure Matcher
- Add `NotificationFilterRuleEntity(id: Long, packageName: String?, keyword: String?, autoDismiss: Boolean, isEnabled: Boolean)` and `NotificationFilterRuleDao` to `LauncherDatabase`.
- Implement pure Kotlin **`domain/NotificationFilterEngine.kt`**:
  - Evaluates an incoming `AppNotification` against all enabled `NotificationFilterRule` entries.
  - Matching logic:
    - If `packageName != null` and `keyword == null`: matches all notifications from that package.
    - If `packageName == null` and `keyword != null`: case-insensitive substring match against `title` or `text` across all apps.
    - If both are non-null: requires BOTH package match AND case-insensitive keyword match.
  - Classifies notifications into `INBOX` vs `MUTED` (also routing persistent/ongoing notifications matched by rules to `MUTED` cleanly even when Android prevents canceling them).
- **Required JUnit Tests (`app/src/test/.../NotificationFilterEngineTest.kt`):**
  - Package-only rule, global keyword rule, combined package+keyword rule, disabled rule ignored, case-insensitivity, ongoing notification handling.

## 2. Full `LauncherNotificationService` & Media Session Bridge (`system/`)
- Upgrade `LauncherNotificationService` to publish immutable snapshots (`List<LauncherNotification>`) via `NotificationBridge` on a background coroutine scope:
  - Extract `key`, `packageName`, `appName`, `title`, `text`, `timestamp`, `isOngoing`, `isGroupSummary` (filter out redundant empty group summaries), `contentIntent`, and optional `RemoteInput` reply action (`replyAction`).
  - When a notification arrives and matches an `autoDismiss = true` rule AND `!isOngoing`, call `cancelNotification(sbn.key)` automatically.
  - Expose actions: `dismissNotification(key)`, `openNotification(notification)`, and `sendInlineReply(notification, replyText)` using `RemoteInput.addResultsToIntent`.
- **Active Media Bridge:**
  - Observe active media sessions via `MediaSessionManager.getActiveSessions(ComponentName(this, LauncherNotificationService::class.java))` and `MediaController.Callback`.
  - Expose `activeMedia: StateFlow<ActiveMediaState?>` containing `title`, `artist`, `packageName`, `isPlaying`, and actions `togglePlayPause()`, `skipNext()`, `skipPrevious()`, `openMediaApp()`.
  - Keep memory tight (do NOT retain large raw album art bitmaps in memory).

## 3. Pane 1 Integration (Home Inline Previews & Media Pill)
- **Media Control Pill (`ui/home/MediaPill.kt`):**
  - Renders smoothly above the VIP app list ONLY when `activeMedia != null`, styled with `FauxGlassSurface` (title, artist, play/pause, next button; tap opens media app).
- **VIP Inline Notifications:**
  - For each VIP app on Pane 1, display the latest **unmuted** (`INBOX`) notification as a subtle 1-line preview (`maxLines = 1`, `TextOverflow.Ellipsis`) directly beneath the app name, plus a small count indicator if > 1.
  - Tapping the preview opens the notification directly; tapping the app name/icon launches the app as usual.

## 4. Pane 0 — Notification Hub (`ui/notifications/`)
- Replace the Phase 0 placeholder with the complete `NotificationHubScreen`:
  - Top segmented tabs: **Inbox (`count`)** and **Disenyapkan (`count`)** + a subtle button to manage all filter rules.
  - Clean `FauxGlassSurface` notification cards showing app name, relative time, title, and message body.
  - Swipe-to-dismiss for non-ongoing notifications.
  - Inline **Balas Cepat** expandable input row on cards that support `RemoteInput`.
  - Long-press (or overflow icon) on any notification opens **`FilterRuleDialog`** pre-filled with that notification's `packageName` and suggested keywords so the user can mute noisy or persistent notifications in 2 taps.
  - Include a **Manage Filter Rules** sheet to toggle or delete existing rules.

## 5. Verification Gate
- Run `./gradlew testDebugUnitTest` and verify ALL `NotificationFilterEngineTest` and `TerminalParserTest` tests pass.
- Run `./gradlew assembleDebug` and verify zero errors.
- Report exact command output and modified files.
