# ADR 0021: Adaptive Settings Architecture, M3 Expressive Controls, and Cross-Process Preferences

## Status
Accepted

## Context
1. **Monolithic Settings Screen**: `SettingsActivity` originally rendered all preferences inside a single scrolling screen, making stylus, toolbar, display, cloud, storage, and diagnostics options hard to discover and awkward on wide tablet screens.
2. **SharedPreferences Split-Brain Between `:main` and `:canvas`**: `:app` previously wrote preferences to `"aournalpp_general"` while `:runtime-manager` read `"aournal_prefs"`, causing runtime settings (GTK scale, locale, display, IME auto-show) to silently fail to synchronize across processes.
3. **Opaque Restart Requirements**: Modifying startup-bound runtime settings (UI scale, locale, GTK theme, notes directory) while an X11 canvas session was already running produced no feedback, leading users to assume settings were broken.
4. **Diagnostics & Environment Transparency**: Users and contributors needed an in-app way to inspect runtime logs and installed bootstrap packages (`bootstrap_manifest.json`) without connecting ADB.

---

## Decision

### 1. Adaptive 2-Pane Settings Architecture (`SettingsNavigationHost`)
- Restructured settings into 8 modular `SettingsCategory` destinations (`24309c5`, `dec128a`):
  - `FILES_STORAGE`, `CLOUD_BACKUP_SYNC`, `APPEARANCE_CANVAS`, `TOOLBAR`, `INPUT_STYLUS`, `DISPLAY_KEYBOARD`, `SYSTEM_MAINTENANCE`, and `ABOUT` (absorbing the former standalone About root tab).
- Uses `BoxWithConstraints` to switch between:
  - **2-Pane Master-Detail** on screens `>= 720dp` (tablets/landscape).
  - **Single-Pane Push/Pop** navigation on compact screens `< 720dp`, with direction-aware spring transitions (`SettingsTransitionHelper`).

### 2. Standardized Material 3 Expressive Control Library
- Adopted reusable expressive controls across settings screens (`0cf2e26`–`1a5d4e7`, `b771333`):
  - `ConnectedButtonGroup`: spring-driven weight expansion, corner morphing, and reduced-motion fallbacks.
  - `ExpressiveSlider`: M3 spec track/handle/stop indicator.
  - `ValueEditPill` / `DecimalValueEditPill`: bounded inline numeric entry with clamping and limit feedback.
  - `SettingsIconBadge` backed by `AccessibleColorUtils` for WCAG contrast collision resolution.
  - `SettingsSwitchListItem` with explicit switch semantics and checkmark thumb icons.
- Configured appropriate `KeyboardType` and `ImeAction` across text inputs (e.g., `KeyboardType.Password` for secrets, `ae30eca`).

### 3. Unified Cross-Process Preferences (`aournal_prefs`)
- Aligned `AppPreferences.PREFS_GENERAL` to `"aournal_prefs"` to match `:runtime-manager` (`0c4e651`).
- Automatically migrates legacy `"aournalpp_general"` entries into `"aournal_prefs"` on app launch.
- Broadcasts `ACTION_AOURNAL_PREFS_CHANGED` so the `:canvas` process applies dynamic settings immediately.

### 4. Active Session Restart Notice (`ActiveSessionTracker`)
- Records the baseline configuration of restart-requiring preferences (UI scale, locale, GTK theme, notes directory) when a canvas session starts (`367280a`).
- Surfaces a restart notice only when current values diverge from the session baseline, automatically clearing it if the user reverts those settings.
- Persists active session metadata using `org.json.JSONObject` (replacing legacy regex parsing, `188d8ae`).

### 5. Built-In Diagnostics & Environment Inspector
- **`LogManagerScreen` / `LogManagerViewModel`** (`1b95988`, `27563de`): Off-main-thread log filtering, crash reporting, and log sharing (via `cacheDir/shared_logs/`). Uses `@JvmOverloads` injectable `mainDispatcher` per ADR 0018.
- **`EnvironmentInfoScreen`** (`1b8b8f5`): Reads `bootstrap_manifest.json` so users can inspect installed bootstrap packages and versions directly in Settings.

---

## Consequences
- Tablets get a native 2-pane settings experience while phones stay clean and navigable.
- Eliminates silent cross-process preference drift between `:main` and `:canvas`.
- Users receive clear, accurate feedback when a canvas restart is required versus when changes apply live.
- Troubleshooting is self-contained inside the app without requiring ADB.
- `SettingsCategory` titles and descriptions resolve from `strings.xml` (`pref_cat_*`) in full compliance with [ADR 0014](0014-localization-and-string-resource-architecture.md).
