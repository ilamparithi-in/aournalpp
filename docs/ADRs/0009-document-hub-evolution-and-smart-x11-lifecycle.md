# ADR 0009: Material 3 Expressive Document Hub, Responsive Navigation Shell, Headless Thumbnails & Smart X11 Lifecycle

## Status
Accepted

## Context
1. **Material 3 Expressive (M3E) & Responsive Form Factors**: Tablet, foldable, and desktop-class display environments require adaptive multi-column layouts and responsive navigation rails to avoid wasted horizontal space while maintaining mobile bottom bar ergonomics.
2. **Document Hub Operations & File Hierarchy**: Users need deep subfolder navigation (`~/Notes/<Subject>/`), custom folder metadata and pinning (`.aoppfolder`), batch actions (select all, invert, batch PDF/note share), and a non-destructive Trashcan (`.Trash/`) with restore support.
3. **Headless Page-0 Previews**: Users need visual thumbnail previews for `.xopp`, `.xoj`, and `.pdf` notes without starting an X11 display session.
4. **Strict Format Ingestion**: To prevent file manager clutter, only files openable by Xournal++ (`.xopp`, `.xoj`, `.pdf`) should be indexed, ignoring non-openable hidden system files.
5. **Smart X11 Back Gesture & Lifecycle**: When pressing Back in canvas mode, the system should trigger Xournal++'s native `Ctrl+Q` close sequence (which shows GTK's native Save/Discard/Cancel dialog if unsaved). In case of X11 freeze, 3 rapid back presses trigger an emergency force close dialog that is immune to accidental dismissal by subsequent back taps.

## Decision

1. **Responsive Material 3 Expressive Shell (`MainAppShell.kt` & `AppTab.kt`)**:
   - Implemented in `MainAppShell.kt` using `BoxWithConstraints`:
     - Width >= 600dp (Tablets / Landscape): Left `NavigationRail` with expressive icon containers and page titles.
     - Width < 600dp (Phones / Portrait): Bottom `NavigationBar`.
   - Visible tabs (`computeVisibleAppTabs`): **Home** (`HOME`), **Notes** (`FILES`), **Cloud** (`CLOUD`), and **Settings** (`SETTINGS`), plus **Workspace** (`WORKSPACE`, `ActiveWorkspacePortalScreen`) when a canvas session is running. Stage layout rendering and foreground overlay awareness follow ADR 0016 and ADR 0024. **About & Licenses** is nested inside Settings (see ADR 0021).

2. **Headless Page Previews (`ThumbnailManager.kt`)**:
   - Utilizes Android's native `android.graphics.pdf.PdfRenderer` for PDFs and `XoppParser` + `XoppNativeRenderer` (with headless fallback) for `.xopp` / `.xoj` notes.
   - Disk-cached as **WebP** (`WEBP_LOSSY` quality 82 for 600px `RGB_565` standard thumbnails; quality 92 for 1200px `ARGB_8888` `_hq` previews used on Home recent notes) in `cacheDir/thumbnails/`, with configurable **First Page / Last Page** mode (`PREF_THUMBNAIL_PAGE_MODE`). See ADR 0022 for threading, caching, and scroll-contention architecture.

3. **Subfolders, `.aoppfolder` Metadata & Trashcan (`DocumentRepository.kt`)**:
   - Strictly scans `.xopp`, `.xoj`, and `.pdf` formats.
   - Folder theming and pinning supported via `.aoppfolder` (`{"color": "#...", "pinned": true}`).
   - Non-destructive `.Trash/` directory storing deleted notes and `.trash_manifest.json` mapping original absolute paths for 1-tap restore.

4. **Multi-Selection & Batch Operations (`DocumentHubScreen.kt`)**:
   - Long-press contextual action bar: Select All, Invert Selection, Batch Export to PDF, Batch Share as PDF, Batch Share as `.xopp`, and Batch Move to Trash.
   - Hero greeting, recent note jump-back card, and quick-action speed pills (*New Note*, *Import PDF*, *New Folder*).

5. **Smart Native X11 Back Button & Non-Dismissible Force Close (`CanvasActivity.kt` & `CanvasSessionManager.kt`)**:
   - Back button transmits `Ctrl+Q` via `xdotool` to trigger GTK's native save confirmation dialog.
   - `CanvasSessionManager.setOnProcessExitListener` automatically finishes the activity when Xournal++ terminates cleanly.
   - 3 back presses in 2s activates an emergency force close dialog configured with `DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)` so that 4th and subsequent back presses cannot dismiss the prompt.

## Backwards Compatibility
- All Jetpack Compose Material 3 Expressive components, spring physics animations, and shape tokens are bundled directly in the APK and run across all supported Android versions down to `minSdk` (API 26 / Android 8.0 Oreo).
- Dynamic system wallpaper colors (`dynamicColor`) activate on Android 12+ (API 31+), gracefully falling back to curated Material 3 Expressive palettes on Android 8–11.

---

## Amendments

### Amendment (Decoupling System Back Gesture from Window Termination)
- **Context**: As multi-window workflows and instant-resume capabilities evolved, triggering `Ctrl+Q` or terminating the X11 session on every Android system Back gesture created friction, inadvertently closed notes, and prevented instant session resume from the Document Hub.
- **Decision Update (§ 5)**:
  - **System Back Gesture (`handleSmartBackPress`)**: Now dismisses active modal/dialog popups if present. If no dialog is open, it calls `navigateBackToHome()`, returning to the Document Hub while keeping the X11 session alive in the background for instant resumption.
  - **Explicit Window Close (`handleCloseWindow`)**: The `Ctrl+Q` close sequence and the 3-rapid-tap emergency force-close dialog trigger (3 presses within 2 seconds) were migrated from the system back gesture to the explicit Window Close button on the floating header and multi-window switcher gallery.

### Amendment (December 2026 — Shell Decomposition & Trash Hardening)
- `MainActivity` was decomposed into `MainAppShell`, `MainActivityEmergencyManager`, `MainActivityIntentHandler`, and `HomeViewModel` (`1a7eb5c`, `0182695`).
- Trash handling moved into `TrashRepository` with atomic `.trash_manifest.json` updates under `manifestLock` and canonical path verification (`6390950`, `208eaf7`).

