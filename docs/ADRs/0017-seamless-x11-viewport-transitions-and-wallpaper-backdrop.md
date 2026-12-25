# ADR 0017: Seamless X11-Compose Viewport Transitions, Desktop Wallpaper Backdrops, and Preview Lifecycle

## Status
Accepted (Rewritten December 2026 — aligns fully with Material 3 forward/backward transition spec)

## Context
1. **Hybrid Composition Model**: Aournal++ renders X11 window graphics via Termux-X11's `SurfaceView` (`LorieView`) underneath Jetpack Compose overlays (`FloatingToolbarOverlay`, galleries, and window transition overlays).
2. **Openbox Activation Exposure**: Raw X11 window switches can flash the incoming surface mid-frame while Compose animates.
3. **Prior Spring-Slide & Transition Bugs**: Earlier revisions referenced bouncy `SpringSlideTransition` / `lateralFullWidth` full-width sliding and suffered from:
   - Rapid Alt+Tab tearing down `WindowSwitchTransitionOverlay` via `key(sequence)` and calling `ACTIVATE` twice.
   - Cache-miss async `PixelCopy` races causing double-taps to target the same window twice.
   - Premature `Bitmap.recycle()` in `CanvasScreen`'s `DisposableEffect(Unit)` and eviction loops destroying bitmaps retained by `CanvasViewModel`.
   - Periodic `PixelCopy` cropping fullscreen unassigned notes into split-slot thumbnails and running while dialogs/galleries covered the viewport.
   - Non-idempotent 900ms fallback timeout double-firing `onTransitionFinished`.

---

## Decision

### 1. Material 3 Forward/Backward Screen Transition (`M3Transitions.forwardBackward`)
Per Material 3 transition pattern guidelines (`m3.material.io/styles/motion/transitions/transition-patterns`), Android's **Forward and backward** screen transition uses a **short horizontal slide paired with a clean fade** (zero bouncy spring overshoot on productivity surfaces):
- Centralized in `M3Transitions.kt` (`M3Transitions.forwardBackward`):
  - **Slide**: `30.dp` horizontal offset (`+30dp → 0` / `0 → -30dp` forward; inverted backward), `300ms` (`MEDIUM_2_MS`), `StandardEasing` (`0.2, 0.0, 0.0, 1.0`).
  - **Sequential fade** (no muddy cross-opacity overlap): outgoing fades out `90ms` (`StandardAccelerateEasing`), incoming fades in `210ms` delayed `90ms` (`StandardDecelerateEasing`).
  - **Reduced motion**: non-spatial fade only (`90ms` exit / `120ms` enter).
- Both `WindowSwitchTransitionOverlay` and `FloatingToolbarOverlay` title animations consume `M3Transitions.forwardBackward` with the **same** explicit `isForward` direction (including wrap-around Alt+Tab and `Alt+Shift+Tab`).
- `M3Transitions` remains the single swap seam if/when Material 3 Compose ships physics-backed screen transition tokens (`MotionScheme.standard()`).

### 2. Wallpaper-Backed Visual-Only Overlay
- `WindowSwitchTransitionOverlay` renders the configured desktop wallpaper underneath the sliding preview cards to conceal live X11 switching cleanly.
- Window activation (`ACTIVATE`) is dispatched **immediately** by `WorkspaceWindowCoordinator` → `X11CommandExecutor` on `Dispatchers.IO`; the overlay is purely visual and never invokes `ACTIVATE`.
- An idempotent `AtomicBoolean` per `sequence` plus reducer-side `completedSequence` guard ensures `TransitionCompleted` fires at most once per switch.

### 3. Safe `WindowPreviewStore` Lifecycle & Presentation-Gated Capture
- `CanvasViewModel` owns `WindowPreviewStore`, storing typed `PreviewEntry(bitmap, isFullViewport, width, height)`.
- Premature `Bitmap.recycle()` calls in Compose `onDispose` and LRU eviction are removed (eliminating recycled-bitmap crashes across rotations, transitions, and galleries). Failed `PixelCopy` buffers are recycled strictly inside the failure callback.
- `WindowPreviewStore.resolveCapturePlan(...)` gates all captures:
  - Skips capture whenever any dialog, prompt, gallery, picker, bottom sheet, or transition covers the viewport.
  - In `Single` / `FullscreenOverlay(winId)`, captures **only** `winId` (`isFullViewport = true`) — never crops split slots.
  - In `SplitStage`, saves composite and crops split-slot bitmaps off the Main thread (`Dispatchers.Default`) with `isFullViewport = false`.
- `WindowSwitchTransitionOverlay` uses `ContentScale.Crop` for full-viewport captures and `ContentScale.Fit` on the themed backdrop for split-slot crops so half-screen thumbnails never stretch.

### 4. Z-Index Hierarchy
- `LorieView` / X11 Viewport: `0f`
- `WindowSwitchTransitionOverlay`: `10f`
- `SnapDividerOverlay` (active only in `SplitStage`): `15f`
- `SnapLayoutSegmentHost`: `20f`
- `FloatingToolbarOverlay`: `100f`
- `WindowSwitcherGallery`: `200f`

---

## Consequences
- Cohesive, low-motion Material 3 forward/backward transitions across viewport and toolbar titles (zero spring bounce, zero full-width flash).
- Zero double-`ACTIVATE` races, zero recycled-bitmap crashes across rotations, and accurate preview isolation between fullscreen and split-stage windows.

---

## Amendment (December 2026 — Scope Extension via ADR 0025)
- `M3Transitions.kt` now also centralizes pure frame calculators and timing specs for all in-bounds component motion (`MenuVerticalExpand`, `SnackbarVerticalExpand`, `DialogVerticalExpand`, `evaluatePullToRefreshFrame`, and `evaluateFabTransformFrame`), consumed by `M3VerticalExpandContainer`, `AppPullToRefreshBox`, `AppFabContainerMenu`, `AppSnackbarHost`, `AppToastHost`, and `AppAlertDialog`. See [ADR 0025](0025-m3-vertical-expand-transitions-and-motion-components.md).
