# ADR 0025: Reusable Material 3 In-Bounds Motion Primitives, In-App Toast Overlay, Pull-to-Refresh, and Container-Transform FAB

## Status
Accepted (December 2026)

## Context
Direct inspection of `androidx.compose.material3:material3:1.5.0` sources confirmed a gap between Material 3's design guidelines (`m3.material.io/styles/motion/transitions/transition-patterns` and `components/loading-indicator/overview`) and Compose's built-in implementations:

1. **`DropdownMenu` / `ExposedDropdownMenu` (`Menu.kt`)**: Both perform uniform `scaleX` + `scaleY` + `alpha` from `transformOrigin` with `MotionSchemeKeyTokens.FastSpatial` (elastic bounce) instead of fixed-width vertical expansion away from the anchor edge.
2. **`SnackbarHost` (`SnackbarHost.kt`)**: Uses a `private` `FadeInFadeOutWithScale` doing uniform center scale+fade instead of bottom-edge upward expansion with delayed text fade/glide.
3. **Android `Toast.makeText`**: Since Android 11/12 (API 30–31+), custom toast views are deprecated and SystemUI renders all standard `Toast` instances out-of-process with fixed OS animations and styling. Every `Toast.makeText` call in Aournal++ (71 calls across 21 files) runs inside one of the 5 Compose activities.
4. **`AlertDialog`**: Uses Android's `DialogWindow` OS zoom/fade rather than Material 3's Android fixed-width downward vertical expansion.
5. **`PullToRefreshDefaults.LoadingIndicator` (`PullToRefresh.kt`)**: Slides the full-size circle downward from above the top edge (`translationY = distanceFraction * maxDistance - size.height`) without shifting the scrollable content downward or scaling the indicator in place.
6. **Speed-Dial FAB Menus**: `HomeFloatingActionMenu`, `DocumentHubFab`, and `CloudScreen` duplicated flying pill animations with rotating `+` icons (and `DocumentHubFab` bypassed `reduceAnimations`).

---

## Decision

### 1. Single Pure Math Engine (`M3Transitions.kt`)
All timings, easing curves, fade windows, glide distances, and reduced-motion fallbacks are centralized in pure Host-JVM-testable functions in [M3Transitions.kt](../../app/src/main/java/dev/ilamparithi/aournalpp/ui/animation/M3Transitions.kt):

| Spec | Video Reference | Enter | Exit | Notes |
| :--- | :--- | :--- | :--- | :--- |
| `MenuVerticalExpand` | `GM3-Transitions-TransitionPatterns-7-2-v01.mp4` | `400 ms` `StandardDecelerate` | `200 ms` `EmphasizedAccelerate` | Card fades opaque in `45 ms`, soft leading-edge `DstIn` gradient reveal, `12 dp` unscaled content glide, edge-aware `TOP ↓` / `BOTTOM ↑` via `resolveMenuAnchorEdge`. |
| `SnackbarVerticalExpand` | `GM3-Transitions-TransitionPatterns-7-3-v01.mp4` | `400 ms` `EmphasizedDecelerate` | `150 ms` `EmphasizedAccelerate` | Pill opaque by `16 ms`; text hidden first `55 ms`, fades `55–180 ms` with `+9 dp → 0 dp` glide; exit hides text `15–100 ms` before pill fades `100–150 ms`. |
| `DialogVerticalExpand` | `GM3-Transitions-TransitionPatterns-7-1-v01.mp4` (Android) | `240 ms` `EmphasizedDecelerate` | `150 ms` `EmphasizedAccelerate` | Fixed width downward expand with synchronized Compose scrim (`0 ↔ 0.32f`). |
| `evaluatePullToRefreshFrame` | `m0fcq8u9-Loading-Indicator-Overview-B.mp4` | Continuous (`0 → 1+`) | Continuous settle | Pulls content downward (`76 dp` base + asymptotic resistance past `1.0`) while scaling `ContainedLoadingIndicator` in place (`0 → 1`). |
| `evaluateFabTransformFrame` | `GM3-Transitions-TransitionPatterns-3-5-v01.mp4` | `350 ms` `Emphasized` (width `0–300 ms`, height `50–310 ms`) | `333 ms` `1 − Emphasized` (height `0–220 ms`, width `33–333 ms`) | One unified outer container owns both secondary rows & persistent primary pill; silky S-curve landing on both open & close (50 ms enter height lag / 33 ms exit width lag). |

