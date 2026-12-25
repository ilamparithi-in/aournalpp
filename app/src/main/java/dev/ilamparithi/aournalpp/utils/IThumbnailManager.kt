package dev.ilamparithi.aournalpp.utils

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Contract for thumbnail generation, caching, and background prefetching.
 * Decouples Compose UI and testing components from singleton static state.
 */
interface IThumbnailManager {
    val showLastPageFlow: StateFlow<Boolean>
        get() = DefaultShowLastPageFlow

    fun getCachedThumbnailFile(
        noteFile: File,
        lastModifiedMs: Long = 0L,
        highQuality: Boolean = false,
        lastPage: Boolean = showLastPageFlow.value
    ): File?

    fun getCachedThumbnail(
        noteFile: File,
        lastModifiedMs: Long = 0L,
        highQuality: Boolean = false,
        lastPage: Boolean = showLastPageFlow.value
    ): ImageBitmap?

    fun getCachedEmbeddedPreview(noteFile: File, lastModifiedMs: Long = 0L): ImageBitmap? = null

    suspend fun getOrCreateThumbnailBitmap(
        context: Context,
        noteFile: File,
        pdfExportManager: PdfExportManager?,
        lastModifiedMs: Long = 0L,
        highQuality: Boolean = false,
        lastPage: Boolean = showLastPageFlow.value
    ): ImageBitmap?

    suspend fun getOrCreateEmbeddedPreviewBitmap(
        noteFile: File,
        lastModifiedMs: Long = 0L
    ): ImageBitmap? = null

    suspend fun getOrCreateThumbnail(
        context: Context,
        noteFile: File,
        pdfExportManager: PdfExportManager?,
        lastModifiedMs: Long = 0L,
        highQuality: Boolean = false,
        lastPage: Boolean = showLastPageFlow.value
    ): File?

    fun prefetchThumbnails(
        context: Context,
        notes: List<NoteDocument>,
        pdfExportManager: PdfExportManager?,
        scope: CoroutineScope,
        highQuality: Boolean = false
    )

    fun prefetchRecentThumbnails(
        context: Context,
        notes: List<NoteDocument>,
        pdfExportManager: PdfExportManager?,
        scope: CoroutineScope,
        highQuality: Boolean = false
    ) {
        prefetchThumbnails(context, notes, pdfExportManager, scope, highQuality)
    }

    /**
     * Warms high-quality (1200px ARGB_8888) WebP previews on disk strictly for on-demand
     * long-press overlays without pinning them in memory/GPU caches.
     */
    fun prewarmHighQualityThumbnailsOnDisk(
        context: Context,
        notes: List<NoteDocument>,
        pdfExportManager: PdfExportManager?,
        scope: CoroutineScope
    ) {}

    /**
     * Resolves (or renders directly to disk) a high-quality 1200px WebP preview file
     * without retaining the 1200px bitmap inside in-memory card caches.
     */
    suspend fun getOrCreateHighQualityThumbnailFile(
        context: Context,
        noteFile: File,
        pdfExportManager: PdfExportManager? = null,
        lastModifiedMs: Long = 0L,
        lastPage: Boolean = showLastPageFlow.value
    ): File? = getCachedThumbnailFile(noteFile, lastModifiedMs, highQuality = true, lastPage = lastPage)
}

private val DefaultShowLastPageFlow: StateFlow<Boolean> = MutableStateFlow(false)

/**
 * CompositionLocal provider for IThumbnailManager, defaulting to the production ThumbnailManager singleton.
 */
val LocalThumbnailManager = staticCompositionLocalOf<IThumbnailManager> { ThumbnailManager }
