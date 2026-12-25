package dev.ilamparithi.aournalpp.ui.canvas

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateMapOf
import dev.ilamparithi.aournalpp.ui.snap.ForegroundPresentation

/**
 * ViewModel-owned preview cache that tracks whether each bitmap represents a full-viewport
 * capture or a split-slot crop, and never calls `Bitmap.recycle()` prematurely while Compose
 * composables may still be rendering the frame (fixes B23, B24, B25, B26).
 */
class WindowPreviewStore(
    private val maxEntries: Int = 8
) {
    data class PreviewEntry(
        val bitmap: Bitmap,
        val isFullViewport: Boolean,
        val width: Int,
        val height: Int
    )

    sealed interface CapturePlan {
        data object Skip : CapturePlan
        data class SingleFullViewport(val windowId: String) : CapturePlan
        data object SplitCompositeAndCrop : CapturePlan
        data object CompositeOnly : CapturePlan
    }

    private val entries = mutableStateMapOf<String, PreviewEntry>()
    val bitmaps = mutableStateMapOf<String, Bitmap>()

    fun getEntry(windowId: String): PreviewEntry? = entries[windowId]

    fun getBitmap(windowId: String): Bitmap? = entries[windowId]?.bitmap?.takeUnless { it.isRecycled }

    fun put(windowId: String, bitmap: Bitmap, isFullViewport: Boolean, mruOrder: List<String> = emptyList()) {
        if (bitmap.isRecycled) return
        entries[windowId] = PreviewEntry(
            bitmap = bitmap,
            isFullViewport = isFullViewport,
            width = bitmap.width,
            height = bitmap.height
        )
        bitmaps[windowId] = bitmap
        evictIfNeeded(mruOrder)
    }

    fun removeClosed(closedIds: Set<String>) {
        for (id in closedIds) {
            entries.remove(id)
            bitmaps.remove(id)
        }
    }

    fun clear() {
        entries.clear()
        bitmaps.clear()
    }

    private fun evictIfNeeded(mruOrder: List<String>) {
        while (entries.size > maxEntries) {
            val oldest = mruOrder.lastOrNull { it in entries.keys }
                ?: entries.keys.firstOrNull()
                ?: break
            entries.remove(oldest)
            bitmaps.remove(oldest)
        }
    }

    companion object {
        /**
         * Pure capture-routing policy (ADR 0018):
         * - Skips capture whenever any overlay, dialog, gallery, picker, sheet, or transition covers the surface.
         * - In `FullscreenOverlay(winId)` or `Single`, captures ONLY that window (never crops into split slots!).
         * - In `SplitStage`, captures composite and crops per slot.
         */
        fun resolveCapturePlan(
            presentation: ForegroundPresentation,
            activeWindowId: String?,
            isOverlayOrDialogVisible: Boolean
        ): CapturePlan {
            if (isOverlayOrDialogVisible) return CapturePlan.Skip
            return when (presentation) {
                is ForegroundPresentation.FullscreenOverlay -> CapturePlan.SingleFullViewport(presentation.windowId)
                ForegroundPresentation.Single -> if (!activeWindowId.isNullOrBlank()) {
                    CapturePlan.SingleFullViewport(activeWindowId)
                } else {
                    CapturePlan.Skip
                }
                ForegroundPresentation.SplitStage -> CapturePlan.SplitCompositeAndCrop
                ForegroundPresentation.UnlockedDesktop -> CapturePlan.CompositeOnly
            }
        }
    }
}
