package dev.ilamparithi.aournalpp.ui.canvas

import androidx.compose.ui.input.pointer.PointerType
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.ui.snap.ForegroundPresentation
import java.io.File

/**
 * Pure utility and policy algorithms for the floating canvas toolbar.
 *
 * Extracted according to ADR 0018 (Pure Extraction Pattern) for deterministic
 * host JVM unit testing without Android platform mocks.
 */
object FloatingToolbarUtils {
    /**
     * Cooldown in milliseconds after an intentional toolbar collapse, preventing
     * immediate re-expansion while the stylus or cursor is lifting away.
     */
    const val HOVER_EXPAND_COOLDOWN_MS = 600L

    /**
     * Determines whether the collapsed toolbar can expand upon pointer hover,
     * enforcing a cooldown after an intentional collapse to prevent jarring
     * immediate re-expansion when lifting the stylus/cursor.
     */
    fun canExpandOnHover(currentTime: Long, lastCollapseTime: Long): Boolean {
        return (currentTime - lastCollapseTime) > HOVER_EXPAND_COOLDOWN_MS
    }

    /**
     * Determines if a pointer type is capable of hovering (Stylus, Eraser, or Mouse).
     * Touch pointers do not hover.
     */
    fun isHoverPointerType(pointerType: PointerType): Boolean {
        return pointerType == PointerType.Stylus ||
                pointerType == PointerType.Eraser ||
                pointerType == PointerType.Mouse
    }

    /**
     * Determines whether the floating toolbar should auto-collapse due to inactivity.
     * When hovered by a stylus or cursor, auto-collapse is inhibited to keep the
     * toolbar expanded throughout the hover duration.
     */
    fun shouldAutoCollapse(
        pinButtonMode: Boolean,
        isHeaderExpanded: Boolean,
        isPinned: Boolean,
        isSnapDropdownOpen: Boolean,
        isHovered: Boolean
    ): Boolean {
        return pinButtonMode && isHeaderExpanded && !isPinned && !isSnapDropdownOpen && !isHovered
    }

    /**
     * Pure evaluator for determining the destination folder when creating a new note window.
     * Preserves the active note's folder when contained within the root notes directory.
     * Falls back to rootNotesDir when the current note is null or outside the sandbox.
     */
    fun resolveTargetFolderForNewNote(currentNoteFile: File?, rootNotesDir: File): File {
        if (currentNoteFile == null) return rootNotesDir
        val parent = currentNoteFile.parentFile ?: return rootNotesDir
        return try {
            val rootCanonical = rootNotesDir.canonicalPath
            val parentCanonical = parent.canonicalPath
            if (parentCanonical.startsWith(rootCanonical)) {
                parent
            } else {
                rootNotesDir
            }
        } catch (_: Exception) {
            if (parent.absolutePath.startsWith(rootNotesDir.absolutePath)) {
                parent
            } else {
                rootNotesDir
            }
        }
    }

    /**
     * Pure evaluator for determining whether the Open New Window toolbar button should be visible.
     */
    fun isNewWindowButtonVisible(configEnabled: Boolean): Boolean {
        return configEnabled
    }

    /**
     * Guard evaluator preventing concurrent new window spawns or spawning while a modal dialog is open.
     */
    fun canTriggerNewWindow(isSpawning: Boolean, isModalOrDialogOpen: Boolean): Boolean {
        return !isSpawning && !isModalOrDialogOpen
    }

    /**
     * Selects the next window to focus when cycling windows (Alt+Tab / quick switcher).
     */
    fun calculateNextWindow(
        windows: List<ProcessSupervisor.X11WindowInfo>,
        activeTransitionWindowId: String? = null
    ): ProcessSupervisor.X11WindowInfo? {
        if (windows.isEmpty()) return null
        val currentIdx = if (activeTransitionWindowId != null) {
            windows.indexOfFirst { it.id == activeTransitionWindowId }
        } else {
            windows.indexOfFirst { it.isActive }
        }
        val nextIdx = if (currentIdx >= 0) (currentIdx + 1) % windows.size else 0
        return windows[nextIdx]
    }

    /**
     * Returns true when close button behavior is configured to close all windows sequentially.
     */
    fun shouldPerformSequentialClose(behaviorConfig: String?): Boolean {
        return behaviorConfig == X11Preferences.CLOSE_BEHAVIOR_ALL_SEQUENTIAL
    }

    /**
     * Window switcher button is visible only when enabled in preferences and > 1 window is open.
     */
    fun isWindowSwitcherVisibleInToolbar(configEnabled: Boolean, openWindowCount: Int): Boolean {
        return configEnabled && openWindowCount > 1
    }

    /**
     * Suppresses slide transition animation when selecting the already-active window.
     */
    fun shouldPlaySlideAnimation(selectedWindowId: String, activeWindowId: String?): Boolean {
        return selectedWindowId != activeWindowId
    }

    /**
     * Returns true when any modal dialog, prompt, gallery, transition overlay, or non-split
     * foreground presentation (e.g. a fullscreen unassigned note over split mode) blocks
     * canvas snap borders (fixes B4).
     */
    fun isSnapOverlayBlocked(
        isModalOrDialogOpen: Boolean,
        activePromptTitle: String?,
        showEmergencyForceCloseDialog: Boolean,
        showImageSourceDialog: Boolean,
        showNewNoteDialogInCanvas: Boolean,
        showWindowSwitcherGallery: Boolean,
        showSnapAssistHost: Boolean,
        isSwitchTransitionActive: Boolean,
        presentation: ForegroundPresentation = ForegroundPresentation.SplitStage
    ): Boolean {
        return (presentation != ForegroundPresentation.SplitStage) ||
            isModalOrDialogOpen ||
            (activePromptTitle != null) ||
            showEmergencyForceCloseDialog ||
            showImageSourceDialog ||
            showNewNoteDialogInCanvas ||
            showWindowSwitcherGallery ||
            showSnapAssistHost ||
            isSwitchTransitionActive
    }

    class RapidTapDetector(
        private val thresholdCount: Int = 3,
        private val windowMs: Long = 2000L
    ) {
        val timestamps = mutableListOf<Long>()

        fun registerTap(now: Long, isEnabled: Boolean = true): Boolean {
            timestamps.add(now)
            timestamps.removeAll { now - it > windowMs }
            if (isEnabled && timestamps.size >= thresholdCount) {
                timestamps.clear()
                return true
            }
            return false
        }
    }

    class TitleResizeTracker(initialWidth: Float = 100f) {
        var isAltTabDebouncing: Boolean = false
            private set
        var heldWidth: Float = 0f
            private set
        var currentTargetWidth: Float = initialWidth
            private set

        fun onAltTabSwitcherTapped(newTitleWidth: Float) {
            isAltTabDebouncing = true
            heldWidth = maxOf(heldWidth, currentTargetWidth)
            if (newTitleWidth > heldWidth) {
                heldWidth = newTitleWidth
            }
            currentTargetWidth = heldWidth
        }

        fun onOtherWindowOpened(newTitleWidth: Float) {
            isAltTabDebouncing = false
            heldWidth = 0f
            currentTargetWidth = newTitleWidth
        }

        fun onDebounceExpired(naturalWidth: Float) {
            isAltTabDebouncing = false
            heldWidth = 0f
            currentTargetWidth = naturalWidth
        }
    }
}
