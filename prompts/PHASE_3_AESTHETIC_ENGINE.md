# Phase 3 — Aesthetic Engine: Adaptive Wallpaper Palette, Typography & 60 FPS Faux-Glass

Read `AGENTS.md` and `PROJECT_SPEC.md` carefully. Phases 0–2 are functional. We are now executing **Phase 3: Aesthetic & Performance Polish** tailored for the Poco C71 (Mali-G57 MP1 1-core GPU).

Execute ONLY Phase 3 with the following requirements:

## 1. Wallpaper Engine (`system/WallpaperEngine.kt`)
- Listen to system wallpaper color changes via `WallpaperManager.addOnColorsChangedListener` (properly unregistered to avoid leaks) and read initial `getWallpaperColors(WallpaperManager.FLAG_SYSTEM)`.
- Extract an `@Immutable AdaptivePalette` containing:
  - `isDarkWallpaper: Boolean` (derived from `HINT_SUPPORTS_DARK_TEXT` and luminance fallback)
  - `primaryTint: Color`, `secondaryTint: Color`, `accentColor: Color`
  - High-contrast `onSurfacePrimary: Color` and `onSurfaceSecondary: Color` guaranteed readable against the current wallpaper.
  - `scrimColor: Color` (subtle top/bottom gradient scrim so typography stays crisp even on busy wallpapers).
- **Zero-Lag Faux-Glass Strategy (Strict Poco C71 Rule):**
  - Do NOT use real-time `Modifier.blur()` on scrollable lists or pager content.
  - Build a reusable `FauxGlassSurface` composable in `ui/theme/FauxGlassSurface.kt` that achieves a refined frosted-glass aesthetic using:
    - Layered translucent adaptive tint derived from `AdaptivePalette` (configurable opacity & dark/light adaptation).
    - Subtle vertical highlight gradient (simulating top glass sheen).
    - Crisp `1.dp` border (`Color.White.copy(alpha = 0.14f)` on dark / `0.28f` on light).
    - Soft rounded corners (`RoundedCornerShape(20.dp)` or configurable).
  - Optionally, if the app ever has wallpaper bitmap read capability without forcing intrusive permissions, pre-blur a 1/8 downscaled bitmap once on `Dispatchers.Default`; otherwise default seamlessly to the pure `WallpaperColors` Faux-Glass shader-free path.

## 2. Typography & Visual Hierarchy (`ui/theme/`)
- Define a refined typographic scale in `ui/theme/Type.kt`:
  - Clock display: light/clean tabular figures (`fontFeatureSettings = "tnum"`) so digits never jitter.
  - Date & metadata: restrained tracking, subtle secondary alpha.
  - VIP app labels: generous breathing room, crisp legibility, consistent row height (`52.dp`–`56.dp`) for comfortable one-handed tapping.
  - Terminal prompt & math output: crisp monospace styling paired with clean sans-serif results.
- Apply subtle, non-distracting spring animations (`Spring.DampingRatioNoBouncy`, `Spring.StiffnessMediumLow`) for overlay reveal, chip interactions, and list state transitions.

## 3. Apply Across All 3 Panes + All Apps Overlay
- Upgrade Pane 0 placeholder card, Pane 1 Home (Clock, VIP list spacing, subtle wallpaper scrim), All Apps Overlay (`FauxGlassSurface` container), and Pane 2 Terminal (input bar, result cards, shortcut chip bar) to use `AdaptivePalette` and `FauxGlassSurface` consistently.
- Add basic appearance preferences in DataStore (`glassOpacity`, `showAppIconsOnHome`, `fontScalePreset: Compact / Comfortable / Large`) accessible from a clean Settings sheet.

## 4. Verification Gate
- Verify ZERO usage of real-time `Modifier.blur()` inside `LazyColumn` or `HorizontalPager` pages.
- Run `./gradlew assembleDebug` and `./gradlew testDebugUnitTest`.
- Report exact output and modified files.
