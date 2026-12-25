# ADR 0016: Multi-Window Management, Binary Watcher IPC, and Floating Toolbar Switcher

## Status
Accepted (Rewritten December 2026 — supersedes legacy `WINDOWS:` text IPC & inline Canvas effects)

## Context
The original multi-window implementation suffered from structural defects across Compose, `CanvasViewModel`, `ProcessSupervisor`, and `xopp-title-watcher.c`:
1. **Conflating split mode with foreground visibility**: Opening an unassigned fullscreen 3rd note while two notes remained in `SPLIT_TWO` caused the `LorieView` `OnTouchListener`, invisible `SnapDividerOverlay`, periodic `PixelCopy` cropper, and `process_snap_batch` to treat the fullscreen note as part of the split stage—stealing focus and raising the split windows on every tap or drag.
2. **State split-brain & Main-thread IPC**: `SnapLayoutManager` lived inside Compose `remember {}` while `CanvasViewModel` held copies, `LaunchedEffect(activeWindow?.id)` triggered redundant re-snaps (even during silent background `saveWindowForShare`), and 14 call sites invoked supervisor IPC directly on the Main thread.
3. **Fragile delimiter-based IPC**: `WINDOWS:<active>|<id>:<title>...` broke whenever filenames contained `|` or `:`, merged `stderr` into `stdout`, lacked `lastActiveDocumentId` when dialogs held focus, and subscribed `PropertyChangeMask` only to the active window.
4. **Racy X11/Openbox operations**: Unmaximize `ClientMessage`s raced with immediate `XMoveResizeWindow`, `activate_window` raced raw `XSetInputFocus` / `XRaiseWindow` against Openbox (capable of burying modal dialogs), and `process_snap_batch` forcibly activated `batch_windows[0]` whenever `current_active` lay outside the batch.
5. **Icon clarity**: The switcher button used isometric `Icons.Default.Layers` instead of two stacked rectangles, and the snap button fell back to a static `Icons.Default.GridView` icon.

---

## Decision

### 1. Explicit `ForegroundPresentation` & `WorkspaceWindowCoordinator`
- `CanvasViewModel` owns a single `WorkspaceWindowCoordinator` (pure reducer + effect planner, `@JvmOverloads constructor` per ADR 0018) exposing `StateFlow<WorkspaceUiState>`.
- Foreground visibility is modeled explicitly as `ForegroundPresentation`:
  - `Single`: One maximized document window (`decorated = !toolbarEnabled`).
  - `SplitStage`: Tiled non-overlapping windows from the active snap layout (`decorated = false`).
  - `FullscreenOverlay(windowId)`: An unassigned (`n+1`th) window displayed fullscreen above an intact background split group (`decorated = !toolbarEnabled`).
  - `UnlockedDesktop`: Free-floating, decorated (`decorated = true`), unmaximized windows with cascaded safe bounds.
- Every subsystem derives its behavior from `presentation`:
  - **Touch-to-focus**: Active strictly in `SplitStage`. Finger/mouse taps on an inactive slotted pane consume the full gesture (`ACTION_DOWN` → `ACTION_UP`/`ACTION_CANCEL`) and focus the pane. Stylus/eraser writes (`TOOL_TYPE_STYLUS`, `TOOL_TYPE_ERASER`) activate the pane and pass straight through to `LorieView`. In `FullscreenOverlay`, `Single`, and `UnlockedDesktop`, touches always forward straight to X11.
  - **`SnapDividerOverlay`**: Visible/active strictly in `SplitStage`; double-tap resets **only the tapped divider** to its `defaultRatio`.
  - **Resize / Close**: Background split updates during `FullscreenOverlay` emit `raise = false, focusWindowId = null` so the overlay window never loses focus.
  - **Picker protection**: Entering a split layout defers stripping window decorations until all slots are confirmed; opening a new window while `SnapLayoutSegmentHost` is open does not maximize/activate it behind the picker.
  - **Focus isolation**: `WindowsSnapshotChanged` never triggers layout re-snaps solely on focus changes, keeping `saveWindowForShare` completely side-effect-free.

