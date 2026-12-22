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
}

private val DefaultShowLastPageFlow: StateFlow<Boolean> = MutableStateFlow(false)

/**
 * CompositionLocal provider for IThumbnailManager, defaulting to the production ThumbnailManager singleton.
 */
val LocalThumbnailManager = staticCompositionLocalOf<IThumbnailManager> { ThumbnailManager }
