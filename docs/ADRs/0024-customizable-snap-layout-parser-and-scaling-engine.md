# ADR 0024: Customizable Snap Layout Parser, Schema v3, and Normalized Scaling Engine

## Status
Accepted

## Context
Aournal++ supports tiled multi-window note layouts (`SPLIT_TWO`, `SPLIT_THREE`, `GRID_FOUR`, and custom user-defined layouts) across tablets and phones in arbitrary orientations and split-screen window sizes. Previously:
1. `SnapLayoutConfigFile.kt` performed minimal parsing with no semantic validation (unknown divider references, invalid `DividerOrientation` exceptions, overlapping/out-of-bounds/zero-area slots, or oversized file DoS risk).
2. `SnapLayoutManager.resolveAnchor` used naive `contains("-")` / `contains("+")` string splitting, failing on nested expressions like `min(1.0 - v1, h1)` or chained arithmetic.
3. Toolbar icons, dropdown previews, `WorkspaceStageTile`, and `ActiveWorkspacePortalScreen` hardcoded 2/3/4-window branches instead of interpreting normalized layout definitions—causing mirrored and custom layouts to diverge across surfaces.

---

## Decision

### 1. Declarative Normalized Schema (`snap_layouts.json` v3)
- Stored in app-private `filesDir/config/snap_layouts.json` via canonical bounds check (`resolveSafeChild`, ADR 0019) and atomic temp-file write (`snap_layouts.json.tmp` → `renameTo`).
- **All coordinates are strictly normalized `0.0..1.0` fractions** of the live viewport (zero hardcoded pixel values), with optional `gapDp`, `builtIn`, `role`, `mirroredLandscape`, and `mirroredPortrait`.
- Human-editable JSON v3 is retained on disk (zero new dependencies via Android's `org.json`) with automatic migration from v2 configs.

### 2. Recursive-Descent Anchor Expression Parser (`AnchorExpressionParser.kt`)
Compiles each anchor string once into an immutable `AnchorExpr` AST supporting:
```text
expr   := term (('+' | '-') term)*
term   := NUMBER | IDENT | 'min(' expr ',' expr ')' | 'max(' expr ',' expr ')' | '(' expr ')'
```
Runtime evaluation during divider drags, viewport resizes, and icon drawing performs pure float arithmetic with zero string parsing.

### 3. Strict Validator (`SnapLayoutValidator.kt`)
Rejects malformed or unsafe configs (falling back gracefully to built-in defaults or returning structured errors on custom import):
- Max file size `256 KB` (ADR 0019 DoS guard).
- Layout ID matching `^[a-z0-9_-]{1,32}$`, unique IDs across config list.
- `minWindows` and slot counts bounded to `2..8`, exact index set `0 until slots.size`.
- Valid `DividerOrientation` (`VERTICAL` | `HORIZONTAL`), finite ratios within `[0.05, 0.95]`, `minRatio < maxRatio`, `defaultRatio in minRatio..maxRatio`.
- Known divider references in all slot and divider expressions.
- Non-degenerate, in-bounds `[0, 1]`, non-overlapping slot rectangles at default ratios.

### 4. Unified Normalized Scaling Engine (`SnapGeometryEngine.kt`)
Single pure-JVM engine shared by every surface:
- **`normalizeSlots`**: Evaluates `0.0..1.0` slot rects for any orientation/mirror/divider state.
- **`calculateGeometries`**: Scales normalized rects onto integer viewport pixels with edge-aligned rounding (zero 1px gaps or rounding overlap) and optional gap inset.
- **`findSwitchTarget`**: Pure hit-tester returning `null` whenever `presentation != ForegroundPresentation.SplitStage`.
- **`resolveEffectiveSlotMap`**: Shared between Canvas and `ActiveWorkspacePortalScreen` so stage panes and stashed shelves always agree.
- **`SnapLayoutPreviewIcon`**: Renders **any** built-in or custom parsed `SnapLayoutConfig` dynamically inside the floating toolbar button, dropdown menu, and Settings preview.
- **`WorkspaceStageTile`**: Positions stage panes directly from scaled `SnapGeometryEngine.calculateGeometries` rects (zero hardcoded 2/3/4 branches).

---

## Consequences
- Any custom layout defined in normalized coordinates scales accurately across any phone, tablet, emulator, orientation, or Android multi-window size.
- Toolbar icons, dropdown previews, X11 window tiling, divider handles, and the Active Workspace Portal can never drift out of sync.
- Custom layout parsing is deterministic, injection-safe, DoS-bounded, and exhaustively testable on Host JVM (ADR 0018).