### 2. Single-Lane IO Execution (`X11CommandExecutor`)
- All X11/Openbox side effects flow through `X11CommandExecutor` on an injected `ioDispatcher` (zero Main-thread supervisor calls).
- Continuous divider drag batches are frame-coalesced (`≤ 60 Hz`) and Openbox `rc.xml` updates are latest-wins coalesced behind a `Mutex` with atomic temp-file writes (`rc.xml.tmp` → `renameTo`).

### 3. Binary Watcher Wire Protocol v2 (`BinaryWindowWatcherCodec` & `xopp-title-watcher.c`)
- Replaced delimiter text IPC (and JSON overhead) with an **8-byte big-endian length-prefixed binary protocol** (`--protocol=v2`), with `stderr` separated from `stdout` (`redirectErrorStream(false)`):
  - Header: `magic (0xA0) | version (0x02) | msgType (u8) | flags (u8) | payloadLen (u32 BE, <= 8192)`.
  - Strings encoded as `u16 byteLen + raw UTF-8 bytes` (zero escaping, 100% immune to `|`, `:`, quotes, newlines, and UTF-8).
  - Messages: `HELLO (0x01)` (capability handshake with automatic legacy v1 fallback for older bootstrap binaries), `WINDOWS_SNAPSHOT (0x02)` (including `active_wid`, `last_doc_wid`, `_NET_CLIENT_LIST_STACKING`, maximized/decorated/active flags), `DIALOG_STATE (0x03)`.
  - Commands: `SNAP_BATCH (0x10)` (explicit `RAISE`, `UNMAXIMIZE`, and `focus_wid` — never auto-steals focus), `APPLY_WINDOW_STATE (0x11)`, `ACTIVATE (0x12)` (explicit `RESPECT_DIALOGS` flag; delegates stacking/focus cleanly to Openbox via `_NET_ACTIVE_WINDOW`), `CLOSE (0x13)`.
- `xopp-title-watcher.c` subscribes `PropertyChangeMask | StructureNotifyMask` on **all** managed document windows, performs bounded (`≤ 80ms`) unmaximize settlement before `XMoveResizeWindow`, and tracks `last_active_document_window` independently of modal dialogs.
- `ProcessSupervisor` implements `WindowManagerGateway` (ADR 0018), holds `PendingActivation` atomically (`AtomicReference`), uses `MutableStateFlow.update`, clears broken pipe writers immediately for restart, and removes dead `KEY_ACTIVE_SNAP_LAYOUT` / `KEY_SNAP_LAYOUT_RATIOS` keys.

### 4. Toolbar Switcher, Hardware Alt+Tab, Gallery & Icons
- **Window Switcher Icon**: Shared `WindowSwitcherIcon` rendering **2 stacked overlapping rounded rectangles** (replaces isometric `Icons.Default.Layers`) across live toolbar and Settings.
- **Snap Layout Icon**: Shared dynamic `SnapLayoutPreviewIcon` rendering the active layout's normalized slots (see ADR 0024).
- **Hardware `Alt+Tab` / `Alt+Shift+Tab`**: Intercepted in `CanvasActivity.dispatchKeyEvent` strictly while `hasWindowFocus()` is `true` (compatible with `android:resizeableActivity="true"`, `launchMode="singleTask"`, `process=":canvas"`), consuming matching `KEYCODE_TAB` `ACTION_UP` and releasing in-flight `Alt` keys in X11.
- **Rapid Alt+Tab**: Tracks `pendingSwitchTargetId` independently of transition overlay visibility and cycles from `lastActiveDocumentId` when dialogs are open.
- **Active Workspace Portal**: `ActiveWorkspaceState` now persists `activeLayoutId`, `isMirrored`, `foregroundPresentation`, and `overlayWindowId` so `ActiveWorkspacePortalScreen` and `WorkspaceStageTile` accurately reflect `FullscreenOverlay` and mirrored/custom layouts.

---

## Consequences
- Fullscreen unassigned notes opened above split layouts remain 100% interactive across taps, stylus input, drags, rotations, and closes.
- Zero Main-thread X11 stalls, zero filename-delimiter corruption, and atomic non-stealing window batch operations.
- Fully Host-JVM-testable coordinator, binary codec, and geometry engine (ADR 0018).