### 2. Single Reusable Expand Primitive (`M3VerticalExpandContainer.kt`)
- Drives a single linear elapsed-time `Animatable` evaluated through `evaluateVerticalExpandFrame(...)` so card height, card alpha, and content alpha/glide never drift.
- Places the dynamic-height `Modifier.layout` **inside** `Surface` so rounded corners, border, and shadow stay crisp and circular at every height with zero `scaleX`/`scaleY` distortion.
- Shared directly by:
  - `AppMenuPopupHost` → `AppDropdownMenu` (10 callers) & `AppExposedDropdownMenu` (6 callers) in [AppMenuDefaults.kt](../../app/src/main/java/dev/ilamparithi/aournalpp/ui/common/AppMenuDefaults.kt).
  - `AppSnackbarHost` (9 callers) in [AppSnackbarHost.kt](../../app/src/main/java/dev/ilamparithi/aournalpp/ui/common/AppSnackbarHost.kt).
  - `AppToastHost` (5 Activity roots + active dialog overlay) in [AppToastHost.kt](../../app/src/main/java/dev/ilamparithi/aournalpp/ui/common/AppToastHost.kt).
  - `AppBasicAlertDialog` / `AppAlertDialog` (all `AlertDialog` and `BasicAlertDialog` callers) in [AppAlertDialog.kt](../../app/src/main/java/dev/ilamparithi/aournalpp/ui/common/AppAlertDialog.kt).

### 3. Per-Process In-App Toast Overlay (`AppToastController` / `AppToastHost`)
- Pure `AppToastQueue` (`StateFlow<ToastMessage?>`, FIFO, consecutive duplicate suppression, blank guard) is Host-JVM testable per ADR 0018.
- Matches Aournal++'s two-process architecture (`:main` and `:canvas`): each process owns an isolated in-memory queue with zero IPC overhead.
- `activeDialogCount` tracks open `AppBasicAlertDialog` windows so the root Activity `AppToastHost` automatically yields to the topmost modal dialog's `AppToastHost(isDialogHost = true)`—keeping toasts un-dimmed above modal scrims with zero double rendering.

### 4. Dialog Window Animation Handoff
- `AppBasicAlertDialog` clears Android's OS `DialogWindow` transitions (`window.setWindowAnimations(0)`, `window.setDimAmount(0f)`) and intercepts Back / scrim taps to play the `150 ms` collapse + scrim fade-out before invoking the caller's `onDismissRequest`.

### 5. In-Place Pull-to-Refresh (`AppPullToRefreshBox`)
- Reuses `material3:1.5.0`'s native morphing `ContainedLoadingIndicator` while replacing `PullToRefreshDefaults.LoadingIndicator`'s off-screen slide with content pull-down (`translationY`) + centered in-place scale/alpha growth across `HomeScreen`, `DocumentHubScreen`, and `FolderBrowserDialog`.

### 6. Unified Persistent Container-Transform FAB (`AppFabContainerMenu`)
- Eliminates all three duplicated speed-dial implementations (`HomeFloatingActionMenu`, `DocumentHubFab`, `CloudScreen`) in favor of one reusable persistent container-transform menu.

### 7. Strict Reduced-Motion & Accessibility Contract
- Every component above reads `LocalMotionPreferences.current.reduceAnimations` (combining in-app pref + `Settings.Global.ANIMATOR_DURATION_SCALE` + `TRANSITION_ANIMATION_SCALE` per `ReduceMotionProvider.kt`):
  - Vertical-expand containers keep full height (`1f`), zero vertical glide (`0f`), and run a short non-spatial fade (`120 ms` enter / `90 ms` exit).
  - `AppPullToRefreshBox` keeps content stationary (`0 dp`), disables shape morphing, and renders a simple static/standard `CircularProgressIndicator` toggled by opacity.
  - `AppFabContainerMenu` disables spatial morphing/sliding and fades cleanly (`120 ms` / `90 ms`).
- `AppSnackbarHost` and `AppToastHost` preserve TalkBack `LiveRegionMode.Polite`, `dismiss` semantic actions, and `AccessibilityManager.calculateRecommendedTimeoutMillis(...)` (ADR 0015).

---

## Consequences
- **Zero duplicated animation logic**: Menus, exposed dropdowns, snackbars, in-app toasts, dialogs, pull-to-refresh, and FAB menus each route through a single primitive backed by pure Host-JVM-tested math.
- **Full visual consistency**: Every popup, toast, snackbar, dialog, pull-to-refresh, and FAB menu matches the M3 reference motion videos while respecting Android Accessibility reduced-motion settings.
- **Trade-off**: `AppAlertDialog` plays its exit collapse automatically for Back press and scrim-tap dismissals; callers that synchronously flip `showDialog = false` inside a confirm button lambda close immediately without delaying action execution.
- **Testing**: Pure spec invariants, frame interpolation, anchor-edge detection, reduced-motion guarantees, and toast queue behavior are covered by `M3TransitionsTest` and `AppToastControllerTest` (ADR 0018).
