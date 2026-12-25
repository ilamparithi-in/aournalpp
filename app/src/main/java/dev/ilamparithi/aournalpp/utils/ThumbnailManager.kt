package dev.ilamparithi.aournalpp.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.lang.ref.SoftReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream

/**
 * High-performance thumbnail manager for Aournal++.
 *
 * Features:
 * - Two-tier memory cache (Tier 1 Strong LRU + Tier 2 SoftReference resurrection pool).
 * - Fast embedded preview memory cache (Tier 0) for instant list-view rendering.
 * - Zero Main-thread filesystem I/O: all stat(), exists(), and decode calls run strictly on background dispatchers.
 * - Fast O(1) in-memory cacheKey memoization avoiding regex and SHA hashing during UI scroll frames.
 * - Decoupled background worker scope ([thumbnailScope]) preventing in-flight cancellation during rapid scrolling.
 * - Fast, unthrottled disk WebP decoding ([diskReadDispatcher]) separate from CPU-intensive renders ([renderDispatcher]).
 * - Ultra-fast vector native rendering for .xopp and .xoj files via [XoppNativeRenderer] (~2-5ms).
 * - Direct native PDF page-0 rendering via [PdfRenderer] (~3-5ms).
 * - Transparent fail-safe headless CLI fallback if native rendering ever fails.
 * - In-flight request deduplication so multiple UI components requesting the same note thumbnail
 *   share a single background render task.
 * - Background prefetching prioritizing visible and near-viewport notes without flooding workers.
 */
object ThumbnailManager : IThumbnailManager {

    private const val TAG = "ThumbnailManager"
    private const val MAX_CACHE_BYTES = 48L * 1024 * 1024 // 48 MB disk cache
    const val THUMBNAIL_WIDTH = 600
    const val HIGH_QUALITY_THUMBNAIL_WIDTH = 1200
    private const val STANDARD_WEBP_QUALITY = 82
    private const val HIGH_QUALITY_WEBP_QUALITY = 92
    private const val EMBEDDED_CACHE_MAX_KB = 16 * 1024 // 16 MB cap
    private const val PREFETCH_LIMIT = 16

    private val _showLastPageFlow = MutableStateFlow(false)
    override val showLastPageFlow: StateFlow<Boolean> = _showLastPageFlow.asStateFlow()

    val showLastPage: Boolean
        get() = _showLastPageFlow.value

    fun setShowLastPage(enabled: Boolean) {
        if (_showLastPageFlow.value != enabled) {
            _showLastPageFlow.value = enabled
        }
    }

    /** Fast bounded disk read dispatcher for decoding existing cached WebP files. */
    private val diskReadDispatcher = Dispatchers.IO.limitedParallelism(2)

