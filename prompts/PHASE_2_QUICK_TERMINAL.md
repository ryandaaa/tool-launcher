# Phase 2 — Quick Prefix Terminal (Pane 2) & Custom Command Engine

Read `AGENTS.md` and `PROJECT_SPEC.md` carefully. Phase 1 is complete. We are now executing **Phase 2: Quick Prefix Terminal**.

Execute ONLY Phase 2 with the following requirements:

## 1. Custom Command Persistence (`data/local/` & `data/repository/`)
- Add `CustomCommandEntity(id: Long, prefix: String, label: String, urlTemplate: String, isPinnedChip: Boolean)` and `CustomCommandDao` to `LauncherDatabase` (increment DB version with a clean migration or fallbackToDestructiveMigration during early dev, documented clearly).
- Pre-seed default commands on first database creation if table is empty:
  - `g` → Google (`https://www.google.com/search?q={query}`, pinned = true)
  - `yt` → YouTube (`https://www.youtube.com/results?search_query={query}`, pinned = true)
  - `wiki` → Wikipedia (`https://id.wikipedia.org/w/index.php?search={query}`, pinned = true)
  - `maps` → Google Maps (`https://www.google.com/maps/search/?api=1&query={query}`, pinned = true)
- Add `CommandRepository` into `AppContainer`.

## 2. Pure Kotlin Parser & Math Evaluator (`domain/TerminalParser.kt`)
Write pure Kotlin, Android-framework-independent logic so it is 100% unit-testable:
- **Quoteless Prefix Parsing:**
  - Trim leading whitespace. Extract first token before the first space.
  - If input starts with `= ` (or `=` followed by an expression): evaluate basic arithmetic safely (`+`, `-`, `*`, `/`, parentheses, percentage like `150000 * 12%` → `18000` or `100 + 10%`). Never crash on malformed expressions; return an incomplete/invalid state gracefully.
  - If input starts with `! ` followed by text: return `AppInfoAction` results matching installed apps.
  - If first token (case-insensitive) matches any command `prefix` AND there is a space after it: return a `WebCommandAction(command, rawQuery, encodedUrl)` as the primary top result, while still allowing optional secondary app matches if relevant.
  - Otherwise (**Default App Search Mode**): rank installed apps using a clean fuzzy/subsequence + prefix match score combined with `launchCount` boost (e.g., `wa` matches `WhatsApp`, `kam` matches `Kamera`).
- **Required JUnit Tests (`app/src/test/.../TerminalParserTest.kt`):**
  - Test prefix commands without quotes (e.g., `g wikipedia`, `yt lofi hip hop`, `wiki soekarno`).
  - Test URL encoding with spaces and special characters (`&`, `+`, `?`).
  - Test inline calculator (`= 12 + 8 * 2`, `= (10 + 5) * 2`, `= 150000 * 12%`, division by zero, incomplete expression `= 12 +`).
  - Test fuzzy app ranking + launchCount tie-breaking.
  - Test `! <app>` App Info command.

## 3. Terminal UI (Pane 2 — `ui/terminal/`)
- Clean minimalist terminal look (`> ` prompt prefix, monospace accent for command input & calculator result, readable sans-serif for app results).
- Add a DataStore preference (`autoFocusTerminalKeyboard: Boolean`, default `true`) in `data/prefs/`.
- Behavior contract:
  - When user enters Pane 2 (and `autoFocusTerminalKeyboard` is true), focus input and open keyboard smoothly.
  - When user swipes away from Pane 2, immediately hide keyboard and clear focus.
  - Pressing keyboard **IME Action (Done / Go / Search)** executes the #1 highlighted result immediately (launches top app, opens browser intent for prefix command, or copies calculator result to clipboard with subtle confirmation).
- **Shortcut Chip Bar:** Place a horizontal scrollable row of compact chips directly above the keyboard (`imePadding()`) showing pinned prefixes (`g`, `yt`, `wiki`, `maps`, `=`, `!`, plus user pinned commands). Tapping a chip inserts `<prefix> ` into the prompt and keeps cursor at the end.
- **Custom Command Manager:** Include a clean modal/sheet accessible from a subtle top-right icon in Pane 2 to list, add, edit, pin/unpin, and delete custom commands (validating lowercase single-token prefix and `{query}` placeholder).

## 4. Verification Gate
- Run `./gradlew testDebugUnitTest` and verify ALL `TerminalParserTest` cases pass.
- Run `./gradlew assembleDebug` and verify zero errors.
- Report exact command output and modified files.
