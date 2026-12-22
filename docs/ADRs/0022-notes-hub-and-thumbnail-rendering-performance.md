# ADR 0022: Notes Hub and Thumbnail Rendering Performance Architecture

## Status
Accepted

## Context
1. **Notes Hub Scroll Jank & Recomposition Churn**: During scrolling, Compose recomposed unchanged note/folder cards because domain models (`NoteDocument`, `FolderItem`, `AutosaveInfo`) were unstable, cards allocated `TooltipBox`, `Animatable`, `TextMeasurer`, and per-card action strings on every item, and file stat/format calls ran repeatedly on the UI thread.
2. **Thumbnail UI Contention & Memory Overhead**: Unbounded thumbnail rendering competed with the UI thread and RenderThread, triggered double GZIP decompression on Grid View misses, stored heavy 400px PNGs on disk, lacked a memory cap on embedded `.xopp` preview extraction, and called `PdfRenderer` without synchronization.
3. **Preview Quality vs. Memory Balance**: Home screen hero/collage previews need crisp high-resolution imagery, whereas dense Notes Hub grids need low-RAM, fast-scrolling thumbnails. Users also wanted control over whether previews show the **First Page** or **Last Page** of multi-page notes and PDFs.

---

## Decision

### 1. Compose Stability & Off-Main-Thread Card Metadata (`50091e6`, `c74206a`)
- Annotated `NoteDocument`, `FolderItem`, and `AutosaveInfo` with `@Immutable` so Compose skips unchanged cards reliably.
- Precomputed formatted date, size, and relative timestamp strings off the main thread in `DocumentRepository` and `TrashRepository`, caching `fileType` once and avoiding duplicate `lastModified()`/`length()` syscalls.
- Introduced `@Immutable` `NoteActionLabels` / `FolderActionLabels` (`NoteCardSemantics.kt`) to resolve localized menu/action labels once per screen instead of per card.
- Replaced heavyweight per-card `TooltipBox` wrappers with lightweight Material 3 `IconButton` + `Modifier.minTouchTarget()`, flattened nested card `Surface` nodes, and split `InteractiveMarqueeText` so idle cards render a plain `Text` with zero animation allocations.
- Added `contentType` keys and hoisted stable action lambdas in lazy grids/lists.

### 2. Dual-Tier WebP Thumbnail Pipeline (`ThumbnailManager.kt`)
- **Format & Quality Tiers (`1cac103`)**:
  - Standard Notes Hub thumbnails: `THUMBNAIL_WIDTH = 600`, `Bitmap.Config.RGB_565`, disk-cached as `WEBP_LOSSY` (quality `82`; `Bitmap.CompressFormat.WEBP` on API < 30).
  - Home screen recent-note HQ previews: `HIGH_QUALITY_THUMBNAIL_WIDTH = 1200` (`_hq` cache key suffix), `Bitmap.Config.ARGB_8888`, disk-cached as `WEBP_LOSSY` (quality `92`).
- **Multi-Tier Caching**:
  - Tier 0 (`embeddedCache`): `MemoryLruCache` capped at **16 MB** for embedded `.xopp` preview bitmaps.
  - Tier 1 (`strongCache`): bounded `MemoryLruCache` for decoded `ImageBitmap`s, demoting evicted entries to Tier 2 (`softCache`, `ConcurrentHashMap<String, SoftReference<ImageBitmap>>`).
  - Tier 3 (disk): `cacheDir/thumbnails/` capped at **48 MB** (`MAX_CACHE_BYTES`).
- **Contention-Free Threading**:
  - `diskReadDispatcher`: `Dispatchers.IO.limitedParallelism(2)` for fast WebP cache decoding.
  - `renderDispatcher`: shared 2-thread `THREAD_PRIORITY_BACKGROUND` executor so UI and RenderThread win CPU scheduling.
  - Single background disk-write path: calls `prepareToDraw()` and returns freshly rendered bitmaps immediately while compressing WebP asynchronously to disk.
  - `pdfRenderMutex`: serializes all `PdfRenderer` invocations to prevent native contention/crashes.
- **Scroll-Settled Prefetching**: Defers Notes Hub thumbnail prefetching until scrolling settles via `snapshotFlow { isScrollInProgress }`, eliminating eager 32-item folder-load bursts. Checks memory/disk WebP cache directly in `rememberNoteThumbnail` to prevent double GZIP decompression and double recomposition.

### 3. Renderer Separation & Allocation Discipline (`XoppParser` / `XoppNativeRenderer`)
- Separated streaming XML parsing (`XoppParser`) from Android `Canvas` rendering (`XoppNativeRenderer`, `1ccb461`), enabling pure host JVM parser tests (`XoppParserTest`).
- Reuses `Path`, `Paint`, `RectF`, and `PorterDuffXfermode` instances; hoists `whitespaceRegex`; renders PDF backgrounds directly into the target bitmap; bounds `textBuffer`; and recycles temporary bitmaps in `finally` blocks (`27563de`, `1cac103`).
- Decodes `FloatingPreviewOverlay` bitmaps off the main thread (`1cac103`).

### 4. First / Last Page Thumbnail Mode (`1cac103`)
- Added `AppPreferences.PREF_THUMBNAIL_PAGE_MODE` (`AppearanceCanvasSettingsScreen`) wired to `ThumbnailManager.showLastPageFlow: StateFlow<Boolean>`.
- Cache keys encode the page-mode variant so switching modes never serves stale previews.
- `XoppParser.parsePage` supports streaming last-page selection alongside standalone PDF last-page rendering.

### 5. Non-Blocking App Startup & Main-Thread I/O Removal (`50091e6`, `d2e00d2`, `208eaf7`)
- Delays initial background cloud sync check by 2500ms at launch with `THREAD_PRIORITY_BACKGROUND`.
- Removed `Process.setThreadPriority` mutation of shared `Dispatchers.IO`.
- Moved `SettingsActivity.onPause()`, `BackupScheduler.updateSchedules()`, emergency/autosave checks, `BootstrapViewModel` initialization, dialog file stats, and `WorkspaceStageTile` preview loading onto injected IO dispatchers.

---

## Consequences
- Eliminates Notes Hub scroll jank and double decompression on thumbnail cache misses.
- Keeps standard grid memory footprint compact (`RGB_565` + 16 MB embedded cache cap) while delivering sharp 1200px `ARGB_8888` previews on Home.
- First/last page preference updates previews deterministically across `.xopp`, `.xoj`, and `.pdf` documents.
- Supersedes the earlier 400px PNG description in [ADR 0009](0009-document-hub-evolution-and-smart-x11-lifecycle.md).