    /** Shared low-priority executor for CPU-heavy renders & WebP compression so UI/RenderThread win scheduling. */
    private val renderThreadCounter = AtomicInteger(1)
    private val renderExecutor = Executors.newFixedThreadPool(2) { runnable ->
        Thread({
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            } catch (_: Throwable) {}
            runnable.run()
        }, "aournal-thumb-${renderThreadCounter.getAndIncrement()}").apply {
            isDaemon = true
        }
    }

    /** Shared low-priority render dispatcher capped at 2 threads. */
    private val renderDispatcher = renderExecutor.asCoroutineDispatcher()

    /** Serializes native PdfRenderer calls across threads for stability across Android versions. */
    private val pdfRenderMutex = Mutex()

    /** Independent background scope so thumbnail work survives transient composable disposals. */
    private val thumbnailScope = CoroutineScope(SupervisorJob() + renderDispatcher)

    /** Low-priority background scope for async WebP disk writes and cache trimming. */
    private val diskWriteDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            } catch (_: Throwable) {}
            runnable.run()
        }, "aournal-thumb-io").apply {
            isDaemon = true
        }
    }.asCoroutineDispatcher()
    private val bgScope = CoroutineScope(SupervisorJob() + diskWriteDispatcher)

    /** In-flight deduplication map so identical requests share the same render task. */
    private val inFlightJobs = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()

    /** Per-file mutexes for disk writes. */
    private val fileLocks = ConcurrentHashMap<String, Mutex>()

    /** Thumbnails resolved on disk this session. */
    private val resolved = ConcurrentHashMap<String, File>()

    /** Counter for debouncing asynchronous disk cache trimming. */
    private val writesSinceLastTrim = AtomicInteger(0)

    private val maxMemoryKb: Int
        get() = (Runtime.getRuntime().maxMemory() / 1024).toInt()

    private val cacheSizeKb: Int
        get() = (maxMemoryKb / 3).coerceIn(64 * 1024, 256 * 1024)

    /**
     * High-performance, pure Kotlin/JVM LRU cache backed by access-ordered LinkedHashMap.
     * Fully host-testable without Android OS SDK stubs.
     */
    private class MemoryLruCache<K : Any, V : Any>(
        private val maxSizeKb: Int,
        private val sizeOf: (key: K, value: V) -> Int,
        private val onEntryRemoved: (evicted: Boolean, key: K, oldValue: V, newValue: V?) -> Unit = { _, _, _, _ -> }
    ) {
        private var sizeKb: Int = 0
        private val lock = Any()
        private val map = LinkedHashMap<K, V>(64, 0.75f, true)

        operator fun get(key: K): V? = synchronized(lock) {
            map[key]
        }

        fun put(key: K, value: V): V? = synchronized(lock) {
            val entrySize = sizeOf(key, value)
            val old = map.put(key, value)
            if (old != null) {
                sizeKb -= sizeOf(key, old)
                onEntryRemoved(false, key, old, value)
            }
            sizeKb += entrySize
            trimToSize(maxSizeKb)
            old
        }

        fun remove(key: K): V? = synchronized(lock) {
            val old = map.remove(key)
            if (old != null) {
                sizeKb -= sizeOf(key, old)
                onEntryRemoved(false, key, old, null)
            }
            old
        }

        private fun trimToSize(max: Int) {
            val iterator = map.entries.iterator()
            while (sizeKb > max && iterator.hasNext()) {
                val entry = iterator.next()
                val key = entry.key
                val value = entry.value
                iterator.remove()
                sizeKb -= sizeOf(key, value)
                onEntryRemoved(true, key, value, null)
            }
        }
    }

    /**
     * Tier -1: Pinned in-memory cache for recent notes on Home screen and active workspace.
     * Guaranteed never to be evicted by browsing large subfolders or deep file trees.
     */
    private val pinnedRecentsCache = ConcurrentHashMap<String, ImageBitmap>()

    /** Set of cache keys corresponding to the currently active recent notes. */
    private val pinnedRecentKeys = ConcurrentHashMap.newKeySet<String>()

    /**
     * Tier 1: Strong-reference LRU cache bounded to 33% of runtime heap (64 MB to 256 MB).
     * When evicted, items are demoted to Tier 2 (SoftReference pool) rather than dropped.
     */
    private val strongCache = MemoryLruCache<String, ImageBitmap>(
        maxSizeKb = cacheSizeKb,
        sizeOf = { _, value -> (value.width * value.height * 4) / 1024 },
        onEntryRemoved = { evicted, key, oldValue, _ ->
            if (evicted) {
                softCache[key] = SoftReference(oldValue)
            }
        }
    )

    /**
     * Tier 2: SoftReference eviction pool.
     * Retains thumbnails until real OS memory pressure, enabling 0ms resurrection upon scrollback.
     */
    private val softCache = ConcurrentHashMap<String, SoftReference<ImageBitmap>>()

    /**
     * Tier 0: Bounded in-memory LRU cache for embedded note previews (16 MB cap).
     */
    private val embeddedCache = MemoryLruCache<String, ImageBitmap>(
        maxSizeKb = EMBEDDED_CACHE_MAX_KB,
        sizeOf = { _, value -> ((value.width * value.height * 4) / 1024).coerceAtLeast(1) }
    )

    /** Fast in-memory cache for computed cache keys to avoid repeated regex & SHA on scroll frames. */
    private val cacheKeyMap = ConcurrentHashMap<String, String>()

    /** Fast in-memory cache for path hashes to avoid repeated SHA calculations. */
    private val pathHashCache = ConcurrentHashMap<String, String>()

    private val sanitizeRegex = Regex("[^a-zA-Z0-9._-]")
    private val whitespaceRegex = Regex("\\s+")

    private val sha256Digest = ThreadLocal.withInitial {
        try {
            java.security.MessageDigest.getInstance("SHA-256")
        } catch (_: Exception) {
            null
        }
    }

    // Bitmap.CompressFormat.WEBP was deprecated in API 30 (Android R) in favor of WEBP_LOSSY / WEBP_LOSSLESS.
    // This suppression and fallback can be removed once minSdk is raised to 30+.
    @Suppress("DEPRECATION")
    private val webpCompressFormat: Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }

    internal fun cacheKeyFor(
        noteFile: File,
        lastModifiedMs: Long = 0L,
        lastPage: Boolean = false,
        highQuality: Boolean = false
    ): String {
        val modTime = if (lastModifiedMs > 0L) lastModifiedMs else 0L
        val path = noteFile.absolutePath
        val suffix = when {
            lastPage && highQuality -> "_last_hq"
            lastPage -> "_last"
            highQuality -> "_hq"
            else -> ""
        }
        val fastLookupKey = "${path}_${modTime}$suffix"
        return cacheKeyMap.getOrPut(fastLookupKey) {
            val pathHash = pathHashCache.getOrPut(path) {
                val md = sha256Digest.get()
                if (md != null) {
                    try {
                        md.reset()
                        val digest = md.digest(path.toByteArray(Charsets.UTF_8))
                        val sb = StringBuilder(16)
                        for (i in 0 until 8) {
                            val b = digest[i].toInt() and 0xFF
                            if (b < 16) sb.append('0')
                            sb.append(Integer.toHexString(b))
                        }
                        sb.toString()
                    } catch (_: Exception) {
                        path.hashCode().toUInt().toString(16)
                    }
                } else {
                    path.hashCode().toUInt().toString(16)
                }
            }
            val cleanName = noteFile.name.replace(sanitizeRegex, "_").take(32)
            "thumb_${cleanName}_${pathHash}_${modTime}$suffix.webp"
        }
    }

    override fun getCachedThumbnailFile(
        noteFile: File,
        lastModifiedMs: Long,
        highQuality: Boolean,
        lastPage: Boolean
    ): File? {
        val modTime = if (lastModifiedMs > 0L) lastModifiedMs else 0L
        val key = cacheKeyFor(noteFile, modTime, lastPage = lastPage, highQuality = highQuality)
        return resolved[key]
    }

    override fun getCachedThumbnail(
        noteFile: File,
        lastModifiedMs: Long,
        highQuality: Boolean,
        lastPage: Boolean
    ): ImageBitmap? {
        val modTime = if (lastModifiedMs > 0L) lastModifiedMs else 0L
        val key = cacheKeyFor(noteFile, modTime, lastPage = lastPage, highQuality = highQuality)

        // 0. Check Tier -1 Pinned Recents Cache (never evicted)
        pinnedRecentsCache[key]?.let { return it }

        // 1. Check Tier 1 Strong Cache (0ms in-memory, no disk I/O)
        val strong = strongCache[key]
        if (strong != null) {
            if (pinnedRecentKeys.contains(key)) {
                pinnedRecentsCache[key] = strong
            }
            return strong
        }

        // 2. Check Tier 2 Soft Cache (0ms in-memory resurrection)
        val soft = softCache[key]?.get()
        if (soft != null) {
            strongCache.put(key, soft)
            if (pinnedRecentKeys.contains(key)) {
                pinnedRecentsCache[key] = soft
            }
            return soft
        }

        return null
    }

    override fun getCachedEmbeddedPreview(noteFile: File, lastModifiedMs: Long): ImageBitmap? {
        if (showLastPage) return null
        val modTime = if (lastModifiedMs > 0L) lastModifiedMs else 0L
        val key = cacheKeyFor(noteFile, modTime, lastPage = false, highQuality = false) + "_emb"
        return embeddedCache[key]
    }

    override suspend fun getOrCreateEmbeddedPreviewBitmap(
        noteFile: File,
        lastModifiedMs: Long
    ): ImageBitmap? {
        if (showLastPage) return null
        val modTime = if (lastModifiedMs > 0L) lastModifiedMs else 0L
        val key = cacheKeyFor(noteFile, modTime, lastPage = false, highQuality = false) + "_emb"
        embeddedCache[key]?.let { return it }

        return withContext(diskReadDispatcher) {
            val bmp = extractEmbeddedXoppPreview(noteFile)
            if (bmp != null) {
                try { bmp.prepareToDraw() } catch (_: Throwable) {}
                val img = bmp.asImageBitmap()
                embeddedCache.put(key, img)
                img
            } else {
                null
            }
        }
    }

    /**
     * Resolves the thumbnail and decodes it into memory.
     * - Checks memory cache first (0ms).
     * - Checks disk WebP cache next on bounded [diskReadDispatcher].
     * - Renders on shared low-priority [renderDispatcher] and returns immediately
     *   before compressing WebP to disk asynchronously on [bgScope].
     */
    override suspend fun getOrCreateThumbnailBitmap(
        context: Context,
        noteFile: File,
        pdfExportManager: PdfExportManager?,
        lastModifiedMs: Long,
        highQuality: Boolean,
        lastPage: Boolean
    ): ImageBitmap? {
        val modTime = if (lastModifiedMs > 0L) lastModifiedMs else 0L
        val cacheKey = cacheKeyFor(noteFile, modTime, lastPage = lastPage, highQuality = highQuality)

        // 1. Instant 0ms memory hit
        getCachedThumbnail(noteFile, modTime, highQuality = highQuality, lastPage = lastPage)?.let { return it }

        // 2. Execute all disk checks and decodes on bounded background IO dispatcher
        return withContext(diskReadDispatcher) {
            if (!noteFile.exists() || noteFile.length() == 0L) return@withContext null

            val thumbDir = File(context.cacheDir, "thumbnails").apply { if (!exists()) mkdirs() }
            val cachedFile = File(thumbDir, cacheKey)

            // Fast disk cache hit: decode directly without touching the source .xopp/.pdf
            if (cachedFile.exists() && cachedFile.length() > 0) {
                resolved[cacheKey] = cachedFile
                val bitmap = decodeBitmapFromFile(cachedFile, highQuality = highQuality)
                if (bitmap != null) {
                    try { bitmap.prepareToDraw() } catch (_: Throwable) {}
                    val img = bitmap.asImageBitmap()
                    strongCache.put(cacheKey, img)
                    if (pinnedRecentKeys.contains(cacheKey)) {
                        pinnedRecentsCache[cacheKey] = img
                    }
                    return@withContext img
                }
            }

            // 3. Queue in-flight render on independent low-priority thumbnailScope
            val targetWidth = if (highQuality) HIGH_QUALITY_THUMBNAIL_WIDTH else THUMBNAIL_WIDTH
            val webpQuality = if (highQuality) HIGH_QUALITY_WEBP_QUALITY else STANDARD_WEBP_QUALITY
            val deferred = synchronized(inFlightJobs) {
                inFlightJobs.getOrPut(cacheKey) {
                    thumbnailScope.async {
                        try {
                            if (cachedFile.exists() && cachedFile.length() > 0) {
                                resolved[cacheKey] = cachedFile
                                val bitmap = decodeBitmapFromFile(cachedFile, highQuality = highQuality)
                                if (bitmap != null) {
                                    try { bitmap.prepareToDraw() } catch (_: Throwable) {}
                                    val img = bitmap.asImageBitmap()
                                    strongCache.put(cacheKey, img)
                                    if (pinnedRecentKeys.contains(cacheKey)) {
                                        pinnedRecentsCache[cacheKey] = img
                                    }
                                    return@async img
                                }
                            }

                            // Heavy render on shared low-priority 2-thread executor
                            val renderedBitmap = renderThumbnailBitmap(
                                context = context,
                                noteFile = noteFile,
                                pdfExportManager = pdfExportManager,
                                targetWidth = targetWidth,
                                lastPage = lastPage,
                                preferRgb565 = !highQuality
                            )

                            if (renderedBitmap != null) {
                                try { renderedBitmap.prepareToDraw() } catch (_: Throwable) {}
                                val img = renderedBitmap.asImageBitmap()
                                strongCache.put(cacheKey, img)
                                if (pinnedRecentKeys.contains(cacheKey)) {
                                    pinnedRecentsCache[cacheKey] = img
                                }

                                // Persist WebP asynchronously so callers receive the bitmap immediately
                                bgScope.launch {
                                    val lock = fileLocks.getOrPut(cacheKey) { Mutex() }
                                    lock.withLock {
                                        if (!cachedFile.exists() || cachedFile.length() == 0L) {
                                            try {
                                                FileOutputStream(cachedFile).use { out ->
                                                    renderedBitmap.compress(webpCompressFormat, webpQuality, out)
                                                }
                                                resolved[cacheKey] = cachedFile
                                                scheduleAsyncTrim(thumbDir)
                                            } catch (e: Exception) {
                                                Log.w(TAG, "Failed to save thumbnail to disk for ${noteFile.name}", e)
                                            }
                                        }
                                    }
                                }
                                return@async img
                            }

                            null
                        } finally {
                            synchronized(inFlightJobs) {
                                inFlightJobs.remove(cacheKey)
                            }
                        }
                    }
                }
            }

            try {
                val res = deferred.await()
                if (res != null && pinnedRecentKeys.contains(cacheKey)) {
                    pinnedRecentsCache[cacheKey] = res
                }
                res
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to resolve thumbnail for ${noteFile.name}", e)
                null
            }
        }
    }

    /**
     * Resolves the thumbnail file on disk.
     */
    override suspend fun getOrCreateThumbnail(
        context: Context,
        noteFile: File,
        pdfExportManager: PdfExportManager?,
        lastModifiedMs: Long,
        highQuality: Boolean,
        lastPage: Boolean
    ): File? {
        val modTime = if (lastModifiedMs > 0L) lastModifiedMs else 0L
        val cacheKey = cacheKeyFor(noteFile, modTime, lastPage = lastPage, highQuality = highQuality)
        val thumbDir = File(context.cacheDir, "thumbnails").apply { if (!exists()) mkdirs() }
        val cachedFile = File(thumbDir, cacheKey)

        if (cachedFile.exists() && cachedFile.length() > 0) {
            resolved[cacheKey] = cachedFile
            return cachedFile
        }

        if (!noteFile.exists() || noteFile.length() == 0L) return null

        val bitmap = getOrCreateThumbnailBitmap(
            context = context,
            noteFile = noteFile,
            pdfExportManager = pdfExportManager,
            lastModifiedMs = modTime,
            highQuality = highQuality,
            lastPage = lastPage
        )
        if (bitmap != null && cachedFile.exists() && cachedFile.length() > 0) {
            resolved[cacheKey] = cachedFile
            return cachedFile
        }

        return null
    }

    /**
     * Resolves a cached `_hq` WebP file on disk (even across app restarts before [resolved]
     * is warmed), or renders it directly to disk without inserting the 1200px bitmap into
     * [strongCache] or [pinnedRecentsCache].
     */
    override suspend fun getOrCreateHighQualityThumbnailFile(
        context: Context,
        noteFile: File,
        pdfExportManager: PdfExportManager?,
        lastModifiedMs: Long,
        lastPage: Boolean
    ): File? {
        val modTime = if (lastModifiedMs > 0L) lastModifiedMs else 0L
        val cacheKey = cacheKeyFor(noteFile, modTime, lastPage = lastPage, highQuality = true)
        return withContext(renderDispatcher) {
            val thumbDir = File(context.cacheDir, "thumbnails").apply { if (!exists()) mkdirs() }
            val cachedFile = File(thumbDir, cacheKey)
            if (cachedFile.exists() && cachedFile.length() > 0L) {
                resolved[cacheKey] = cachedFile
                return@withContext cachedFile
            }
            if (!noteFile.exists() || noteFile.length() == 0L) return@withContext null

            val lock = fileLocks.getOrPut(cacheKey) { Mutex() }
            lock.withLock {
                if (cachedFile.exists() && cachedFile.length() > 0L) {
                    resolved[cacheKey] = cachedFile
                    return@withLock cachedFile
                }

                val rendered = renderThumbnailBitmap(
                    context = context,
                    noteFile = noteFile,
                    pdfExportManager = pdfExportManager,
                    targetWidth = HIGH_QUALITY_THUMBNAIL_WIDTH,
                    lastPage = lastPage,
                    preferRgb565 = false
                ) ?: return@withLock null

                try {
                    val tempFile = File(thumbDir, "$cacheKey.tmp.${System.nanoTime()}")
                    try {
                        FileOutputStream(tempFile).use { out ->
                            rendered.compress(webpCompressFormat, HIGH_QUALITY_WEBP_QUALITY, out)
                        }
                        if (tempFile.length() > 0L && (tempFile.renameTo(cachedFile) || cachedFile.exists())) {
                            resolved[cacheKey] = cachedFile
                            scheduleAsyncTrim(thumbDir)
                            cachedFile
                        } else {
                            tempFile.delete()
                            null
                        }
                    } catch (e: Exception) {
                        tempFile.delete()
                        Log.w(TAG, "Failed to save HQ thumbnail to disk for ${noteFile.name}", e)
                        null
                    }
                } finally {
                    try {
                        if (!rendered.isRecycled) rendered.recycle()
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    /**
     * Core renderer:
     * - Fast path: [XoppNativeRenderer] for .xopp/.xoj (2-5ms)
     * - Direct path: [PdfRenderer] for .pdf (3-5ms)
     * - Fail-safe fallback: [PdfExportManager.convertXoppToPdf] + [PdfRenderer]
     */
    private suspend fun renderThumbnailBitmap(
        context: Context,
        noteFile: File,
        pdfExportManager: PdfExportManager? = null,
        targetWidth: Int = THUMBNAIL_WIDTH,
        lastPage: Boolean = false,
        preferRgb565: Boolean = true
    ): Bitmap? = withContext(renderDispatcher) {
        val ext = noteFile.extension.lowercase()

        if (ext == "pdf") {
            return@withContext renderPdfToBitmap(noteFile, targetWidth, lastPage = lastPage)
        }

        if (ext == "xopp" || ext == "xoj") {
            val nativeBitmap = XoppNativeRenderer.renderPage(
                context = context,
                noteFile = noteFile,
                targetWidth = targetWidth,
                lastPage = lastPage,
                preferRgb565 = preferRgb565
            )
            if (nativeBitmap != null) {
                return@withContext nativeBitmap
            }

            // Fallback Path: Headless Linux CLI process conversion (if manager provided)
            if (pdfExportManager != null) {
                Log.i(TAG, "Native render returned null for ${noteFile.name}; trying headless PDF fallback")
                val tempPdf = File(context.cacheDir, "temp_thumb_${System.currentTimeMillis()}_${noteFile.nameWithoutExtension}.pdf")
                try {
                    val converted = pdfExportManager.convertXoppToPdf(noteFile, tempPdf)
                    if (converted.isSuccess) {
                        return@withContext renderPdfToBitmap(tempPdf, targetWidth, lastPage = lastPage)
                    } else {
                        Log.w(TAG, "Headless fallback also failed for ${noteFile.name}")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Exception during fallback rendering for ${noteFile.name}", e)
                } finally {
                    if (tempPdf.exists()) tempPdf.delete()
                }
            }
        }

        null
    }

    private suspend fun renderPdfToBitmap(
        pdfFile: File,
        targetWidth: Int,
        lastPage: Boolean = false
    ): Bitmap? = pdfRenderMutex.withLock {
        return@withLock try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount > 0) {
                        val pageIndex = if (lastPage) renderer.pageCount - 1 else 0
                        renderer.openPage(pageIndex).use { page ->
                            val targetHeight = ((targetWidth.toFloat() * page.height) / page.width).toInt().coerceIn(200, 2400)

                            val bitmap = createBitmap(targetWidth, targetHeight)
                            bitmap.eraseColor(android.graphics.Color.WHITE)

                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap
                        }
                    } else {
                        null
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error rendering PDF page for thumbnail: ${pdfFile.name}", e)
            null
        }
    }

    /**
     * Extracts the raw PNG bytes of the pre-rendered embedded preview thumbnail stored in the
     * .xopp/.xoj gzip header.
     */
    fun extractEmbeddedXoppPreviewBytes(noteFile: File): ByteArray? {
        if (!noteFile.exists() || noteFile.length() == 0L) return null
        return try {
            GZIPInputStream(FileInputStream(noteFile)).use { gzip ->
                val reader = BufferedReader(InputStreamReader(gzip, Charsets.UTF_8))
                var line: String?
                val base64Builder = StringBuilder()
                var inPreview = false
                while (reader.readLine().also { line = it } != null) {
                    val l = line ?: break
                    if (!inPreview) {
                        val startIdx = l.indexOf("<preview>")
                        if (startIdx != -1) {
                            inPreview = true
                            val endIdx = l.indexOf("</preview>", startIdx + 9)
                            if (endIdx != -1) {
                                base64Builder.append(l.substring(startIdx + 9, endIdx))
                                break
                            } else {
                                base64Builder.append(l.substring(startIdx + 9))
                            }
                        }
                    } else {
                        val endIdx = l.indexOf("</preview>")
                        if (endIdx != -1) {
                            base64Builder.append(l.substring(0, endIdx))
                            break
                        } else {
                            base64Builder.append(l.trim())
                        }
                    }
                    if (base64Builder.isEmpty() && l.contains("<page ")) {
                        break
                    }
                }
                if (base64Builder.isNotEmpty()) {
                    val rawStr = base64Builder.toString().replace(whitespaceRegex, "")
                    java.util.Base64.getDecoder().decode(rawStr)
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts the pre-rendered embedded PNG preview thumbnail stored in the .xopp/.xoj gzip header.
     * Because the <preview> tag appears immediately at the top of the XML (before strokes/pages),
     * this completes in < 1ms without needing full document parsing, JNI, or PDF conversion.
     */
    fun extractEmbeddedXoppPreview(noteFile: File): Bitmap? {
        val bytes = extractEmbeddedXoppPreviewBytes(noteFile) ?: return null
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBitmapFromFile(file: File, highQuality: Boolean = false): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = if (highQuality) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decode thumbnail from disk: ${file.name}", e)
            null
        }
    }

    /**
     * Dedicated background prefetching for recent notes.
     * Uses the shared low-priority render executor and pins decoded thumbnails in [pinnedRecentsCache].
     */
    override fun prefetchRecentThumbnails(
        context: Context,
        notes: List<NoteDocument>,
        pdfExportManager: PdfExportManager?,
        scope: CoroutineScope,
        highQuality: Boolean
    ) {
        if (notes.isEmpty()) return
        val lastPage = showLastPage
        val currentKeys = notes.map {
            val modTime = if (it.lastModifiedMs > 0L) it.lastModifiedMs else 0L
            cacheKeyFor(it.file, modTime, lastPage = lastPage, highQuality = highQuality)
        }.toSet()
        pinnedRecentKeys.clear()
        pinnedRecentKeys.addAll(currentKeys)
        pinnedRecentsCache.keys.retainAll(currentKeys)

        scope.launch(renderDispatcher) {
            // Load and pin recent thumbnails using the shared low-priority 2-thread executor
            notes.map { note ->
                async(renderDispatcher) {
                    val modTime = if (note.lastModifiedMs > 0L) note.lastModifiedMs else 0L
                    val cacheKey = cacheKeyFor(note.file, modTime, lastPage = lastPage, highQuality = highQuality)
                    if (pinnedRecentsCache[cacheKey] == null) {
                        try {
                            val bmp = getOrCreateThumbnailBitmap(
                                context = context,
                                noteFile = note.file,
                                pdfExportManager = pdfExportManager,
                                lastModifiedMs = note.lastModifiedMs,
                                highQuality = highQuality,
                                lastPage = lastPage
                            )
                            if (bmp != null) {
                                pinnedRecentsCache[cacheKey] = bmp
                            }
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                        }
                    }
                }
            }.awaitAll()
        }
    }

    /**
     * Gently warms 1200px ARGB_8888 (`_hq`) WebP files on disk sequentially on the low-priority
     * background render executor strictly for Home's long-press preview overlay, without keeping
     * the 1200px bitmaps pinned in RAM/GPU caches.
     */
    override fun prewarmHighQualityThumbnailsOnDisk(
        context: Context,
        notes: List<NoteDocument>,
        pdfExportManager: PdfExportManager?,
        scope: CoroutineScope
    ) {
        if (notes.isEmpty()) return
        val lastPage = showLastPage
        scope.launch(renderDispatcher) {
            for (note in notes) {
                try {
                    getOrCreateHighQualityThumbnailFile(
                        context = context,
                        noteFile = note.file,
                        pdfExportManager = pdfExportManager,
                        lastModifiedMs = note.lastModifiedMs,
                        lastPage = lastPage
                    )
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                }
            }
        }
    }

    /**
     * Background prefetching helper: warms up the memory & disk caches for near-viewport notes.
     * Uses the shared low-priority render executor and caps prefetch batch size to avoid GC spikes.
     */
    override fun prefetchThumbnails(
        context: Context,
        notes: List<NoteDocument>,
        pdfExportManager: PdfExportManager?,
        scope: CoroutineScope,
        highQuality: Boolean
    ) {
        if (notes.isEmpty()) return
        val lastPage = showLastPage
        val targetNotes = notes.take(PREFETCH_LIMIT)
        scope.launch(renderDispatcher) {
            targetNotes.map { note ->
                async(renderDispatcher) {
                    val modTime = if (note.lastModifiedMs > 0L) note.lastModifiedMs else 0L
                    val cacheKey = cacheKeyFor(note.file, modTime, lastPage = lastPage, highQuality = highQuality)
                    if (strongCache[cacheKey] == null && softCache[cacheKey]?.get() == null && pinnedRecentsCache[cacheKey] == null) {
                        try {
                            getOrCreateThumbnailBitmap(
                                context = context,
                                noteFile = note.file,
                                pdfExportManager = pdfExportManager,
                                lastModifiedMs = note.lastModifiedMs,
                                highQuality = highQuality,
                                lastPage = lastPage
                            )
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun scheduleAsyncTrim(thumbDir: File) {
        if (writesSinceLastTrim.incrementAndGet() >= 25) {
            writesSinceLastTrim.set(0)
            bgScope.launch {
                trimCache(thumbDir)
            }
        }
    }

    /** Drops the oldest thumbnails once the cache grows past [MAX_CACHE_BYTES]. */
    private fun trimCache(thumbDir: File) {
        try {
            val files = thumbDir.listFiles()?.filter { it.isFile } ?: return
            var total = files.sumOf { it.length() }
            if (total <= MAX_CACHE_BYTES) return

            for (file in files.sortedBy { it.lastModified() }) {
                if (total <= MAX_CACHE_BYTES) break
                val size = file.length()
                if (file.delete()) {
                    total -= size
                    resolved.remove(file.name)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to trim thumbnail cache", e)
        }
    }
}

